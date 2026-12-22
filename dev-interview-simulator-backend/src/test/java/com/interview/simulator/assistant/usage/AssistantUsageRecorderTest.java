package com.interview.simulator.assistant.usage;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AssistantUsageRecorderTest {

    private static final String DATABASE_URL =
            "jdbc:h2:mem:assistant_usage_recorder;DB_CLOSE_DELAY=-1;MODE=PostgreSQL";

    @Test
    void recordsEveryOutcomeWithTechnicalMetadata() throws Exception {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(DATABASE_URL, "sa", "");
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(
                    connection,
                    new ClassPathResource("db/migration/V52__create_assistant_usage.sql"));
        }
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        AssistantUsageRecorder recorder = new AssistantUsageRecorder(jdbcTemplate);
        LocalDateTime timestamp = LocalDateTime.of(2026, 6, 1, 12, 30);

        for (AssistantUsageOutcome outcome : AssistantUsageOutcome.values()) {
            recorder.record(new AssistantUsageEntry(
                    timestamp,
                    outcome == AssistantUsageOutcome.ANSWERED,
                    outcome == AssistantUsageOutcome.GUARD_CODE,
                    outcome,
                    outcome == AssistantUsageOutcome.ANSWERED ? "groq:openai/gpt-oss-20b" : null,
                    outcome == AssistantUsageOutcome.ANSWERED ? 2 : 0,
                    outcome == AssistantUsageOutcome.ANSWERED ? 345 : 0,
                    outcome == AssistantUsageOutcome.ANSWERED ? 12 : 0));
        }

        assertEquals(AssistantUsageOutcome.values().length, countAll(jdbcTemplate));
        Map<String, Long> counts = jdbcTemplate.query(
                "SELECT outcome, COUNT(*) FROM assistant_usage GROUP BY outcome",
                resultSet -> {
                    Map<String, Long> values = new java.util.LinkedHashMap<>();
                    while (resultSet.next()) {
                        values.put(resultSet.getString(1), resultSet.getLong(2));
                    }
                    return values;
                });
        for (AssistantUsageOutcome outcome : AssistantUsageOutcome.values()) {
            assertEquals(1L, counts.get(outcome.name()));
        }
        Map<String, Object> answered = jdbcTemplate.queryForMap(
                "SELECT * FROM assistant_usage WHERE outcome = 'ANSWERED'");
        assertEquals(true, answered.get("NEW_CONVERSATION"));
        assertEquals(false, answered.get("AUTHENTICATED"));
        assertEquals("groq:openai/gpt-oss-20b", answered.get("CHAT_STEP"));
        assertEquals(2, ((Number) answered.get("FALLBACK_COUNT")).intValue());
        assertEquals(345, ((Number) answered.get("LATENCY_MS")).intValue());
        assertEquals(12, ((Number) answered.get("MESSAGE_LENGTH")).intValue());
        assertEquals(Timestamp.valueOf(timestamp), answered.get("CREATED_AT"));
    }

    @Test
    void writeFailureDoesNotPropagate() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:assistant_usage_missing_table;DB_CLOSE_DELAY=-1;MODE=PostgreSQL", "sa", "");
        AssistantUsageRecorder recorder = new AssistantUsageRecorder(new JdbcTemplate(dataSource));

        assertDoesNotThrow(() -> recorder.record(new AssistantUsageEntry(
                LocalDateTime.now(),
                true,
                false,
                AssistantUsageOutcome.ANSWERED,
                "ollama",
                0,
                120,
                12)));
    }

    private int countAll(JdbcTemplate jdbcTemplate) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM assistant_usage", Integer.class);
        return count == null ? 0 : count;
    }
}
