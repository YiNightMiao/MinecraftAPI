import Combine
import Foundation
#if canImport(WidgetKit)
import WidgetKit
#endif

@MainActor
final class DashboardStore: ObservableObject {
    @Published var serverURL: String {
        didSet { persistConfiguration() }
    }

    @Published var apiKey: String {
        didSet { persistConfiguration() }
    }

    @Published var pollIntervalSeconds: Int {
        didSet {
            persistConfiguration()
            restartPolling()
        }
    }

    @Published var overview: ServerOverview?
    @Published var lastError: String?
    @Published var lastCommandMessage: String?
    @Published var isRefreshing = false
    @Published var isSendingCommand = false
    @Published var commandHistory: [CommandHistoryEntry] = []
    @Published var terminalEntries: [ServerLogEntry] = []
    @Published var isStreamingLogs = false

    let quickCommands = [
        "list",
        "tps",
        "save-all",
        "say Watch check-in",
        "weather clear"
    ]

    private let client = MinecraftAPIClient()
    private var pollingTask: Task<Void, Never>?
    private var logStreamingTask: Task<Void, Never>?
    private var latestLogSequence: Int64 = 0

    init() {
        let configuration = WatchSharedStorage.loadConfiguration()
        self.serverURL = configuration.serverURL
        self.apiKey = configuration.apiKey
        self.pollIntervalSeconds = configuration.pollIntervalSeconds
        self.overview = WatchSharedStorage.loadOverview()
        self.lastError = WatchSharedStorage.loadLastError()
    }

    var isConfigured: Bool {
        !serverURL.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && !apiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    func refreshIfPossible(force: Bool) async {
        guard isConfigured else {
            if force {
                lastError = "请先在设置页填写服务器地址和 API Key。"
            }
            return
        }

        await refreshOverview()
    }

    func refreshOverview() async {
        guard !isRefreshing else { return }
        isRefreshing = true
        defer { isRefreshing = false }

        do {
            overview = try await client.fetchOverview(baseURL: serverURL, apiKey: apiKey)
            lastError = nil
            WatchSharedStorage.saveOverview(overview)
            WatchSharedStorage.saveLastError(nil)
            reloadComplications()
        } catch {
            lastError = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
            WatchSharedStorage.saveLastError(lastError)
            reloadComplications()
        }
    }

    func executeCommand(_ command: String) async {
        let trimmedCommand = command.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedCommand.isEmpty else {
            lastCommandMessage = "命令不能为空。"
            return
        }

        guard !isSendingCommand else { return }
        isSendingCommand = true
        defer { isSendingCommand = false }

        do {
            let result = try await client.executeCommand(baseURL: serverURL, apiKey: apiKey, command: trimmedCommand)
            lastCommandMessage = result.message
            commandHistory.insert(
                CommandHistoryEntry(
                    command: result.command,
                    message: result.message,
                    success: result.success,
                    date: result.executedAtDate
                ),
                at: 0
            )
            commandHistory = Array(commandHistory.prefix(8))
            await refreshLogs()
            await refreshOverview()
        } catch {
            lastCommandMessage = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        }
    }

    func startPolling() {
        guard pollingTask == nil else { return }
        guard isConfigured else { return }

        pollingTask = Task { [weak self] in
            guard let self else { return }

            while !Task.isCancelled {
                await self.refreshOverview()

                let sleepDuration = UInt64(self.pollIntervalSeconds) * 1_000_000_000
                try? await Task.sleep(nanoseconds: sleepDuration)
            }
        }
    }

    func stopPolling() {
        pollingTask?.cancel()
        pollingTask = nil
    }

    func restartPolling() {
        stopPolling()
        startPolling()
    }

    func startLogStreaming() {
        guard logStreamingTask == nil else { return }
        guard isConfigured else { return }

        logStreamingTask = Task { [weak self] in
            guard let self else { return }

            while !Task.isCancelled {
                await self.refreshLogs()
                try? await Task.sleep(nanoseconds: 2_000_000_000)
            }
        }
    }

    func stopLogStreaming() {
        logStreamingTask?.cancel()
        logStreamingTask = nil
        isStreamingLogs = false
    }

    func refreshLogs() async {
        guard isConfigured else { return }
        isStreamingLogs = true
        defer { isStreamingLogs = false }

        do {
            let batch = try await client.fetchLogs(
                baseURL: serverURL,
                apiKey: apiKey,
                afterSequence: latestLogSequence,
                limit: 25
            )

            latestLogSequence = max(latestLogSequence, batch.latestSequence)
            guard !batch.entries.isEmpty else { return }

            terminalEntries.append(contentsOf: batch.entries)
            if terminalEntries.count > 80 {
                terminalEntries = Array(terminalEntries.suffix(80))
            }
        } catch {
            lastError = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        }
    }

    private func persistConfiguration() {
        WatchSharedStorage.saveConfiguration(
            serverURL: serverURL,
            apiKey: apiKey,
            pollIntervalSeconds: pollIntervalSeconds
        )
        reloadComplications()
    }

    private func reloadComplications() {
#if canImport(WidgetKit)
        WidgetCenter.shared.reloadAllTimelines()
#endif
    }
}
