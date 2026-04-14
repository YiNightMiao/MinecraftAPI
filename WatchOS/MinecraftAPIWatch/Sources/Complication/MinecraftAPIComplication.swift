import SwiftUI
import WidgetKit

struct MinecraftAPIComplicationEntry: TimelineEntry {
    let date: Date
    let configuration: WatchConfiguration
    let overview: ServerOverview?
    let statusMessage: String?

    var playerSummary: String {
        guard let players = overview?.players else {
            return "--/--"
        }

        return "\(players.online)/\(players.max)"
    }

    var cpuSummary: String {
        guard let cpuLoad = overview?.performance.cpuLoadPercent else {
            return "N/A"
        }

        return String(format: "%.0f%%", cpuLoad)
    }

    var memorySummary: String {
        guard let memoryUsage = overview?.performance.systemMemoryUsagePercent else {
            return "N/A"
        }

        return WatchFormatters.percent(memoryUsage)
    }

    var serverName: String {
        guard let server = overview?.server.name, !server.isEmpty else {
            return "MinecraftAPI"
        }

        return server
    }
}

struct MinecraftAPIComplicationProvider: TimelineProvider {
    private let client = MinecraftAPIClient()

    func placeholder(in context: Context) -> MinecraftAPIComplicationEntry {
        MinecraftAPIComplicationEntry(
            date: .now,
            configuration: WatchConfiguration(
                serverURL: "http://127.0.0.1:8080",
                apiKey: "server_key",
                pollIntervalSeconds: 10
            ),
            overview: previewOverview,
            statusMessage: nil
        )
    }

    func getSnapshot(in context: Context, completion: @escaping (MinecraftAPIComplicationEntry) -> Void) {
        if context.isPreview {
            completion(placeholder(in: context))
            return
        }

        completion(cachedEntry())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<MinecraftAPIComplicationEntry>) -> Void) {
        let configuration = WatchSharedStorage.loadConfiguration()
        let cachedEntry = cachedEntry(configuration: configuration)

        guard configuration.isConfigured else {
            completion(
                Timeline(
                    entries: [cachedEntry],
                    policy: .after(Date().addingTimeInterval(900))
                )
            )
            return
        }

        Task {
            do {
                let overview = try await client.fetchOverview(
                    baseURL: configuration.serverURL,
                    apiKey: configuration.apiKey
                )

                WatchSharedStorage.saveOverview(overview)
                WatchSharedStorage.saveLastError(nil)

                let refreshedEntry = MinecraftAPIComplicationEntry(
                    date: .now,
                    configuration: configuration,
                    overview: overview,
                    statusMessage: nil
                )

                completion(
                    Timeline(
                        entries: [refreshedEntry],
                        policy: .after(Date().addingTimeInterval(refreshInterval(for: configuration)))
                    )
                )
            } catch {
                let message = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
                WatchSharedStorage.saveLastError(message)

                completion(
                    Timeline(
                        entries: [
                            MinecraftAPIComplicationEntry(
                                date: .now,
                                configuration: configuration,
                                overview: cachedEntry.overview,
                                statusMessage: message
                            )
                        ],
                        policy: .after(Date().addingTimeInterval(900))
                    )
                )
            }
        }
    }

    private func cachedEntry(configuration: WatchConfiguration = WatchSharedStorage.loadConfiguration()) -> MinecraftAPIComplicationEntry {
        MinecraftAPIComplicationEntry(
            date: .now,
            configuration: configuration,
            overview: WatchSharedStorage.loadOverview(),
            statusMessage: WatchSharedStorage.loadLastError()
        )
    }

    private func refreshInterval(for configuration: WatchConfiguration) -> TimeInterval {
        // complication 刷新由系统调度，这里只给出一个更合理的最小刷新建议。
        max(Double(configuration.pollIntervalSeconds), 300)
    }

    private var previewOverview: ServerOverview {
        ServerOverview(
            capturedAt: Int64(Date().timeIntervalSince1970 * 1000),
            runtime: RuntimeDetails(uptimeMillis: 7_200_000),
            http: HTTPDetails(listenAddress: "127.0.0.1:8080", allowRemote: false, allowOrigin: "*"),
            server: ServerDetails(
                name: "MinecraftAPI",
                version: "1.21.11",
                bukkitVersion: "Paper 1.21.11",
                motd: "Widget Preview",
                onlineMode: true
            ),
            players: PlayerDetails(online: 6, max: 20, names: ["Alex", "Steve"]),
            performance: PerformanceDetails(
                tps: 19.95,
                averageTickMs: 4.1,
                cpuLoadPercent: 38.0,
                cpuLogicalCores: 8,
                memoryUsedBytes: 1_680_000_000,
                memoryMaxBytes: 4_000_000_000,
                memoryUsagePercent: 42.0,
                systemMemoryUsedBytes: 8_000_000_000,
                systemMemoryTotalBytes: 16_000_000_000,
                systemMemoryUsagePercent: 50.0
            )
        )
    }
}

struct MinecraftAPIComplicationEntryView: View {
    @Environment(\.widgetFamily) private var family

    let entry: MinecraftAPIComplicationEntry

    var body: some View {
        switch family {
        case .accessoryInline:
            inlineBody
        case .accessoryCircular:
            circularBody
        case .accessoryRectangular:
            rectangularBody
        case .accessoryCorner:
            cornerBody
        @unknown default:
            rectangularBody
        }
    }

    private var inlineBody: some View {
        Group {
            if let _ = entry.overview {
                Text("在线 \(entry.playerSummary) CPU \(entry.cpuSummary)")
            } else if entry.configuration.isConfigured {
                Text(entry.statusMessage ?? "服务器离线")
            } else {
                Text("配置 MinecraftAPI")
            }
        }
    }

    private var circularBody: some View {
        ZStack {
            AccessoryWidgetBackground()

            if let overview = entry.overview {
                VStack(spacing: 2) {
                    Text("\(overview.players.online)")
                        .font(.system(size: 19, weight: .bold, design: .rounded))
                    Text("/\(overview.players.max)")
                        .font(.system(size: 9, weight: .medium, design: .rounded))
                        .foregroundStyle(.secondary)
                    Text(entry.cpuSummary)
                        .font(.system(size: 8, weight: .medium, design: .rounded))
                        .foregroundStyle(.orange)
                }
            } else {
                VStack(spacing: 2) {
                    Image(systemName: entry.configuration.isConfigured ? "wifi.exclamationmark" : "gearshape.fill")
                    Text(entry.configuration.isConfigured ? "离线" : "设置")
                        .font(.system(size: 8, weight: .medium, design: .rounded))
                }
            }
        }
    }

    private var rectangularBody: some View {
        VStack(alignment: .leading, spacing: 4) {
            if let overview = entry.overview {
                HStack {
                    Text(entry.serverName)
                        .font(.headline)
                        .lineLimit(1)
                    Spacer()
                    Text(entry.playerSummary)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.green)
                }

                HStack(spacing: 10) {
                    metric(title: "在线", value: entry.playerSummary, tint: .green)
                    metric(title: "CPU", value: entry.cpuSummary, tint: .orange)
                    metric(title: "内存", value: entry.memorySummary, tint: .blue)
                }

                Text("更新 \(WatchFormatters.time(overview.capturedAtDate))")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            } else if entry.configuration.isConfigured {
                Text("MinecraftAPI")
                    .font(.headline)
                Text(entry.statusMessage ?? "当前暂时无法获取服务器状态。")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            } else {
                Text("MinecraftAPI")
                    .font(.headline)
                Text("先在手表 App 中填写服务器地址和 API Key。")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }

    private var cornerBody: some View {
        VStack(spacing: 2) {
            Text(entry.playerSummary)
                .font(.system(size: 11, weight: .bold, design: .rounded))
            Text(entry.cpuSummary)
                .font(.system(size: 8, weight: .medium, design: .rounded))
                .foregroundStyle(.orange)
        }
    }

    private func metric(title: String, value: String, tint: Color) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
                .font(.caption2)
                .foregroundStyle(tint)
            Text(value)
                .font(.system(size: 12, weight: .semibold, design: .rounded))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct MinecraftAPIStatusComplication: Widget {
    let kind = "MinecraftAPIStatusComplication"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: MinecraftAPIComplicationProvider()) { entry in
            if #available(watchOS 10.0, *) {
                MinecraftAPIComplicationEntryView(entry: entry)
                    .containerBackground(.fill.tertiary, for: .widget)
            } else {
                MinecraftAPIComplicationEntryView(entry: entry)
                    .padding()
                    .background()
            }
        }
        .configurationDisplayName("MinecraftAPI 状态")
        .description("显示在线人数、CPU 占用和内存占用。")
        .supportedFamilies([
            .accessoryInline,
            .accessoryCircular,
            .accessoryRectangular,
            .accessoryCorner
        ])
    }
}

#Preview(as: .accessoryRectangular) {
    MinecraftAPIStatusComplication()
} timeline: {
    MinecraftAPIComplicationEntry(
        date: .now,
        configuration: WatchConfiguration(
            serverURL: "http://127.0.0.1:8080",
            apiKey: "server_key",
            pollIntervalSeconds: 10
        ),
        overview: ServerOverview(
            capturedAt: Int64(Date().timeIntervalSince1970 * 1000),
            runtime: RuntimeDetails(uptimeMillis: 7_200_000),
            http: HTTPDetails(listenAddress: "127.0.0.1:8080", allowRemote: false, allowOrigin: "*"),
            server: ServerDetails(
                name: "MinecraftAPI",
                version: "1.21.11",
                bukkitVersion: "Paper 1.21.11",
                motd: "Widget Preview",
                onlineMode: true
            ),
            players: PlayerDetails(online: 6, max: 20, names: ["Alex", "Steve"]),
            performance: PerformanceDetails(
                tps: 19.95,
                averageTickMs: 4.1,
                cpuLoadPercent: 38.0,
                cpuLogicalCores: 8,
                memoryUsedBytes: 1_680_000_000,
                memoryMaxBytes: 4_000_000_000,
                memoryUsagePercent: 42.0,
                systemMemoryUsedBytes: 8_000_000_000,
                systemMemoryTotalBytes: 16_000_000_000,
                systemMemoryUsagePercent: 50.0
            )
        ),
        statusMessage: nil
    )
}
