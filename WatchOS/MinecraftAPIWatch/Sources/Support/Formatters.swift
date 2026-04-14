import Foundation

enum WatchFormatters {
    private static let byteFormatter: ByteCountFormatter = {
        let formatter = ByteCountFormatter()
        formatter.allowedUnits = [.useMB, .useGB]
        formatter.countStyle = .memory
        return formatter
    }()

    private static let timeFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.dateFormat = "HH:mm:ss"
        return formatter
    }()

    static func bytes(_ value: Int64) -> String {
        guard value >= 0 else { return "N/A" }
        return byteFormatter.string(fromByteCount: value)
    }

    static func percent(_ value: Double?) -> String {
        guard let value else { return "N/A" }
        return String(format: "%.1f%%", value)
    }

    static func number(_ value: Double, suffix: String = "") -> String {
        String(format: "%.2f%@", value, suffix)
    }

    static func uptime(_ millis: Int64) -> String {
        guard millis > 0 else { return "0s" }
        let totalSeconds = millis / 1000
        let hours = totalSeconds / 3600
        let minutes = (totalSeconds % 3600) / 60
        let seconds = totalSeconds % 60

        if hours > 0 {
            return "\(hours)h \(minutes)m"
        }

        if minutes > 0 {
            return "\(minutes)m \(seconds)s"
        }

        return "\(seconds)s"
    }

    static func time(_ date: Date) -> String {
        timeFormatter.string(from: date)
    }
}
