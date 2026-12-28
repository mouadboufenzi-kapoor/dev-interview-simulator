package com.interview.simulator.assistant.verdict;

import com.interview.simulator.assistant.chat.AssistantChatGateway;
import com.interview.simulator.assistant.chat.ChatResult;
import com.interview.simulator.assistant.tools.LaboboToolData;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.user.dto.UserLevelResponse;
import com.interview.simulator.user.dto.UserStatsResponse.StatEntry;
import com.interview.simulator.user.dto.UserStatsResponse.WeakPointEntry;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.service.UserLevelService;
import com.interview.simulator.user.service.UserResolver;
import com.interview.simulator.user.service.UserStatsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LaboboVerdictServiceTest {

    private final UserResolver userResolver = mock(UserResolver.class);
    private final UserStatsService statsService = mock(UserStatsService.class);
    private final UserLevelService levelService = mock(UserLevelService.class);
    private final ProfileService profileService = mock(ProfileService.class);
    private final LaboboToolData toolData = mock(LaboboToolData.class);
    private final AssistantChatGateway gateway = mock(AssistantChatGateway.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-28T10:00:00Z"), ZoneId.of("UTC"));
    private LaboboVerdictService service;
    private final User user = mock(User.class);
    private final Profile profile = mock(Profile.class);

    @BeforeEach
    void setUp() {
        service = new LaboboVerdictService(userResolver, statsService, levelService, profileService, toolData,
                gateway, new VerdictFallbackWriter(), jdbc, clock, "prompt");
        when(user.getId()).thenReturn(5L);
        when(profile.getId()).thenReturn(7L);
        when(profile.getName()).thenReturn("Développeur");
        when(profile.getCode()).thenReturn("DEVELOPER");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileService.resolveDashboardProfile(null, user)).thenReturn(profile);
        when(levelService.getCurrentProgress(null))
                .thenReturn(new UserLevelResponse("JUNIOR", "INTERMEDIATE", 10, 20, 60, 70, 2, 3, 2));
        when(toolData.suggestion(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(statsService.getStats(0, 1, null)).thenReturn(VerdictRulesTest.stats(3, 18, 62.0, 60.0,
                List.of(new StatEntry(1L, "Java", 8, 7, 87.5)),
                List.of(new WeakPointEntry(2L, "Spring", 6, 2, 33.0, "CATEGORY"))));
    }

    @SuppressWarnings("unchecked")
    private void stored(String signature, String sentence, java.time.LocalDate day, int count) {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(5L))).thenAnswer(invocation -> {
            RowMapper<Object> mapper = invocation.getArgument(1);
            java.sql.ResultSet row = mock(java.sql.ResultSet.class);
            when(row.getString(1)).thenReturn(signature);
            when(row.getString(2)).thenReturn(sentence);
            when(row.getDate(3)).thenReturn(day == null ? null : java.sql.Date.valueOf(day));
            when(row.getInt(4)).thenReturn(count);
            return List.of(mapper.mapRow(row, 0));
        });
    }

    @Test
    void guestsAreRefused() {
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.empty());

        ApiException error = assertThrows(ApiException.class, service::verdict);

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
    }

    @Test
    void unchangedStatsReuseTheStoredSentenceWithoutCallingTheModel() {
        stored("7:3:18", "Déjà écrit.", java.time.LocalDate.of(2026, 12, 27), 1);

        LaboboVerdictResponse verdict = service.verdict();

        assertEquals("Déjà écrit.", verdict.sentence());
        assertEquals("ON_THE_FENCE", verdict.stamp());
        assertEquals("EN BALANCE", verdict.stampLabel());
        verify(gateway, never()).chat(anyString(), anyList(), anyString());
    }

    @Test
    void newSimulationGeneratesOneSentenceAndStoresIt() {
        stored("7:2:12", "Ancien.", java.time.LocalDate.of(2026, 12, 28), 1);
        when(gateway.chat(anyString(), anyList(), anyString()))
                .thenReturn(new ChatResult("Tu tiens sur **Java**, mais Spring te trahit.", "groq", 0));

        LaboboVerdictResponse verdict = service.verdict();

        assertEquals("Tu tiens sur Java, mais Spring te trahit.", verdict.sentence());
        assertEquals("Java", verdict.strong());
        assertEquals("Spring", verdict.weak());
        verify(jdbc).update(anyString(), eq(5L), eq("7:3:18"), eq("ON_THE_FENCE"),
                eq("Tu tiens sur Java, mais Spring te trahit."), eq("groq"), any(), eq(2));
    }

    @Test
    void dailyCapUsesTheFallbackSentence() {
        stored("7:2:12", "Ancien.", java.time.LocalDate.of(2026, 12, 28), LaboboVerdictService.MAX_DAILY_GENERATIONS);

        LaboboVerdictResponse verdict = service.verdict();

        verify(gateway, never()).chat(anyString(), anyList(), anyString());
        assertTrue(verdict.sentence().contains("Spring"));
        verify(jdbc).update(anyString(), eq(5L), eq("7:3:18"), eq("ON_THE_FENCE"), anyString(),
                eq("fallback"), any(), eq(LaboboVerdictService.MAX_DAILY_GENERATIONS));
    }

    @Test
    void modelFailureFallsBackToTheWrittenSentence() {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(5L))).thenReturn(List.of());
        when(gateway.chat(anyString(), anyList(), anyString())).thenThrow(new IllegalStateException("down"));

        LaboboVerdictResponse verdict = service.verdict();

        assertTrue(verdict.sentence().startsWith("Tu tiens la route sur Java"));
    }

    @Test
    void newcomersGetAnInvitationWithoutAnyModelCall() {
        when(statsService.getStats(0, 1, null))
                .thenReturn(VerdictRulesTest.stats(0, 0, null, null, List.of(), List.of()));

        LaboboVerdictResponse verdict = service.verdict();

        assertEquals("NEW", verdict.stamp());
        assertEquals(VerdictFallbackWriter.NEW_SENTENCE, verdict.sentence());
        verify(gateway, never()).chat(anyString(), anyList(), anyString());
    }

    @Test
    void cleanRejectsEmptyOrTooLongReplies() {
        assertNull(LaboboVerdictService.clean("   "));
        assertNull(LaboboVerdictService.clean("a".repeat(400)));
        assertEquals("Verdict net.", LaboboVerdictService.clean("<think>hmm</think> « Verdict net. »"));
    }
}
