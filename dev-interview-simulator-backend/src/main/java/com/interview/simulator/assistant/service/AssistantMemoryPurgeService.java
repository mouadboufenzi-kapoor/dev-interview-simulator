package com.interview.simulator.assistant.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
public class AssistantMemoryPurgeService {

    private static final Logger log = LoggerFactory.getLogger(AssistantMemoryPurgeService.class);
    private static final String DELETE_EXPIRED_CONVERSATIONS = """
            DELETE FROM SPRING_AI_CHAT_MEMORY
            WHERE conversation_id IN (
                SELECT conversation_id
                FROM SPRING_AI_CHAT_MEMORY
                GROUP BY conversation_id
                HAVING MAX("timestamp") < ?
            )
            """;

    private static final String DELETE_EXPIRED_USAGE = "DELETE FROM assistant_usage WHERE created_at < ?";
    private static final int USAGE_RETENTION_DAYS = 90;

    private final JdbcTemplate jdbcTemplate;
    private final Duration retention;

    public AssistantMemoryPurgeService(
            JdbcTemplate jdbcTemplate,
            @Value("${app.assistant.memory.retention:PT24H}") Duration retention) {
        this.jdbcTemplate = jdbcTemplate;
        this.retention = retention;
    }

    @Scheduled(fixedDelayString = "${app.assistant.memory.purge-interval:PT1H}")
    @Transactional
    public void purgeExpired() {
        LocalDateTime now = LocalDateTime.now();
        int deleted = jdbcTemplate.update(
                DELETE_EXPIRED_CONVERSATIONS, Timestamp.valueOf(now.minus(retention)));
        int deletedUsage = jdbcTemplate.update(
                DELETE_EXPIRED_USAGE, Timestamp.valueOf(now.minusDays(USAGE_RETENTION_DAYS)));
        log.info("Assistant purge removed {} messages and {} usage rows", deleted, deletedUsage);
    }
}
