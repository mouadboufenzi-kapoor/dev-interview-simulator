package com.interview.simulator.admin.assistant.service;

import com.interview.simulator.admin.assistant.dto.AssistantMessageSample;
import com.interview.simulator.assistant.service.AssistantDebriefService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.util.List;
import java.util.Set;

@Service
public class AdminAssistantMessagesService {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 100;
    static final int REPLY_LIMIT = 900;
    public static final String KIND_ALL = "all";
    public static final String KIND_CHAT = "chat";
    public static final String KIND_DEBRIEF = "debrief";
    public static final Set<String> KINDS = Set.of(KIND_ALL, KIND_CHAT, KIND_DEBRIEF);

    private static final String RECENT_MESSAGES = """
            SELECT u.content, u."timestamp",
                   (SELECT a.content
                    FROM spring_ai_chat_memory a
                    WHERE a.conversation_id = u.conversation_id
                      AND a.type = 'ASSISTANT'
                      AND a."timestamp" >= u."timestamp"
                    ORDER BY a."timestamp"
                    LIMIT 1)
            FROM spring_ai_chat_memory u
            WHERE u.type = 'USER'
              AND (CAST(? AS VARCHAR) = 'all'
                   OR (CAST(? AS VARCHAR) = 'debrief') = (u.content = CAST(? AS VARCHAR)))
            ORDER BY u."timestamp" DESC
            LIMIT ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public AdminAssistantMessagesService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<AssistantMessageSample> recent(String kind, int limit) {
        int bounded = Math.max(1, Math.min(limit, MAX_LIMIT));
        String chosen = KINDS.contains(kind) ? kind : KIND_ALL;
        return jdbcTemplate.query(RECENT_MESSAGES, (row, index) -> {
            Timestamp askedAt = row.getTimestamp(2);
            String question = row.getString(1);
            boolean debrief = AssistantDebriefService.DEBRIEF_USER_MESSAGE.equals(question);
            return new AssistantMessageSample(
                    askedAt == null ? null : askedAt.toLocalDateTime(),
                    debrief,
                    debrief ? null : question,
                    shorten(row.getString(3)));
        }, chosen, chosen, AssistantDebriefService.DEBRIEF_USER_MESSAGE, bounded);
    }

    static String shorten(String reply) {
        if (reply == null) {
            return null;
        }
        String stripped = reply.strip();
        return stripped.length() <= REPLY_LIMIT ? stripped : stripped.substring(0, REPLY_LIMIT - 1).strip() + "…";
    }
}
