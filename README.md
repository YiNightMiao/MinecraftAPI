# MinecraftAPI

`MinecraftAPI` 是一个给 Paper 服务器使用的轻量级 HTTP 插件，可以通过简单的 `application/x-www-form-urlencoded` 请求来执行控制台命令、读取在线玩家列表，以及查看 TPS / 内存 / CPU 状态。

![MinecraftAPI Icon](/Users/yinight/Desktop/minecraft%20status/docs/assets/minecraftapi-icon.svg)

现在它也内置了一个浏览器 dashboard，可以直接查看服务器概览、在线玩家、性能指标，并执行控制台命令。

## 兼容性

- 最低支持 Paper `1.21.11`
- 向上兼容到 Paper `26.1+`
- `1.20` 到 `1.21.11` 请使用 Java 21
- `26.1+` 请使用 Java 25

这个项目会继续以 `1.21.11` 作为最低 API 目标来编译，这样同一个插件 JAR 可以同时兼容 `1.21.11` 和更新的 `26.1+` 服务端。

## 当前能力

- 通过 HTTP `POST` 执行服务器控制台命令
- 获取在线玩家列表与人数
- 获取 TPS、内存和 CPU 状态
- 内置 dashboard，可在浏览器中查看状态与执行命令
- 新增 JSON API，方便前端或监控面板直接消费
- 提供独立 WatchOS 客户端，可在手表上查看状态和执行命令
- WatchOS 客户端支持表盘 complication，可显示在线人数、CPU 占用和内存占用
- 支持只允许本机访问，默认更安全
- 支持 CORS 配置，兼容旧版 `allow-domain` / `Allow-domain`

## 配置

首次启动后会生成 `plugins/MinecraftAPI/config.yml`：

```yaml
server_key: "inputyourkeyhere"
host: "127.0.0.1"
port: 8080
allow_remote: false
allow_origin: "*"
```

配置说明：

- `server_key`: API 请求必须携带的密钥
- `host`: HTTP 服务绑定地址
- `port`: HTTP 服务监听端口
- `allow_remote`: 是否允许非本机请求
- `allow_origin`: 返回给浏览器的 CORS `Access-Control-Allow-Origin`

## Dashboard

启动插件后，直接打开：

```text
http://127.0.0.1:8080/
```

也可以访问：

```text
http://127.0.0.1:8080/dashboard
```

首次打开后，在页面里输入 `config.yml` 中的 `server_key`，即可：

- 查看 TPS、平均 Tick、CPU、内存与运行时长
- 查看在线玩家人数与列表
- 执行控制台命令
- 自动轮询服务器状态

## 请求格式

所有接口都使用 `POST /`，并采用 `application/x-www-form-urlencoded`：

```text
type=<action>&message=<payload>&key=<server_key>
```

支持的 `type`：

- `command`: 执行控制台命令，内容放在 `message`
- `getplayer`: 获取在线玩家
- `getstatus`: 获取服务器状态

示例：

```bash
curl -X POST http://127.0.0.1:8080/ \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "type=getstatus&key=inputyourkeyhere"
```

## JSON API

为了给 dashboard 和自定义前端使用，插件额外提供了 JSON 接口。

### 获取概览

```bash
curl http://127.0.0.1:8080/api/overview \
  -H "Authorization: Bearer inputyourkeyhere"
```

返回内容包含：

- HTTP 监听地址与远程访问配置
- 服务端版本、MOTD、在线模式
- 在线玩家人数、上限与名单
- TPS、平均 Tick、CPU、CPU 逻辑核心数、JVM 内存、系统内存、运行时长

### 执行命令

```bash
curl -X POST http://127.0.0.1:8080/api/command \
  -H "Authorization: Bearer inputyourkeyhere" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "message=say+hello+from+dashboard"
```

也支持使用 `X-API-Key` 请求头，或继续沿用旧接口里的 `key` 表单字段。

## 插件命令

- `/minecraftapi start`
- `/minecraftapi stop`
- `/minecraftapi check`
- `/minecraftapi reload`
- `/minecraftapi debug`
- `/dashboard`

`/dashboard` 默认需要 `op` 权限，权限节点为 `MinecraftAPI.getdashboard`。执行后会返回当前 dashboard 链接和访问提示。

## WatchOS 客户端

仓库里新增了一个独立的 WatchOS SwiftUI 客户端工程：

```text
WatchOS/MinecraftAPIWatch
```

它支持：

- 在手表上查看服务器在线人数、TPS、平均 Tick、CPU 负载、CPU 逻辑核心数
- 查看 JVM 内存和系统内存占用
- 查看在线玩家名单
- 直接执行控制台命令
- 使用 complication 在表盘上快速查看在线人数、CPU 和内存占用
- 配置服务器地址、API Key 和轮询间隔

打开方式：

```bash
cd WatchOS/MinecraftAPIWatch
xcodegen generate
open MinecraftAPIWatch.xcodeproj
```

如果已经生成过工程，也可以直接打开现成的 `MinecraftAPIWatch.xcodeproj`。

## 开发

```bash
mvn clean test package
```
