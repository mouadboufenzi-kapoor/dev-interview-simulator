package com.interview.simulator.assistant.usage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;

@Service
public class AssistantUsageRecorder {

    private static final Logger log = LoggerFactory.getLogger(AssistantUsageRecorder.class);
    private static final String INSERT_USAGE = """
            INSERT INTO assistant_usage (
                created_at, new_conversation, authenticated, outcome,
                chat_step, fallback_count, latency_ms, message_length
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbcTemplate;

    public AssistantUsageRecorder(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void record(AssistantUsageEntry entry) {
        try {
            jdbcTemplate.update(
                    INSERT_USAGE,
                    Timestamp.valueOf(entry.createdAt()),
                    entry.newConversation(),
                    entry.authenticated(),
                    entry.outcome().name(),
                    entry.chatStep(),
                    entry.fallbackCount(),
                    entry.latencyMs(),
                    entry.messageLength());
        } catch (RuntimeException exception) {
            log.warn("Assistant usage write failed ({})", exception.getClass().getSimpleName());
        }
    }
}
