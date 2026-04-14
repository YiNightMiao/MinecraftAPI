package me.yinight.http;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerLogBufferTest {
    @Test
    void returnsEntriesAfterSequenceAndRespectsLimit() {
        ServerLogBuffer buffer = new ServerLogBuffer(5);

        publish(buffer, "first");
        publish(buffer, "second");
        publish(buffer, "third");

        ServerLogBuffer.LogBatch batch = buffer.snapshot(1, 10);

        assertEquals(3, batch.latestSequence());
        assertEquals(
                List.of("second", "third"),
                batch.entries().stream().map(entry -> entry.line().replaceAll("^\\[[^]]+\\] \\[[^]]+\\] ", "")).toList()
        );
    }

    @Test
    void evictsOldEntriesWhenCapacityIsReached() {
        ServerLogBuffer buffer = new ServerLogBuffer(3);

        publish(buffer, "one");
        publish(buffer, "two");
        publish(buffer, "three");
        publish(buffer, "four");

        ServerLogBuffer.LogBatch batch = buffer.snapshot(0, 10);

        assertEquals(4, batch.latestSequence());
        assertEquals(3, batch.entries().size());
        assertTrue(batch.entries().getFirst().line().endsWith("two"));
        assertTrue(batch.entries().getLast().line().endsWith("four"));
    }

    private void publish(ServerLogBuffer buffer, String message) {
        LogRecord record = new LogRecord(Level.INFO, message);
        record.setMillis(1_700_000_000_000L);
        buffer.publish(record);
    }
}
