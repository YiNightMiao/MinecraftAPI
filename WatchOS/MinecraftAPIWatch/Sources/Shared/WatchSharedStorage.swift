import Foundation

struct WatchConfiguration: Equatable {
    let serverURL: String
    let apiKey: String
    let pollIntervalSeconds: Int

    var isConfigured: Bool {
        !serverURL.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && !apiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
}

enum WatchSharedStorage {
    static let appGroupIdentifier = "group.me.yinight.minecraftapi.watch"

    private static let defaults = UserDefaults(suiteName: appGroupIdentifier) ?? .standard
    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    static func loadConfiguration() -> WatchConfiguration {
        let serverURL = defaults.string(forKey: StorageKey.serverURL) ?? ""
        let apiKey = defaults.string(forKey: StorageKey.apiKey) ?? ""
        let storedInterval = defaults.integer(forKey: StorageKey.pollIntervalSeconds)
        let pollIntervalSeconds = storedInterval == 0 ? 10 : storedInterval

        return WatchConfiguration(
            serverURL: serverURL,
            apiKey: apiKey,
            pollIntervalSeconds: pollIntervalSeconds
        )
    }

    static func saveConfiguration(serverURL: String, apiKey: String, pollIntervalSeconds: Int) {
        defaults.set(serverURL, forKey: StorageKey.serverURL)
        defaults.set(apiKey, forKey: StorageKey.apiKey)
        defaults.set(pollIntervalSeconds, forKey: StorageKey.pollIntervalSeconds)
    }

    static func loadOverview() -> ServerOverview? {
        guard let data = defaults.data(forKey: StorageKey.cachedOverview) else {
            return nil
        }

        return try? decoder.decode(ServerOverview.self, from: data)
    }

    static func saveOverview(_ overview: ServerOverview?) {
        guard let overview else {
            defaults.removeObject(forKey: StorageKey.cachedOverview)
            return
        }

        guard let data = try? encoder.encode(overview) else {
            return
        }

        defaults.set(data, forKey: StorageKey.cachedOverview)
    }

    static func loadLastError() -> String? {
        defaults.string(forKey: StorageKey.lastError)
    }

    static func saveLastError(_ message: String?) {
        guard let message, !message.isEmpty else {
            defaults.removeObject(forKey: StorageKey.lastError)
            return
        }

        defaults.set(message, forKey: StorageKey.lastError)
    }
}

private enum StorageKey {
    static let serverURL = "minecraftapi.watch.serverURL"
    static let apiKey = "minecraftapi.watch.apiKey"
    static let pollIntervalSeconds = "minecraftapi.watch.pollIntervalSeconds"
    static let cachedOverview = "minecraftapi.watch.cachedOverview"
    static let lastError = "minecraftapi.watch.lastError"
}
