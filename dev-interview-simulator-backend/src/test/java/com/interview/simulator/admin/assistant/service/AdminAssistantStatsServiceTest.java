package com.interview.simulator.admin.assistant.service;

import com.interview.simulator.admin.assistant.dto.AssistantDailyStats;
import com.interview.simulator.admin.assistant.dto.AssistantStatsResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AdminAssistantStatsServiceTest {

    private static final AtomicInteger DATABASE_SEQUENCE = new AtomicInteger();

    private JdbcTemplate jdbcTemplate;
    private AdminAssistantStatsService service;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        today = LocalDate.now();
        String url = "jdbc:h2:mem:admin_assistant_stats_" + DATABASE_SEQUENCE.incrementAndGet()
                + ";DB_CLOSE_DELAY=-1;MODE=PostgreSQL";
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, "sa", "");
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(
                    connection,
                    new ClassPathResource("db/migration/V52__create_assistant_usage.sql"));
        }
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.execute("""
                CREATE TABLE analytics_events (
                    id BIGSERIAL PRIMARY KEY,
                    visitor_id VARCHAR(64) NOT NULL,
                    event_name VARCHAR(64) NOT NULL,
                    created_at TIMESTAMP NOT NULL DEFAULT NOW()
                )
                """);
        service = new AdminAssistantStatsService(jdbcTemplate);
    }

    @Test
    void computesRatesLatenciesAndDailySeriesForSevenDays() {
        LocalDateTime todayAt = today.atTime(10, 0);
        insertUsage(todayAt, true, true, "ANSWERED", "groq:model", 0, 100);
        insertUsage(todayAt.plusMinutes(1), false, false, "ANSWERED", "groq:model", 1, 200);
        insertUsage(todayAt.plusMinutes(2), false, true, "ANSWERED", "ollama", 0, 300);
        insertUsage(todayAt.plusMinutes(3), true, false, "ANSWERED", "ollama", 1, 400);
        insertUsage(todayAt.plusMinutes(4), false, false, "ANSWERED", "ollama", 0, 500);
        insertUsage(todayAt.plusMinutes(5), false, false, "GUARD_CODE", "groq:model", 0, 80);
        insertUsage(todayAt.plusMinutes(6), false, false, "RATE_LIMITED_IP", null, 0, 0);
        insertUsage(todayAt.plusMinutes(7), false, false, "UNAVAILABLE", null, 0, 0);
        insertUsage(today.minusDays(10).atTime(9, 0), true, true, "ANSWERED", "ollama", 0, 1000);
        insertEvent(todayAt, "assistant_opened", "visitor-a");
        insertEvent(todayAt.plusMinutes(1), "assistant_opened", "visitor-b");
        insertEvent(todayAt.plusMinutes(2), "assistant_message_sent", "visitor-a");
        insertEvent(todayAt.plusMinutes(3), "assistant_quick_reply_clicked", "visitor-a");
        insertEvent(todayAt.plusMinutes(4), "assistant_quick_reply_clicked", "visitor-b");
        insertEvent(todayAt.plusMinutes(5), "assistant_intro_talk_clicked", "visitor-b");
        insertEvent(today.minusDays(10).atTime(9, 0), "assistant_opened", "visitor-c");

        AssistantStatsResponse stats = service.getStats(7);

        assertEquals(2L, stats.opens());
        assertEquals(1L, stats.uniqueVisitors());
        assertEquals(8L, stats.messages());
        assertEquals(2L, stats.conversations());
        assertEquals(4.0, stats.messagesPerConversation());
        assertEquals(50.0, stats.openToMessageRate());
        assertEquals(2L, stats.quickReplyClicks());
        assertEquals(1L, stats.introTalkClicks());
        assertEquals(5L, stats.outcomes().get("ANSWERED"));
        assertEquals(1L, stats.outcomes().get("GUARD_CODE"));
        assertEquals(1L, stats.outcomes().get("RATE_LIMITED_IP"));
        assertEquals(1L, stats.outcomes().get("UNAVAILABLE"));
        assertEquals(0L, stats.outcomes().get("BUSY"));
        assertEquals(3L, stats.chatSteps().get("groq:model"));
        assertEquals(3L, stats.chatSteps().get("ollama"));
        assertEquals(33.3, stats.fallbackRate());
        assertEquals(300.0, stats.latencyMedianMs());
        assertEquals(500.0, stats.latencyP95Ms());
        assertEquals(25.0, stats.authenticatedShare());

        assertEquals(7, stats.daily().size());
        for (int index = 0; index < 6; index++) {
            AssistantDailyStats day = stats.daily().get(index);
            assertEquals(0L, day.messages());
            assertEquals(0L, day.conversations());
            assertEquals(0L, day.opens());
        }
        AssistantDailyStats last = stats.daily().get(6);
        assertEquals(today.toString(), last.date());
        assertEquals(8L, last.messages());
        assertEquals(2L, last.conversations());
        assertEquals(2L, last.opens());
    }

    @Test
    void thirtyDaysIncludesOlderRowsAndComputesMedianOnEvenCount() {
        LocalDateTime todayAt = today.atTime(11, 0);
        insertUsage(todayAt, true, false, "ANSWERED", "ollama", 0, 100);
        insertUsage(todayAt.plusMinutes(1), false, false, "ANSWERED", "ollama", 0, 300);
        insertUsage(todayAt.plusMinutes(2), false, false, "ANSWERED", "ollama", 0, 200);
        insertUsage(todayAt.plusMinutes(3), false, false, "ANSWERED", "ollama", 0, 400);
        insertUsage(today.minusDays(10).atTime(9, 0), true, true, "ANSWERED", "groq:model", 0, 1000);
        insertEvent(today.minusDays(10).atTime(9, 0), "assistant_opened", "visitor-old");

        AssistantStatsResponse stats = service.getStats(30);

        assertEquals(5L, stats.messages());
        assertEquals(2L, stats.conversations());
        assertEquals(2.5, stats.messagesPerConversation());
        assertEquals(1L, stats.opens());
        assertEquals(300.0, stats.latencyMedianMs());
        assertEquals(1000.0, stats.latencyP95Ms());
        assertEquals(30, stats.daily().size());
        AssistantDailyStats oldDay = stats.daily().get(19);
        assertEquals(today.minusDays(10).toString(), oldDay.date());
        assertEquals(1L, oldDay.messages());
        assertEquals(1L, oldDay.conversations());
        assertEquals(1L, oldDay.opens());
    }

    @Test
    void periodWithoutDataReturnsZerosAndNullRates() {
        AssistantStatsResponse stats = service.getStats(1);

        assertEquals(0L, stats.opens());
        assertEquals(0L, stats.uniqueVisitors());
        assertEquals(0L, stats.messages());
        assertEquals(0L, stats.conversations());
        assertNull(stats.messagesPerConversation());
        assertNull(stats.openToMessageRate());
        assertNull(stats.fallbackRate());
        assertNull(stats.latencyMedianMs());
        assertNull(stats.latencyP95Ms());
        assertNull(stats.authenticatedShare());
        assertEquals(1, stats.daily().size());
        assertEquals(today.toString(), stats.daily().get(0).date());
        assertEquals(0L, stats.daily().get(0).messages());
    }

    private void insertUsage(
            LocalDateTime createdAt,
            boolean newConversation,
            boolean authenticated,
            String outcome,
            String chatStep,
            int fallbackCount,
            int latencyMs) {
        jdbcTemplate.update(
                "INSERT INTO assistant_usage (created_at, new_conversation, authenticated, outcome, "
                        + "chat_step, fallback_count, latency_ms, message_length) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                Timestamp.valueOf(createdAt),
                newConversation,
                authenticated,
                outcome,
                chatStep,
                fallbackCount,
                latencyMs,
                20);
    }

    private void insertEvent(LocalDateTime createdAt, String eventName, String visitorId) {
        jdbcTemplate.update(
                "INSERT INTO analytics_events (visitor_id, event_name, created_at) VALUES (?, ?, ?)",
                visitorId,
                eventName,
                Timestamp.valueOf(createdAt));
    }
}
