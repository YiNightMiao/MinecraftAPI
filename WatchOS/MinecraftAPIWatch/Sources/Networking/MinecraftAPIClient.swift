import Foundation

enum MinecraftAPIClientError: LocalizedError {
    case invalidBaseURL
    case missingConfiguration
    case invalidResponse
    case server(String)

    var errorDescription: String? {
        switch self {
        case .invalidBaseURL:
            return "服务器地址无效，请输入完整的 http:// 地址。"
        case .missingConfiguration:
            return "请先填写服务器地址和 API Key。"
        case .invalidResponse:
            return "服务器返回了无法识别的数据。"
        case .server(let message):
            return message
        }
    }
}

struct MinecraftAPIClient {
    func fetchOverview(baseURL: String, apiKey: String) async throws -> ServerOverview {
        let request = try makeRequest(
            baseURL: baseURL,
            path: "/api/overview",
            method: "GET",
            apiKey: apiKey,
            body: nil
        )

        let (data, response) = try await URLSession.shared.data(for: request)
        return try decode(ServerOverview.self, data: data, response: response)
    }

    func executeCommand(baseURL: String, apiKey: String, command: String) async throws -> CommandResult {
        var components = URLComponents()
        components.queryItems = [URLQueryItem(name: "message", value: command)]

        let request = try makeRequest(
            baseURL: baseURL,
            path: "/api/command",
            method: "POST",
            apiKey: apiKey,
            body: components.percentEncodedQuery?.data(using: .utf8)
        )

        let (data, response) = try await URLSession.shared.data(for: request)
        return try decode(CommandResult.self, data: data, response: response)
    }

    func fetchLogs(baseURL: String, apiKey: String, afterSequence: Int64, limit: Int = 30) async throws -> ServerLogBatch {
        var components = URLComponents()
        components.queryItems = [
            URLQueryItem(name: "after", value: String(afterSequence)),
            URLQueryItem(name: "limit", value: String(limit))
        ]

        let request = try makeRequest(
            baseURL: baseURL,
            path: "/api/logs?" + (components.percentEncodedQuery ?? ""),
            method: "GET",
            apiKey: apiKey,
            body: nil
        )

        let (data, response) = try await URLSession.shared.data(for: request)
        return try decode(ServerLogBatch.self, data: data, response: response)
    }

    private func makeRequest(
        baseURL: String,
        path: String,
        method: String,
        apiKey: String,
        body: Data?
    ) throws -> URLRequest {
        let normalizedBaseURL = baseURL.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedKey = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)

        guard !normalizedBaseURL.isEmpty, !normalizedKey.isEmpty else {
            throw MinecraftAPIClientError.missingConfiguration
        }

        let base = normalizedBaseURL.hasSuffix("/") ? String(normalizedBaseURL.dropLast()) : normalizedBaseURL
        guard let url = URL(string: base + path) else {
            throw MinecraftAPIClientError.invalidBaseURL
        }

        var request = URLRequest(url: url)
        request.httpMethod = method
        request.setValue("Bearer " + normalizedKey, forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.timeoutInterval = 15

        if let body {
            request.httpBody = body
            request.setValue("application/x-www-form-urlencoded; charset=UTF-8", forHTTPHeaderField: "Content-Type")
        }

        return request
    }

    private func decode<T: Decodable>(_ type: T.Type, data: Data, response: URLResponse) throws -> T {
        guard let httpResponse = response as? HTTPURLResponse else {
            throw MinecraftAPIClientError.invalidResponse
        }

        let decoder = JSONDecoder()

        guard (200 ..< 300).contains(httpResponse.statusCode) else {
            if let payload = try? decoder.decode(APIErrorPayload.self, from: data) {
                throw MinecraftAPIClientError.server(payload.error)
            }

            if let rawMessage = String(data: data, encoding: .utf8), !rawMessage.isEmpty {
                throw MinecraftAPIClientError.server(rawMessage)
            }

            throw MinecraftAPIClientError.invalidResponse
        }

        do {
            return try decoder.decode(type, from: data)
        } catch {
            throw MinecraftAPIClientError.invalidResponse
        }
    }
}
