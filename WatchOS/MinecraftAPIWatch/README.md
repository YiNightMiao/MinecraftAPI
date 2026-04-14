# MinecraftAPI WatchOS

这是一个给 `MinecraftAPI` 插件使用的独立 WatchOS SwiftUI 客户端。

## 功能

- 查看服务器在线人数与玩家列表
- 查看 TPS、平均 Tick、CPU 负载、CPU 逻辑核心数
- 查看 JVM 内存和系统内存占用
- 在手表上直接执行控制台命令
- 支持表盘 complication，显示在线人数、CPU 占用和内存占用
- 本地保存服务器地址、API Key 和轮询间隔

## 打开工程

如果仓库里已经有 `MinecraftAPIWatch.xcodeproj`，直接打开即可。

如果你想重新生成工程：

```bash
xcodegen generate
open MinecraftAPIWatch.xcodeproj
```

## 构建

```bash
xcodebuild -project "MinecraftAPIWatch.xcodeproj" \
  -scheme "MinecraftAPIWatch" \
  -destination "generic/platform=watchOS Simulator" \
  CODE_SIGNING_ALLOWED=NO \
  build
```

## 连接插件

手表端需要填写：

- 服务器地址：例如 `http://192.168.1.20:8080`
- API Key：插件 `config.yml` 中的 `server_key`

客户端会访问：

- `GET /api/overview`
- `POST /api/command`

## Complication

保存好服务器地址和 `API Key` 后，可以把 `MinecraftAPI` complication 加到表盘上。

- `Inline` 会显示在线人数和 CPU 占用
- `Circular` 会显示当前在线人数 / 总人数
- `Rectangular` 会显示在线人数、CPU 占用、内存占用和最后更新时间
- `Corner` 会显示在线人数与 CPU 占用

complication 会优先显示最近一次缓存的服务器状态，后台刷新仍然受 `WidgetKit` 系统调度影响，不会像 App 内轮询那样按秒级更新。
