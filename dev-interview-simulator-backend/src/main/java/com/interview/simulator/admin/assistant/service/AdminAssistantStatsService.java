package com.interview.simulator.admin.assistant.service;

import com.interview.simulator.admin.assistant.dto.AssistantDailyStats;
import com.interview.simulator.admin.assistant.dto.AssistantStatsResponse;
import com.interview.simulator.assistant.usage.AssistantUsageOutcome;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AdminAssistantStatsService {

    public static final Set<Integer> ALLOWED_DAYS = Set.of(1, 7, 30);

    private static final String ANSWERED = AssistantUsageOutcome.ANSWERED.name();

    private static final String USAGE_TOTALS = """
            SELECT
                COUNT(*),
                COALESCE(SUM(CASE WHEN new_conversation THEN 1 ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN authenticated THEN 1 ELSE 0 END), 0)
            FROM assistant_usage
            WHERE created_at >= ?
            """;

    private static final String OUTCOMES = """
            SELECT outcome, COUNT(*)
            FROM assistant_usage
            WHERE created_at >= ?
            GROUP BY outcome
            """;

    private static final String CHAT_STEPS = """
            SELECT
                chat_step,
                COUNT(*),
                COALESCE(SUM(CASE WHEN fallback_count > 0 THEN 1 ELSE 0 END), 0)
            FROM assistant_usage
            WHERE created_at >= ? AND chat_step IS NOT NULL
            GROUP BY chat_step
            ORDER BY COUNT(*) DESC, chat_step ASC
            """;

    private static final String LATENCY_MEDIAN = """
            SELECT AVG(latency_ms)
            FROM (
                SELECT
                    latency_ms,
                    ROW_NUMBER() OVER (ORDER BY latency_ms) AS rn,
                    COUNT(*) OVER () AS cnt
                FROM assistant_usage
                WHERE created_at >= ? AND outcome = '%s'
            ) ranked
            WHERE rn IN (FLOOR((cnt + 1) / 2.0), FLOOR((cnt + 2) / 2.0))
            """.formatted(ANSWERED);

    private static final String LATENCY_P95 = """
            SELECT MIN(latency_ms)
            FROM (
                SELECT
                    latency_ms,
                    ROW_NUMBER() OVER (ORDER BY latency_ms) AS rn,
                    COUNT(*) OVER () AS cnt
                FROM assistant_usage
                WHERE created_at >= ? AND outcome = '%s'
            ) ranked
            WHERE rn >= CEIL(0.95 * cnt)
            """.formatted(ANSWERED);

    private static final String DAILY_USAGE = """
            SELECT
                CAST(created_at AS DATE) AS usage_day,
                COUNT(*),
                COALESCE(SUM(CASE WHEN new_conversation THEN 1 ELSE 0 END), 0)
            FROM assistant_usage
            WHERE created_at >= ?
            GROUP BY CAST(created_at AS DATE)
            """;

    private static final String EVENT_TOTALS = """
            SELECT
                COALESCE(SUM(CASE WHEN event_name = 'assistant_opened' THEN 1 ELSE 0 END), 0),
                COUNT(DISTINCT CASE WHEN event_name = 'assistant_opened' THEN visitor_id END),
                COUNT(DISTINCT CASE WHEN event_name = 'assistant_message_sent' THEN visitor_id END),
                COALESCE(SUM(CASE WHEN event_name = 'assistant_quick_reply_clicked' THEN 1 ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN event_name = 'assistant_intro_talk_clicked' THEN 1 ELSE 0 END), 0)
            FROM analytics_events
            WHERE created_at >= ?
              AND event_name IN (
                  'assistant_opened',
                  'assistant_message_sent',
                  'assistant_quick_reply_clicked',
                  'assistant_intro_talk_clicked'
              )
            """;

    private static final String DAILY_OPENS = """
            SELECT CAST(created_at AS DATE) AS usage_day, COUNT(*)
            FROM analytics_events
            WHERE event_name = 'assistant_opened' AND created_at >= ?
            GROUP BY CAST(created_at AS DATE)
            """;

    private final JdbcTemplate jdbcTemplate;

    public AdminAssistantStatsService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public AssistantStatsResponse getStats(int days) {
        LocalDate today = LocalDate.now();
        LocalDateTime from = today.minusDays(days - 1L).atStartOfDay();
        Timestamp fromTimestamp = Timestamp.valueOf(from);

        UsageTotals usage = jdbcTemplate.query(USAGE_TOTALS, this::readUsageTotals, fromTimestamp);
        EventTotals events = jdbcTemplate.query(EVENT_TOTALS, this::readEventTotals, fromTimestamp);
        Map<String, Long> outcomes = readOutcomes(fromTimestamp);
        ChatStepTotals steps = readChatSteps(fromTimestamp);
        List<AssistantDailyStats> daily = readDaily(today, days, fromTimestamp);

        return new AssistantStatsResponse(
                events.opens(),
                events.messageVisitors(),
                usage.messages(),
                usage.conversations(),
                average(usage.messages(), usage.conversations()),
                percentage(events.messageVisitors(), events.openVisitors()),
                events.quickReplyClicks(),
                events.introTalkClicks(),
                outcomes,
                steps.counts(),
                percentage(steps.fallbacks(), steps.answers()),
                nullableLatency(LATENCY_MEDIAN, fromTimestamp),
                nullableLatency(LATENCY_P95, fromTimestamp),
                percentage(usage.authenticatedMessages(), usage.messages()),
                daily);
    }

    private UsageTotals readUsageTotals(ResultSet resultSet) throws SQLException {
        resultSet.next();
        return new UsageTotals(
                resultSet.getLong(1),
                resultSet.getLong(2),
                resultSet.getLong(3));
    }

    private EventTotals readEventTotals(ResultSet resultSet) throws SQLException {
        resultSet.next();
        return new EventTotals(
                resultSet.getLong(1),
                resultSet.getLong(2),
                resultSet.getLong(3),
                resultSet.getLong(4),
                resultSet.getLong(5));
    }

    private Map<String, Long> readOutcomes(Timestamp fromTimestamp) {
        Map<String, Long> outcomes = new LinkedHashMap<>();
        for (AssistantUsageOutcome outcome : AssistantUsageOutcome.values()) {
            outcomes.put(outcome.name(), 0L);
        }
        jdbcTemplate.query(OUTCOMES, resultSet -> {
            while (resultSet.next()) {
                outcomes.merge(resultSet.getString(1), resultSet.getLong(2), Long::sum);
            }
            return null;
        }, fromTimestamp);
        return outcomes;
    }

    private ChatStepTotals readChatSteps(Timestamp fromTimestamp) {
        Map<String, Long> counts = new LinkedHashMap<>();
        long[] totals = new long[2];
        jdbcTemplate.query(CHAT_STEPS, resultSet -> {
            while (resultSet.next()) {
                counts.put(resultSet.getString(1), resultSet.getLong(2));
                totals[0] += resultSet.getLong(2);
                totals[1] += resultSet.getLong(3);
            }
            return null;
        }, fromTimestamp);
        return new ChatStepTotals(counts, totals[0], totals[1]);
    }

    private Double nullableLatency(String sql, Timestamp fromTimestamp) {
        return jdbcTemplate.query(sql, resultSet -> {
            if (!resultSet.next()) {
                return null;
            }
            Object value = resultSet.getObject(1);
            return value == null ? null : ((Number) value).doubleValue();
        }, fromTimestamp);
    }

    private List<AssistantDailyStats> readDaily(LocalDate today, int days, Timestamp fromTimestamp) {
        Map<LocalDate, long[]> usageByDay = new LinkedHashMap<>();
        jdbcTemplate.query(DAILY_USAGE, resultSet -> {
            while (resultSet.next()) {
                usageByDay.put(resultSet.getDate(1).toLocalDate(),
                        new long[]{resultSet.getLong(2), resultSet.getLong(3)});
            }
            return null;
        }, fromTimestamp);
        Map<LocalDate, Long> opensByDay = new LinkedHashMap<>();
        jdbcTemplate.query(DAILY_OPENS, resultSet -> {
            while (resultSet.next()) {
                opensByDay.put(resultSet.getDate(1).toLocalDate(), resultSet.getLong(2));
            }
            return null;
        }, fromTimestamp);

        List<AssistantDailyStats> daily = new ArrayList<>();
        LocalDate firstDay = today.minusDays(days - 1L);
        for (LocalDate day = firstDay; !day.isAfter(today); day = day.plusDays(1)) {
            long[] usage = usageByDay.getOrDefault(day, new long[2]);
            daily.add(new AssistantDailyStats(
                    day.toString(),
                    usage[0],
                    usage[1],
                    opensByDay.getOrDefault(day, 0L)));
        }
        return List.copyOf(daily);
    }

    private Double percentage(long part, long total) {
        return total == 0 ? null : Math.round(part * 1000.0 / total) / 10.0;
    }

    private Double average(long messages, long conversations) {
        return conversations == 0 ? null : Math.round(messages * 10.0 / conversations) / 10.0;
    }

    private record UsageTotals(long messages, long conversations, long authenticatedMessages) {
    }

    private record EventTotals(
            long opens,
            long openVisitors,
            long messageVisitors,
            long quickReplyClicks,
            long introTalkClicks) {
    }

    private record ChatStepTotals(Map<String, Long> counts, long answers, long fallbacks) {
    }
}
