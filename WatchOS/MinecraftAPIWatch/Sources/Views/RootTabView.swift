import SwiftUI

struct RootTabView: View {
    var body: some View {
        TabView {
            OverviewPage()
            PlayersPage()
            CommandPage()
            SettingsPage()
        }
    }
}

private struct PageHeader: View {
    let title: String
    let subtitle: String

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.headline)
                .foregroundStyle(.white)

            Text(subtitle)
                .font(.footnote)
                .foregroundStyle(.white.opacity(0.75))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct PanelCard<Content: View>: View {
    let title: String
    var tint: Color = .cyan
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title.uppercased())
                .font(.system(size: 11, weight: .semibold, design: .rounded))
                .foregroundStyle(tint.opacity(0.9))

            content
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(
                    LinearGradient(
                        colors: [
                            Color(red: 0.08, green: 0.14, blue: 0.22),
                            Color(red: 0.03, green: 0.07, blue: 0.12)
                        ],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .stroke(tint.opacity(0.18), lineWidth: 1)
                )
        )
    }
}

private struct MetricRow: View {
    let label: String
    let value: String

    var body: some View {
        HStack {
            Text(label)
                .foregroundStyle(.secondary)

            Spacer()

            Text(value)
                .multilineTextAlignment(.trailing)
        }
        .font(.footnote)
    }
}

struct OverviewPage: View {
    @EnvironmentObject private var store: DashboardStore

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                PageHeader(title: "总览", subtitle: "服务器运行态")

                if let overview = store.overview {
                    PanelCard(title: "连接", tint: .teal) {
                        MetricRow(label: "监听地址", value: overview.http.listenAddress)
                        MetricRow(label: "在线玩家", value: "\(overview.players.online)/\(overview.players.max)")
                        MetricRow(label: "最后刷新", value: WatchFormatters.time(overview.capturedAtDate))
                        MetricRow(label: "运行时长", value: WatchFormatters.uptime(overview.runtime.uptimeMillis))
                    }

                    PanelCard(title: "TPS", tint: .green) {
                        Text(WatchFormatters.number(overview.performance.tps))
                            .font(.system(size: 28, weight: .bold, design: .rounded))
                        Gauge(value: min(max(overview.performance.tps, 0), 20), in: 0...20) {
                            EmptyView()
                        } currentValueLabel: {
                            Text("20")
                        }
                        .tint(.green)
                        MetricRow(label: "平均 Tick", value: WatchFormatters.number(overview.performance.averageTickMs, suffix: " ms"))
                    }

                    PanelCard(title: "CPU", tint: .orange) {
                        Text(WatchFormatters.percent(overview.performance.cpuLoadPercent))
                            .font(.system(size: 24, weight: .bold, design: .rounded))
                        Gauge(
                            value: min(max(overview.performance.cpuLoadPercent ?? 0, 0), 100),
                            in: 0...100
                        ) {
                            EmptyView()
                        }
                        .tint(.orange)
                        MetricRow(label: "逻辑核心", value: "\(overview.performance.cpuLogicalCores)")
                    }

                    PanelCard(title: "JVM 内存", tint: .blue) {
                        Text(WatchFormatters.bytes(overview.performance.memoryUsedBytes))
                            .font(.system(size: 22, weight: .bold, design: .rounded))
                        Gauge(
                            value: min(max(overview.performance.memoryUsagePercent, 0), 100),
                            in: 0...100
                        ) {
                            EmptyView()
                        }
                        .tint(.blue)
                        MetricRow(label: "上限", value: WatchFormatters.bytes(overview.performance.memoryMaxBytes))
                        MetricRow(label: "占用", value: WatchFormatters.percent(overview.performance.memoryUsagePercent))
                    }

                    PanelCard(title: "系统内存", tint: .purple) {
                        Text(WatchFormatters.bytes(overview.performance.systemMemoryUsedBytes))
                            .font(.system(size: 22, weight: .bold, design: .rounded))
                        Gauge(
                            value: min(max(overview.performance.systemMemoryUsagePercent ?? 0, 0), 100),
                            in: 0...100
                        ) {
                            EmptyView()
                        }
                        .tint(.purple)
                        MetricRow(label: "总量", value: WatchFormatters.bytes(overview.performance.systemMemoryTotalBytes))
                        MetricRow(label: "占用", value: WatchFormatters.percent(overview.performance.systemMemoryUsagePercent))
                    }

                    PanelCard(title: "服务器", tint: .cyan) {
                        MetricRow(label: "名称", value: overview.server.name)
                        MetricRow(label: "版本", value: overview.server.bukkitVersion)
                        MetricRow(label: "在线模式", value: overview.server.onlineMode ? "开启" : "关闭")
                        MetricRow(label: "MOTD", value: overview.server.motd.isEmpty ? "未设置" : overview.server.motd)
                    }
                } else {
                    PanelCard(title: "还没连接", tint: .yellow) {
                        Text("在设置页填写插件地址和 API Key 后，就能在手表上查看状态。")
                            .font(.footnote)
                            .foregroundStyle(.white.opacity(0.86))
                    }
                }

                Button {
                    Task {
                        await store.refreshIfPossible(force: true)
                    }
                } label: {
                    Label(store.isRefreshing ? "刷新中..." : "立即刷新", systemImage: "arrow.clockwise")
                }
                .buttonStyle(.borderedProminent)
                .tint(.teal)
                .disabled(store.isRefreshing)

                if let lastError = store.lastError, !lastError.isEmpty {
                    Text(lastError)
                        .font(.footnote)
                        .foregroundStyle(.orange)
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
        }
    }
}

struct PlayersPage: View {
    @EnvironmentObject private var store: DashboardStore

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                PageHeader(title: "玩家", subtitle: "在线人数与名单")

                PanelCard(title: "在线人数", tint: .mint) {
                    Text(playerSummary)
                        .font(.system(size: 26, weight: .bold, design: .rounded))

                    if let overview = store.overview {
                        MetricRow(label: "最大人数", value: "\(overview.players.max)")
                    }
                }

                if let names = store.overview?.players.names, !names.isEmpty {
                    ForEach(names, id: \.self) { name in
                        PanelCard(title: name, tint: .mint) {
                            Text("当前在线")
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                    }
                } else {
                    PanelCard(title: "暂无玩家", tint: .gray) {
                        Text("服务器目前没有玩家在线。")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
        }
    }

    private var playerSummary: String {
        guard let players = store.overview?.players else { return "--" }
        return "\(players.online) / \(players.max)"
    }
}

struct CommandPage: View {
    @EnvironmentObject private var store: DashboardStore
    @State private var draftCommand = ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                PageHeader(title: "命令", subtitle: "控制台执行")

                PanelCard(title: "执行命令", tint: .red) {
                    TextField("say hello", text: $draftCommand)
                        .textInputAutocapitalization(.never)

                    Button {
                        let command = draftCommand
                        draftCommand = ""

                        Task {
                            await store.executeCommand(command)
                        }
                    } label: {
                        Label(store.isSendingCommand ? "发送中..." : "发送", systemImage: "paperplane.fill")
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.red)
                    .disabled(store.isSendingCommand || draftCommand.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }

                PanelCard(title: "快捷命令", tint: .orange) {
                    ForEach(store.quickCommands, id: \.self) { command in
                        Button(command) {
                            draftCommand = command
                        }
                        .buttonStyle(.bordered)
                    }
                }

                if let lastCommandMessage = store.lastCommandMessage, !lastCommandMessage.isEmpty {
                    PanelCard(title: "最后结果", tint: .yellow) {
                        Text(lastCommandMessage)
                            .font(.footnote)
                    }
                }

                PanelCard(title: "实时终端", tint: .green) {
                    HStack {
                        Label(store.isStreamingLogs ? "监听中" : "待命", systemImage: store.isStreamingLogs ? "dot.radiowaves.left.and.right" : "pause.circle")
                            .font(.caption2)
                            .foregroundStyle(store.isStreamingLogs ? .green : .secondary)

                        Spacer()

                        Button {
                            Task {
                                await store.refreshLogs()
                            }
                        } label: {
                            Image(systemName: "arrow.clockwise")
                        }
                        .buttonStyle(.plain)
                    }

                    if store.terminalEntries.isEmpty {
                        Text("执行命令后，这里会持续显示服务器最新日志。")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    } else {
                        VStack(alignment: .leading, spacing: 6) {
                            ForEach(store.terminalEntries.suffix(12)) { entry in
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(entry.line)
                                        .font(.system(size: 11, weight: .regular, design: .monospaced))
                                        .foregroundStyle(color(for: entry.level))
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                    Text(WatchFormatters.time(entry.timestampDate))
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }

                                if entry.id != store.terminalEntries.suffix(12).last?.id {
                                    Divider()
                                }
                            }
                        }
                        .padding(8)
                        .background(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .fill(Color.black.opacity(0.35))
                        )
                    }
                }

                if !store.commandHistory.isEmpty {
                    PanelCard(title: "最近执行", tint: .pink) {
                        ForEach(store.commandHistory) { entry in
                            VStack(alignment: .leading, spacing: 4) {
                                Text(entry.command)
                                    .font(.footnote.weight(.semibold))
                                Text(entry.message)
                                    .font(.footnote)
                                    .foregroundStyle(.secondary)
                                Text(WatchFormatters.time(entry.date))
                                    .font(.caption2)
                                    .foregroundStyle(entry.success ? .green : .orange)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)

                            if entry.id != store.commandHistory.last?.id {
                                Divider()
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
        }
        .onAppear {
            store.startLogStreaming()
            Task {
                await store.refreshLogs()
            }
        }
        .onDisappear {
            store.stopLogStreaming()
        }
    }

    private func color(for level: String) -> Color {
        switch level.uppercased() {
        case "SEVERE":
            return .red
        case "WARNING":
            return .orange
        default:
            return .green
        }
    }
}

struct SettingsPage: View {
    @EnvironmentObject private var store: DashboardStore

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                PageHeader(title: "设置", subtitle: "连接 MinecraftAPI")

                PanelCard(title: "服务器地址", tint: .cyan) {
                    TextField("http://192.168.1.20:8080", text: $store.serverURL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()

                    Text("填写插件 HTTP 地址，例如 http://服务器IP:8080")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }

                PanelCard(title: "API Key", tint: .green) {
                    SecureField("server_key", text: $store.apiKey)

                    Text("使用插件 config.yml 中的 server_key。")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }

                PanelCard(title: "轮询间隔", tint: .purple) {
                    Picker("轮询间隔", selection: $store.pollIntervalSeconds) {
                        Text("5 秒").tag(5)
                        Text("10 秒").tag(10)
                        Text("15 秒").tag(15)
                        Text("30 秒").tag(30)
                    }
                }

                Button {
                    Task {
                        await store.refreshIfPossible(force: true)
                    }
                } label: {
                    Label("测试连接", systemImage: "bolt.horizontal.circle.fill")
                }
                .buttonStyle(.borderedProminent)
                .tint(.blue)

                if store.isConfigured {
                    Text("已保存。回到前几页即可查看服务器状态并执行命令。")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
        }
    }
}
