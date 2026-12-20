# MCP 服务（多端协作）

> 把终端全部 76 个能力（73 内置工具 + 3 MCP 工具 + 插件工具）通过标准 MCP 协议暴露出去，
> 让外部应用 / 其它设备远程控制本终端喵。

## 一、开启

AI 设置 →「MCP 服务」卡片：
- 打开「启用 MCP 服务」开关喵
- 默认监听 `127.0.0.1:8765`（仅本机）喵
- 点「显示/复制令牌」拿到 Bearer Token 喵
- 要让别的设备连：打开「允许局域网访问（0.0.0.0）」，用 `http://<手机IP>:8765/mcp` 喵

App 启动时若开关已开，会自动拉起前台服务保活喵。

## 二、协议

标准 MCP / JSON-RPC 2.0，`POST /mcp`，需带 `Authorization: Bearer <token>` 喵。

| 方法 | 说明 |
|---|---|
| `initialize` | 握手，返回 protocolVersion / capabilities / serverInfo |
| `notifications/initialized` | 客户端通知，返回 202 |
| `ping` | 心跳 |
| `tools/list` | 列出全部工具（OpenAI function 格式） |
| `tools/call` | 执行工具，`params: {"name":"...","arguments":{...}}` |

## 三、示例

```bash
MCP=http://127.0.0.1:8765/mcp
TOKEN=<你的令牌>

# 握手
curl -sS -X POST $MCP -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'

# 列工具
curl -sS -X POST $MCP -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}'

# 跑命令（Kali chroot）
curl -sS -X POST $MCP -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"shell_exec","arguments":{"command":"echo hello"}}}'
```

## 四、MCP 管理工具（也注册进了内置 Agent）

- `mcp_status`：查状态 / 端点 / 端口 / Token
- `mcp_control`：`start` / `stop` / `restart`
- `mcp_config`：改端口、允许局域网、重置 Token

内置 AI Agent 自己也能调这些工具，实现「AI 管理 MCP，MCP 又被外部 AI 调」的闭环喵。

## 五、实现

- `mcp/McpConfig.kt`：配置（开关/端口/Token/局域网）喵
- `mcp/McpServer.kt`：纯 `ServerSocket` 手写轻量 HTTP + JSON-RPC，零第三方依赖喵
  - Android 没有 `com.sun.net.httpserver`，所以手写喵
  - 鉴权：Bearer Token，不匹配返回 401 喵
- `mcp/McpService.kt`：前台服务保活喵
- `AgentToolRegistry` / `AgentToolExecutor`：MCP 工具注册与执行喵

## 六、安全

- 默认只监听本机，外部访问需显式开启局域网喵
- 所有调用必须带 Bearer Token，可随时重置喵
- 插件工具也会通过 MCP 暴露喵
