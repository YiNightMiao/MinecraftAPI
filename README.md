# MinecraftAPI

`MinecraftAPI` 是一个给 Paper 服务器使用的轻量级 HTTP 插件，可以通过简单的 `application/x-www-form-urlencoded` 请求来执行控制台命令、读取在线玩家列表，以及查看 TPS / 内存 / CPU 状态。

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

## 插件命令

- `/minecraftapi start`
- `/minecraftapi stop`
- `/minecraftapi check`
- `/minecraftapi reload`
- `/minecraftapi debug`

## 开发

```bash
mvn clean test package
```
