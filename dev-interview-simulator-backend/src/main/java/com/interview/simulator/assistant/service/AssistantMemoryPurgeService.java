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
        LocalDateTime cutoff = LocalDateTime.now().minus(retention);
        int deleted = jdbcTemplate.update(DELETE_EXPIRED_CONVERSATIONS, Timestamp.valueOf(cutoff));
        log.info("Assistant chat memory purge removed {} messages", deleted);
    }
}
