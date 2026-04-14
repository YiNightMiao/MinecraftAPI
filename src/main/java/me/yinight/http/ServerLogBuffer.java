package me.yinight.http;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

public final class ServerLogBuffer extends Handler {
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT).withZone(ZoneId.systemDefault());

    private final Object lock = new Object();
    private final int capacity;
    private final Deque<ServerLogEntry> entries = new ArrayDeque<>();
    private long latestSequence;
    private Logger attachedLogger;

    public ServerLogBuffer(int capacity) {
        this.capacity = Math.max(1, capacity);
    }

    public void install(Logger logger) {
        if (logger == null) {
            return;
        }

        synchronized (lock) {
            if (attachedLogger == logger) {
                return;
            }

            remove();
            attachedLogger = logger;
            logger.addHandler(this);
        }
    }

    public void remove() {
        synchronized (lock) {
            if (attachedLogger != null) {
                attachedLogger.removeHandler(this);
                attachedLogger = null;
            }
        }
    }

    public LogBatch snapshot(long afterSequence, int limit) {
        int cappedLimit = Math.max(1, Math.min(limit, capacity));
        synchronized (lock) {
            List<ServerLogEntry> matches = new ArrayList<>();
            for (ServerLogEntry entry : entries) {
                if (entry.sequence() > afterSequence) {
                    matches.add(entry);
                }
            }

            int startIndex = Math.max(0, matches.size() - cappedLimit);
            List<ServerLogEntry> limitedEntries = List.copyOf(matches.subList(startIndex, matches.size()));
            return new LogBatch(latestSequence, limitedEntries);
        }
    }

    @Override
    public void publish(LogRecord record) {
        if (record == null || !isLoggable(record)) {
            return;
        }

        String message = sanitize(record.getMessage());
        if (message.isBlank()) {
            return;
        }

        String throwableSummary = summarizeThrowable(record);
        String formattedLine = "[" + TIME_FORMATTER.format(Instant.ofEpochMilli(record.getMillis())) + "]"
                + " [" + levelName(record.getLevel()) + "] "
                + message
                + throwableSummary;

        synchronized (lock) {
            latestSequence++;
            entries.addLast(new ServerLogEntry(latestSequence, record.getMillis(), record.getLevel().getName(), formattedLine));
            while (entries.size() > capacity) {
                entries.removeFirst();
            }
        }
    }

    @Override
    public void flush() {
        // No-op. Entries are stored in memory immediately.
    }

    @Override
    public void close() {
        remove();
    }

    private String levelName(Level level) {
        if (level == null) {
            return "INFO";
        }
        return level.getName().toUpperCase(Locale.ROOT);
    }

    private String summarizeThrowable(LogRecord record) {
        if (record.getThrown() == null) {
            return "";
        }

        String throwableMessage = sanitize(record.getThrown().toString());
        if (throwableMessage.isBlank()) {
            return "";
        }

        return " | " + throwableMessage;
    }

    private String sanitize(String value) {
        if (value == null) {
            return "";
        }

        return value
                .replaceAll("§.", "")
                .replace('\r', ' ')
                .replace('\n', ' ')
                .replaceAll("\\s{2,}", " ")
                .trim();
    }

    public record ServerLogEntry(long sequence, long timestamp, String level, String line) {
        String toJson() {
            return "{"
                    + "\"sequence\":" + sequence
                    + ",\"timestamp\":" + timestamp
                    + ",\"level\":" + JsonStrings.quote(level)
                    + ",\"line\":" + JsonStrings.quote(line)
                    + "}";
        }
    }

    public record LogBatch(long latestSequence, List<ServerLogEntry> entries) {
        public String toJson() {
            StringBuilder json = new StringBuilder();
            json.append("{\"latestSequence\":").append(latestSequence).append(",\"entries\":[");
            for (int index = 0; index < entries.size(); index++) {
                if (index > 0) {
                    json.append(',');
                }
                json.append(entries.get(index).toJson());
            }
            json.append("]}");
            return json.toString();
        }
    }
}
