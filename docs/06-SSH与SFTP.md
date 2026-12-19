# SSH 与 SFTP

> 负责：`ssh/`、`libs/jsch-0.2.16.jar`。这是 v2026.7.9 重点修复与合并 ZeroTermux-Next 逻辑的模块。

## 一、SSH 终端会话（`SshTermSession.kt`，372 行）

继承 `TerminalSession`，用 JSch `ChannelShell` 取代 pty。

### 为什么用反射

`TerminalSession` 的 emulator、队列、`mShellPid` 都是 private。子类：
- `initializeEmulator()` 不调 super，自己 `TerminalEmulator(this, cols, rows, 2000)` 并通过反射写入 `mEmulator`
- `updateSize()` 改 emulator 尺寸 + `channel.setPtySize`（**放后台执行器**）
- `write()` 只入队（`LinkedBlockingQueue`），由独立写线程写 JSch `OutputStream`
- `finishIfRunning()` 断开连接、关流、标记结束
- `isRunning()` = `!stopped && channel?.isConnected == true`

### 线程规则（关键）

| 线程 | 做什么 |
|---|---|
| 连接线程 `SshSession[host]` | `connectOnce()` + `pumpLoop()` 阻塞读 |
| 主线程 | `emulator.append` + UI 回调（`postUi` 切主线程） |
| 写线程 `SshWriter[host]` | 从队列取字节写 `OutputStream` + flush |
| `SshNet[host]` | `setPtySize` |

> 违反任一条都会导致「连上但打不了字」：后台线程刷 UI 抛 `CalledFromWrongThreadException`、
> 主线程写 socket 抛 `NetworkOnMainThreadException`、`output` 非 `@Volatile` 读到旧 null 丢按键。

### 连接流程

1. 私钥：`keyPath`（chroot 内路径经 `SshKeyResolver` 解析）优先，其次内联 `privateKey`
2. 多密钥尝试：主密钥被拒后，依次尝试 `SshKeyManager` 里其他**无口令**密钥
3. 主机密钥校验：`SshHostKeyRepository` + `SshKnownHosts`
4. `StrictHostKeyChecking=ask`（无 context 时退回 `no`）
5. 打开 shell 通道 → 取流 → `connect()`

### 断线重连

- 间隔 `1500ms × 尝试次数`，最多 4 次
- 认证失败 / 主机密钥被拒 → **不重试**
- 屏幕内容保留，只追加提示；`stopReconnecting()` 可停止

### 主机密钥校验（`SshKnownHosts.kt` + `SshHostKeyConfirm.kt`）

- `SshKnownHosts`：SharedPreferences `nhterm_ssh_known_hosts`，按 `host:port` 存
  （算法、`SHA256:` 指纹、key base64）；`hostId()` 22 端口只写 host
- `SshHostKeyRepository` 实现 JSch `HostKeyRepository`：首次 → `confirmFirstSeen`；
  指纹变 → `confirmChanged`（默认拒绝）；信任则 `put`
- `ActivityHostKeyConfirm`：把对话框 post 到 UI 线程，**后台线程**用 `CountDownLatch` 等待
  （不能在 UI 线程 await，会死锁）

## 二、密钥管理（`SshKeyManager.kt`、`SshKeysActivity.kt`）

- 生成：`ecdsa`（默认，384）/ `rsa`（4096）/ `ed25519`（需 BouncyCastle，本 APK 未打包 → 失败时给出明确原因）
- 导入：PEM/OpenSSH 私钥（`jsch.addIdentity`）
- 展示：名称、类型/位数、SHA256 指纹、是否有口令
- 操作：查看公钥（复制）、删除（确认）、在连接页选择已管理密钥
- 私钥文件存 `filesDir/ssh_keys/<uuid>.key`，元数据存 `nhterm_ssh_keys` prefs
- `SshKeyResolver.kt`：chroot 路径（`/root/.ssh/...`）经 su 读出 → 写临时文件 → 给 JSch

> 生成公钥行用 `kp.publicKeyBlob` 自己拼，不用 `writePublicKey`（后者在部分 JSch 版本抛异常）。

## 三、连接配置存储（`SshConnectionStore.kt`）

- `nhterm_ssh_connections`：`connections`（最多 20 条，按 `host:port:user` 去重）+ 最近一次字段
- 密码与内联私钥经 `SshSecretSealer`（Android Keystore AES-GCM，API 23+）封存，`enc:` 前缀标记
- 旧明文数据自动兼容（无 `enc:` 前缀直接读）

## 四、密钥封存（`SshSecretSealer.kt`）

- AndroidKeyStore 中不可导出的 AES-256 密钥（别名 `nhterm_ssh_secret_key`）
- `AES/GCM/NoPadding`，12 字节 IV + 密文，base64
- API < 23 不支持 → 返回 null，调用方按原明文存（保持 minSdk 21 可用）

## 五、SFTP 双栏文件管理器（`SftpBrowserActivity.kt`，1340 行）

### 功能（对齐 MT 管理器）

- 双窗口：点文件直接复制到另一栏（无粘贴步骤）
- 同步：把另一栏同步到当前栏
- 多选：滑动进入多选（区间选择）、全选/反选/类选
- 书签：收藏路径、底栏跳转
- 过滤：关键字 / `!` / `/regex` / `!/regex`
- 路径跳转、ROOT 与 sdcard 之间的 chroot 切换
- 归档与压缩、右键菜单、批量菜单
- 底栏可左右滑动分页（两页工具栏 + 指示点）

### 传输（v2026.7.9）

- 进度对话框：百分比 + 已传/总字节
- 取消：置 `transferCancelled`，JSch `SftpProgressMonitor.count()` 返回 false 中断；取消后删除写了一半的目标文件
- 同名冲突：后台线程查目标是否存在，UI 线程弹「替换/跳过」；`latch.await` 在**后台线程**
- 符号链接：`[ -L ]` 检测 → 单独图标（🔗），**不跟随**进入/复制/删除

### `SftpClient.kt`

- `connect()`：JSch 会话 + `ChannelSftp`；主机密钥校验（context 存在时 `ask`）
- `getWithProgress` / `putWithProgress`：带 `SftpProgressMonitor`
- `ls`：目录优先排序；`exists` / `size` / `rm` / `rmdir` / `mkdir` / `rename` 等封装
- `SftpClient.join` / `parent`：路径拼接与取父

### 模型（`FbModels.kt`）

`FbEntry`（name/isDir/size/mtime/link）、`FbSide {LOCAL, REMOTE}`、`FbScope {SDCARD, CHROOT}`、
`FbFilter`、`FbBookmarks`。

### 连接配置（`SshConnectActivity.kt`）

- 表单：主机/端口/用户名/密码/私钥内容/私钥路径
- 「最近连接（N）」历史列表、自动填入上次配置
- 「选择已管理的密钥（N）」→ 选 `SshKeyManager` 的密钥填入路径
- 「管理 SSH 密钥」→ 打开 `SshKeysActivity`
- 两个按钮：打开 SSH 终端（走 `NeoTermActivity` Intent）/ 打开双栏 SFTP
- 连接前 `SshConnectionStore.save()`
