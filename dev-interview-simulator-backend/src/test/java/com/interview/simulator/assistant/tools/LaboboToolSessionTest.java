package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.assistant.dto.DebriefNextStep.NextSimulation;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import org.junit.jupiter.api.Test;
import org.springframework.ai.support.ToolCallbacks;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class LaboboToolSessionTest {

    private static final long USER_ID = 42L;

    private final LaboboToolData data = mock(LaboboToolData.class);
    private final LaboboFlashQuiz quiz = mock(LaboboFlashQuiz.class);
    private final LaboboToolsFactory factory = new LaboboToolsFactory(data, quiz, true);

    @Test
    void guestOnlyGetsPublicTools() {
        assertEquals(Set.of("catalogue", "proposer_test_niveau", "proposer_simulation", "question_flash", "corriger_question_flash"),
                names(factory.create(null, "conv")));
    }

    @Test
    void signedInUserAlsoGetsCoachTools() {
        assertEquals(Set.of("catalogue", "proposer_test_niveau", "proposer_simulation", "question_flash", "corriger_question_flash",
                        "mon_niveau", "mes_points_faibles", "mes_erreurs_recentes", "mon_historique",
                        "plan_preparation"),
                names(factory.create(USER_ID, "conv")));
    }

    @Test
    void coachToolsRefuseAGuestSession() {
        assertThrows(IllegalArgumentException.class,
                () -> new LaboboCoachTools(new LaboboToolSession(null, "conv"), data));
    }

    @Test
    void personalDataAlwaysUsesTheBoundUser() {
        given(data.levels(USER_ID)).willReturn("niveau");
        given(data.weakCategories(USER_ID)).willReturn("faible");
        given(data.recentMistakes(USER_ID, "Docker", 2)).willReturn("erreurs");
        given(data.history(USER_ID, null)).willReturn("historique");
        LaboboCoachTools coach = new LaboboCoachTools(new LaboboToolSession(USER_ID, "conv"), data);

        assertEquals("niveau", coach.myLevel());
        assertEquals("faible", coach.myWeakPoints());
        assertEquals("erreurs", coach.myRecentMistakes("Docker", 2));
        assertEquals("historique", coach.myHistory(null));
    }

    @Test
    void callLimitIsSharedByAllToolsOfAMessage() {
        given(data.catalogue(any())).willReturn("catalogue");
        given(data.levels(USER_ID)).willReturn("niveau");
        LaboboToolSession session = new LaboboToolSession(USER_ID, "conv");
        LaboboCatalogueTools catalogue = new LaboboCatalogueTools(session, data);
        LaboboCoachTools coach = new LaboboCoachTools(session, data);

        for (int call = 0; call < LaboboToolSession.MAX_CALLS; call++) {
            catalogue.catalogue(null);
        }

        assertEquals(LaboboToolSession.LIMIT_REACHED, coach.myLevel());
        verify(data, times(LaboboToolSession.MAX_CALLS)).catalogue(any());
    }

    @Test
    void suggestionAndPlanFillTheButton() {
        DebriefNextStep step = new DebriefNextStep(DebriefNextStep.KIND_SUGGESTED, "Lancer JPA en Junior",
                new NextSimulation(ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR, 1L,
                        Set.of(7L), Set.of(), Set.of()));
        given(data.suggestion(USER_ID, "DEVELOPER", "JPA", null)).willReturn(Optional.of(step));
        given(data.plan(USER_ID, "DEVELOPER", 3))
                .willReturn(new LaboboToolData.PreparationPlan("Jour 1 : JPA", Optional.of(step)));
        LaboboToolSession session = new LaboboToolSession(USER_ID, "conv");

        assertTrue(new LaboboCatalogueTools(session, data).suggestSimulation("DEVELOPER", "JPA", null)
                .contains("Lancer JPA en Junior"));
        assertEquals(Optional.of(step), session.suggestion());

        LaboboToolSession planSession = new LaboboToolSession(USER_ID, "conv");
        assertEquals("Jour 1 : JPA", new LaboboCoachTools(planSession, data).preparationPlan("DEVELOPER", 3));
        assertEquals(Optional.of(step), planSession.suggestion());
    }

    @Test
    void unknownSuggestionLeavesNoButton() {
        given(data.suggestion(any(), any(), any(), any())).willReturn(Optional.empty());
        LaboboToolSession session = new LaboboToolSession(USER_ID, "conv");

        assertEquals(LaboboCatalogueTools.NO_SUGGESTION,
                new LaboboCatalogueTools(session, data).suggestSimulation("DEVELOPER", "Cuisine", null));
        assertTrue(session.suggestion().isEmpty());
    }

    @Test
    void failingDataNeverBreaksTheAnswer() {
        given(data.levels(anyLong())).willThrow(new IllegalStateException("base indisponible"));

        assertEquals(LaboboToolSession.TOOL_FAILED,
                new LaboboCoachTools(new LaboboToolSession(USER_ID, "conv"), data).myLevel());
    }

    private static Set<String> names(LaboboToolset toolset) {
        List<String> names = toolset.tools().stream()
                .flatMap(tool -> Arrays.stream(ToolCallbacks.from(tool)))
                .map(callback -> callback.getToolDefinition().name())
                .toList();
        assertEquals(names.size(), Set.copyOf(names).size());
        return Set.copyOf(names);
    }
}
