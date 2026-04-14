import Foundation

struct ServerOverview: Codable, Equatable {
    let capturedAt: Int64
    let runtime: RuntimeDetails
    let http: HTTPDetails
    let server: ServerDetails
    let players: PlayerDetails
    let performance: PerformanceDetails

    var capturedAtDate: Date {
        Date(timeIntervalSince1970: TimeInterval(capturedAt) / 1000)
    }
}

struct RuntimeDetails: Codable, Equatable {
    let uptimeMillis: Int64
}

struct HTTPDetails: Codable, Equatable {
    let listenAddress: String
    let allowRemote: Bool
    let allowOrigin: String
}

struct ServerDetails: Codable, Equatable {
    let name: String
    let version: String
    let bukkitVersion: String
    let motd: String
    let onlineMode: Bool
}

struct PlayerDetails: Codable, Equatable {
    let online: Int
    let max: Int
    let names: [String]
}

struct PerformanceDetails: Codable, Equatable {
    let tps: Double
    let averageTickMs: Double
    let cpuLoadPercent: Double?
    let cpuLogicalCores: Int
    let memoryUsedBytes: Int64
    let memoryMaxBytes: Int64
    let memoryUsagePercent: Double
    let systemMemoryUsedBytes: Int64
    let systemMemoryTotalBytes: Int64
    let systemMemoryUsagePercent: Double?
}

struct CommandResult: Decodable, Equatable {
    let success: Bool
    let command: String
    let message: String
    let executedAt: Int64

    var executedAtDate: Date {
        Date(timeIntervalSince1970: TimeInterval(executedAt) / 1000)
    }
}

struct APIErrorPayload: Decodable {
    let error: String
}

struct ServerLogBatch: Decodable, Equatable {
    let latestSequence: Int64
    let entries: [ServerLogEntry]
}

struct ServerLogEntry: Decodable, Equatable, Identifiable {
    let sequence: Int64
    let timestamp: Int64
    let level: String
    let line: String

    var id: Int64 { sequence }

    var timestampDate: Date {
        Date(timeIntervalSince1970: TimeInterval(timestamp) / 1000)
    }
}

struct CommandHistoryEntry: Identifiable, Equatable {
    let id = UUID()
    let command: String
    let message: String
    let success: Bool
    let date: Date
}
