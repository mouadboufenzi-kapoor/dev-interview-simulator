package com.interview.simulator.admin.assistant.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AdminAssistantMessagesServiceTest {

    @Test
    void longRepliesAreShortenedAndShortOnesKept() {
        String shortened = AdminAssistantMessagesService.shorten("a".repeat(2000));

        assertEquals(AdminAssistantMessagesService.REPLY_LIMIT, shortened.length());
        assertTrue(shortened.endsWith("…"));
        assertEquals("Salut !", AdminAssistantMessagesService.shorten("  Salut !  "));
        assertNull(AdminAssistantMessagesService.shorten(null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void limitIsBoundedAndUnknownKindFallsBackToAll() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AdminAssistantMessagesService service = new AdminAssistantMessagesService(jdbc);

        service.recent("chat", 5000);
        service.recent("anything", 3);

        verify(jdbc).query(anyString(), any(RowMapper.class), eq("chat"), eq("chat"),
                eq("Donne-moi le débrief de ma simulation."), eq(AdminAssistantMessagesService.MAX_LIMIT));
        verify(jdbc).query(anyString(), any(RowMapper.class), eq("all"), eq("all"),
                eq("Donne-moi le débrief de ma simulation."), eq(3));
    }
}
