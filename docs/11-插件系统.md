# 插件系统（Plugin System）

> 让第三方开发者**不改 App 源码**就能给 NetHunter Terminal Glass 和 AI Agent 增加能力喵。

## 一、它是什么

插件是一个放在 App 私有 `files/plugins/<插件 id>/` 目录下的文件夹，
里面至少有两个文件：

```
files/plugins/com.example.myplugin/
├── plugin.json     # 清单：声明插件信息 + 要注册到 Agent 的工具
└── plugin.jar      # 代码：DEX jar（入口类实现 onLoad / execute / onUnload）
```

App 启动时（`App.onCreate`）自动扫描这个目录，也可以到
**AI 设置 → 插件管理 → 重载插件**手动刷新喵。

插件里声明的工具会自动进入 Agent 的工具表（分组「插件」），
模型可以像调用内置工具一样调用它们喵。

## 二、两种 action

### 1. `dex`（推荐，功能最强）

调用插件入口类的 `execute(action, argsJson)` 方法喵。

入口类约定（反射调用，**不要把宿主类打进 jar**）：

```kotlin
package com.example.myplugin

class PluginMain {
  fun onLoad(ctx: android.content.Context) {}   // 可选，加载时调用
  fun execute(action: String, argsJson: String): String {
    return if (action == "hello") {
      val name = org.json.JSONObject(argsJson).optString("name", "主人")
      org.json.JSONObject()
        .put("ok", true)
        .put("result", "你好 $name")
        .toString()
    } else {
      org.json.JSONObject().put("error", "未知 action: $action").toString()
    }
  }
  fun onUnload() {}                             // 可选，卸载/禁用时调用
}
```

`execute` 返回一段 JSON 字符串喵：
- 成功：`{"ok":true,"result":"..."}`
- 失败：`{"error":"原因"}`（宿主自动识别 error 字段喵）

### 2. `shell`（零代码插件）

不写 jar，直接在 `plugin.json` 里给出 shell 命令喵。
命令里的 `{参数名}` 会被模型传入的参数替换喵。

```json
{
  "type": "shell",
  "name": "hi",
  "shell": "echo hello {name}"
}
```

## 三、plugin.json 清单格式

```json
{
  "id": "com.example.myplugin",
  "name": "我的插件",
  "version": "1.0",
  "author": "开发者名",
  "description": "这个插件做什么",
  "entry": "com.example.myplugin.PluginMain",
  "dex": "plugin.jar",
  "tools": [
    {
      "name": "my_hello",
      "description": "什么时候该用这个工具（写给模型看的说明）",
      "params": [
        {"name": "name", "type": "string", "description": "名字", "required": false}
      ],
      "action": {"type": "dex", "name": "hello"}
    }
  ]
}
```

字段说明喵：

| 字段 | 说明 |
|---|---|
| `id` | 插件唯一 id（缺省用目录名）喵 |
| `name` / `version` / `author` / `description` | UI 展示信息喵 |
| `entry` | 入口类全限定名（`dex` 类型必填）喵 |
| `dex` | jar 文件名（相对插件目录）喵 |
| `tools[].name` | 工具名，模型看到的就是它，必须唯一喵 |
| `tools[].description` | 写给模型看的说明，要写「什么时候用」喵 |
| `tools[].params[]` | 参数：`name` / `type`(string,integer,boolean,enum) / `description` / `required`喵 |
| `tools[].action.type` | `dex` 或 `shell` 喵 |
| `tools[].action.name` | 传给 `execute(action, ...)` 的第一个参数喵 |
| `tools[].action.shell` | `shell` 类型时的命令模板喵 |

## 四、开发步骤

1. 写 Java/Kotlin 入口类，只依赖 `android.jar` + `org.json`（系统自带）喵
2. 用 javac/kotlinc 编译成 class，再用 `d8` 转成 **classes.dex** 打进 jar 喵
   - 注意：`DexClassLoader` 需要的是含 `classes.dex` 的 jar，普通 class jar 会加载失败喵
   - javac 21 要加 `--release 8`，否则 d8 报 `Unsupported class file major version 69` 喵
3. 写 plugin.json，和 jar 一起放进插件目录喵
4. AI 设置 → 插件管理 → 重载插件，或重启 App 喵
5. 在 AI 对话里直接说「调用 xxx 工具」，Agent 就会执行喵

## 五、目录权限

插件目录在 App 私有空间，只有 App 自己能读喵。
调试时可以用 root 放文件，记得把属主改成 App 的 uid：

```sh
chown -R u0_aXXX:u0_aXXX /data/data/com.offsec.nhterm/files/plugins
```

## 六、稳定性保证

- 插件崩溃被 catch 住，返回 `{"error":...}`，不会带崩主 App 喵
- 禁用插件会调用 `onUnload()` 并释放 classloader 喵
- 只从 App 私有目录加载 jar，不读外部存储喵
- 已实测：dex 插件 `test_hello` 被模型成功调用并返回结果喵
