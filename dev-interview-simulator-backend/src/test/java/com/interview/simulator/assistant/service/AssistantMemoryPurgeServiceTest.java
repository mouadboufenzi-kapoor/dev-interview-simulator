package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.usage.GuestAssistantUsageRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AssistantMemoryPurgeServiceTest {

    private static final Duration RETENTION = Duration.ofHours(24);
    private static final String DATABASE_URL =
            "jdbc:h2:mem:assistant_purge;DB_CLOSE_DELAY=-1;MODE=PostgreSQL";

    @Test
    void deletesOnlyConversationsWhoseLastMessageIsOlderThanRetention() throws Exception {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(DATABASE_URL, "sa", "");
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(
                    connection,
                    new ClassPathResource("db/migration/V49__create_assistant_chat_memory.sql"));
            ScriptUtils.executeSqlScript(
                    connection,
                    new ClassPathResource("db/migration/V52__create_assistant_usage.sql"));
        }
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        LocalDateTime now = LocalDateTime.now();
        insert(jdbcTemplate, "old-conversation", "question ancienne", "USER", now.minusHours(48));
        insert(jdbcTemplate, "old-conversation", "reponse ancienne", "ASSISTANT", now.minusHours(47));
        insert(jdbcTemplate, "mixed-conversation", "question ancienne", "USER", now.minusHours(48));
        insert(jdbcTemplate, "mixed-conversation", "reponse recente", "ASSISTANT", now.minusHours(1));
        insert(jdbcTemplate, "recent-conversation", "question recente", "USER", now.minusMinutes(10));
        insertUsage(jdbcTemplate, now.minusDays(91));
        insertUsage(jdbcTemplate, now.minusDays(89));

        new AssistantMemoryPurgeService(
                jdbcTemplate, mock(GuestAssistantUsageRepository.class), RETENTION).purgeExpired();

        assertEquals(0, count(jdbcTemplate, "old-conversation"));
        assertEquals(2, count(jdbcTemplate, "mixed-conversation"));
        assertEquals(1, count(jdbcTemplate, "recent-conversation"));
        assertEquals(1, countUsage(jdbcTemplate));
    }

    @Test
    void deletesGuestUsageRowsOlderThanThirtyOneDays() {
        GuestAssistantUsageRepository repository = mock(GuestAssistantUsageRepository.class);

        new AssistantMemoryPurgeService(mock(JdbcTemplate.class), repository, RETENTION).purgeExpired();

        ArgumentCaptor<LocalDateTime> captor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).deleteByCreatedAtBefore(captor.capture());
        LocalDateTime expected = LocalDateTime.now().minusDays(31);
        assertTrue(captor.getValue().isAfter(expected.minusMinutes(1)));
        assertTrue(captor.getValue().isBefore(expected.plusMinutes(1)));
    }

    private void insertUsage(JdbcTemplate jdbcTemplate, LocalDateTime createdAt) {
        jdbcTemplate.update(
                "INSERT INTO assistant_usage (created_at, new_conversation, authenticated, outcome, "
                        + "chat_step, fallback_count, latency_ms, message_length) "
                        + "VALUES (?, FALSE, FALSE, 'ANSWERED', 'ollama', 0, 120, 10)",
                Timestamp.valueOf(createdAt));
    }

    private int countUsage(JdbcTemplate jdbcTemplate) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM assistant_usage", Integer.class);
        return count == null ? 0 : count;
    }

    private void insert(
            JdbcTemplate jdbcTemplate,
            String conversationId,
            String content,
            String type,
            LocalDateTime timestamp) {
        jdbcTemplate.update(
                "INSERT INTO SPRING_AI_CHAT_MEMORY (conversation_id, content, type, \"timestamp\") "
                        + "VALUES (?, ?, ?, ?)",
                conversationId, content, type, Timestamp.valueOf(timestamp));
    }

    private int count(JdbcTemplate jdbcTemplate, String conversationId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM SPRING_AI_CHAT_MEMORY WHERE conversation_id = ?",
                Integer.class, conversationId);
        return count == null ? 0 : count;
    }
}
