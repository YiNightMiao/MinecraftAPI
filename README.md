# MinecraftAPI

给 Paper 服务器用的轻量 HTTP 接口。可以远程执行控制台指令、看在线玩家、查 TPS，也可以广播、私聊、踢人、改白名单。

当前版本 **1.1.0**，对着 **Paper 1.21.5** 编译（Java 21）。用的都是稳定 Bukkit/Paper API，1.21.5 及之后的 Paper 一般可以直接丢进去。2026 年的 Paper 26.x 需要 Java 25，这个包没有改去依赖 26.3，避免旧服加载不了。

## 这次修了什么

- `reloadConfig()` 里写成了 `enable = false`，重载一次就把开关弄丢。
- `/minecraftapi check` 把「端口空着」当成「服务在跑」，提示是反的。
- 从没调用 `saveDefaultConfig()`，第一次安装不会生成 `config.yml`，端口会掉成 0。
- 用「端口能不能被绑住」判断服务状态，会和真实监听互相抢端口，停服时 `httpThread` 为空还会空指针。
- 指令实际上是丢到下一 tick 才执行，接口却先回「命令执行完成」，调用方拿不到输出。
- 在 HTTP 线程里直接读在线玩家，有机会抛并发修改异常。
- 玩家指令的结果只打在后台，游戏里执行的人看不到。
- 默认密钥 `inputyourkeyhere` 也能启动，等于没设密码。
- debug 会把带密钥的请求体打进日志。
- `org.json` 写在依赖里但没用，也没有打进插件包。

## 新增的能力

- 请求可以继续用表单，也可以直接发 JSON。
- 密钥可以放在表单 `key`、请求头 `X-API-Key` 或 `Authorization: Bearer`。
- `exec`（或 `capture=true`）会等指令跑完，并把控制台回传的文本带回来。
- 玩家详情、在线玩家详情、世界、服务端信息、广播、私聊、踢人、白名单。
- IP 白名单、指令黑名单、请求体大小限制、按 IP 限流。
- `GET /health` 给本机探活，不返回服务器细节。
- 旧的 `type=command`、`getplayer`、`getstatus` 纯文本格式保持不变。

## 安装

1. `mvn clean package`，把 `target/MinecraftAPI-1.1.0.jar` 放进 `plugins/`。
2. 重启服务器，编辑 `plugins/MinecraftAPI/config.yml`。
3. **必须把 `server_key` 改成随机字符串**，否则 HTTP 不会启动。
4. `/minecraftapi reload` 或再重启一次。

默认只听 `127.0.0.1:8080`。这就是远程控制台，不要直接暴露到公网。要对公网开，请放在反向代理后面，自己收 TLS，并收紧 `allowed_ips` 和 `blocked_commands`。

## 配置

```yaml
server_key: "换成一段足够长的随机字符串"
host: "127.0.0.1"
port: 8080
allow_remote: false
allowed_ips: []
Allow-domain: "*"
max_body_bytes: 16384
command_timeout_seconds: 10
rate_limit_per_minute: 120
expose_plugins: false
blocked_commands: []
```

已经存在的配置文件不会被覆盖。缺的项用上面的默认值。

`blocked_commands` 按整条指令或前缀匹配，不区分大小写。`stop` 会拦住 `stop` 和 `minecraft:stop`，不会拦住 `stopper`。它拦不住 `execute ... run stop` 这种套娃，需要更严就不要把接口暴露出去。

建议公网或多人能碰到密钥时至少写上：

```yaml
blocked_commands:
  - stop
  - restart
  - reload
  - op
  - deop
```

## 游戏内指令

需要权限 `minecraftapi.admin`（默认 OP）。

| 指令 | 作用 |
| --- | --- |
| `/minecraftapi start` | 启动 HTTP |
| `/minecraftapi stop` | 停止 HTTP |
| `/minecraftapi check` 或 `status` | 看有没有在听 |
| `/minecraftapi reload` | 重读配置并重启 HTTP |
| `/minecraftapi debug` | 开关调试日志。调试会记录指令内容，用完关掉 |
| `/mcapi ...` | 同上，是别名 |

## HTTP

只接受 `POST`。`OPTIONS` 用来处理浏览器预检。`GET /health` 返回 `ok`，同样走 IP 限制，但不查密钥。

### 认证

三个地方任选一个，值要和 `server_key` 一致：

- 表单或 JSON 字段 `key`
- 请求头 `X-API-Key`
- 请求头 `Authorization: Bearer <key>`

### 旧接口，纯文本格式没改

`Content-Type: application/x-www-form-urlencoded`

```bash
curl -s -X POST http://127.0.0.1:8080/ \
  -d "key=你的密钥&type=command&message=say 服务器还在"

curl -s -X POST http://127.0.0.1:8080/ \
  -d "key=你的密钥&type=getplayer"

curl -s -X POST http://127.0.0.1:8080/ \
  -d "key=你的密钥&type=getstatus"
```

返回示例：

```text
命令执行完成。
```

```text
online-player=Steve,Alex
size=2
```

```text
tps=20.00
memory=512.00 MB / 2048.00 MB
cpu=3.20%
```

`command` 仍然是丢到主线程后马上返回，不等输出。拿输出用 `exec`，或给 `command` 加上 `capture=true`。

CPU 读不到时，`getstatus` 的第三行是 `cpu=n/a`。

### 新接口

| type | 额外字段 | 作用 |
| --- | --- | --- |
| `exec` | `message` = 指令 | 在主线程执行，并返回控制台回传 |
| `players` | 无 | 在线玩家的 uuid、世界、延迟、游戏模式 |
| `playerinfo` | `target` 或 `message` = 玩家名 | 坐标、血量、饥饿、OP、白名单 |
| `server` | 无 | 版本、MOTD、人数、TPS、MSPT、内存、CPU、插件启动时长 |
| `worlds` | 无 | 世界、维度、人数、时间、天气 |
| `broadcast` 或 `say` | `message` | 广播 |
| `tell` 或 `msg` | `target` + `message`，或 `message=玩家名 内容` | 私聊 |
| `kick` | `target` + `message`，或 `message=玩家名 原因` | 踢人 |
| `whitelist` | `action=list\|on\|off\|add\|remove\|reload`，改名单时加 `target` | 白名单 |
| `plugins` | 无 | 插件列表。配置里 `expose_plugins: true` 才开放 |
| `help` | 无 | 列出 type |

玩家名只允许 `A-Z a-z 0-9 _`，最长 16。避免把名字拼进控制台指令时被注入。

指令里的换行会被拒绝。开头的一个 `/` 会去掉，因为 `dispatchCommand` 不吃斜杠。

`exec` 只能抓到通过 CommandSender 发出的文本。插件如果只用 logger 打日志，接口里看不到，但后台还是有。

### JSON

请求体以 `{` 开头，或 `Content-Type` 里带 `application/json`，就按 JSON 解析，响应也是 JSON。表单请求加上 `format=json`，或请求头 `Accept: application/json`，响应同样改成 JSON。

```bash
curl -s -X POST http://127.0.0.1:8080/ \
  -H "Content-Type: application/json" \
  -H "X-API-Key: 你的密钥" \
  -d '{"type":"exec","message":"list"}'
```

```json
{"ok":true,"type":"exec","accepted":true,"output":"There are 1 of a max of 20 players online: Steve"}
```

失败时：

```json
{"ok":false,"error":"Invalid key"}
```

纯文本失败时正文就是这句英文，和 1.0.2 一样：`Invalid key`、`Method Not Allowed`、`Remote access not allowed`、`Empty command`、`Invalid type`。

## 编译

需要 JDK 21 和 Maven。

```bash
mvn clean package
```

Windows 可以直接跑 `build.bat`。

## 安全

这个插件能做的事和控制台一样多。密钥等于服务器的 root。

- 默认拒绝占位密钥，避免忘了改还能连上。
- 默认只允许本机。`allow_remote: true` 且 `allowed_ips` 非空时，只放行名单里的地址。
- 比较密钥时用固定时间比较，避免按字符猜。
- 调试日志不再打印密钥，但会打印将要执行的指令。
