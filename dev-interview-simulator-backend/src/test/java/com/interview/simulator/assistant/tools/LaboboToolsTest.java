package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.assistant.dto.DebriefNextStep.NextSimulation;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import org.junit.jupiter.api.Test;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class LaboboToolsTest {

    private static final long USER_ID = 42L;

    private final LaboboToolData data = mock(LaboboToolData.class);

    @Test
    void exposesTheFourToolsToTheModel() {
        ToolCallback[] callbacks = ToolCallbacks.from(new LaboboTools(data, USER_ID));

        assertEquals(Set.of("mon_niveau", "mes_points_faibles", "catalogue", "proposer_simulation"),
                Set.copyOf(Arrays.stream(callbacks).map(callback -> callback.getToolDefinition().name()).toList()));
    }

    @Test
    void guestNeverReachesPersonalData() {
        LaboboTools tools = new LaboboTools(data, null);

        assertEquals(LaboboTools.LOGIN_REQUIRED, tools.myLevel());
        assertEquals(LaboboTools.LOGIN_REQUIRED, tools.myWeakPoints());
        verify(data, never()).levels(any());
        verify(data, never()).weakCategories(any());
    }

    @Test
    void personalDataAlwaysUsesTheBoundUser() {
        given(data.levels(USER_ID)).willReturn("DEVELOPER : niveau Junior");
        given(data.weakCategories(USER_ID)).willReturn("DEVELOPER · JPA : 38 %");
        LaboboTools tools = new LaboboTools(data, USER_ID);

        assertEquals("DEVELOPER : niveau Junior", tools.myLevel());
        assertEquals("DEVELOPER · JPA : 38 %", tools.myWeakPoints());
        verify(data, times(1)).levels(USER_ID);
        verify(data, times(1)).weakCategories(USER_ID);
    }

    @Test
    void stopsAfterTheCallLimit() {
        given(data.catalogue(any())).willReturn("catalogue");
        LaboboTools tools = new LaboboTools(data, USER_ID);

        for (int call = 0; call < LaboboTools.MAX_CALLS; call++) {
            assertEquals("catalogue", tools.catalogue(null));
        }

        assertEquals(LaboboTools.LIMIT_REACHED, tools.catalogue(null));
        verify(data, times(LaboboTools.MAX_CALLS)).catalogue(any());
    }

    @Test
    void keepsTheSuggestionForTheButton() {
        DebriefNextStep step = new DebriefNextStep(DebriefNextStep.KIND_SUGGESTED, "Lancer JPA en Junior",
                new NextSimulation(ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR, 1L,
                        Set.of(7L), Set.of(), Set.of()));
        given(data.suggestion(USER_ID, "DEVELOPER", "JPA", null)).willReturn(Optional.of(step));
        LaboboTools tools = new LaboboTools(data, USER_ID);

        String result = tools.suggestSimulation("DEVELOPER", "JPA", null);

        assertTrue(result.contains("Lancer JPA en Junior"));
        assertEquals(Optional.of(step), tools.suggestion());
    }

    @Test
    void unknownSuggestionLeavesNoButton() {
        given(data.suggestion(any(), any(), any(), any())).willReturn(Optional.empty());
        LaboboTools tools = new LaboboTools(data, USER_ID);

        assertEquals(LaboboTools.NO_SUGGESTION, tools.suggestSimulation("DEVELOPER", "Cuisine", null));
        assertTrue(tools.suggestion().isEmpty());
    }

    @Test
    void failingDataNeverBreaksTheAnswer() {
        given(data.levels(anyLong())).willThrow(new IllegalStateException("base indisponible"));
        LaboboTools tools = new LaboboTools(data, USER_ID);

        assertEquals(LaboboTools.TOOL_FAILED, tools.myLevel());
    }
}
