package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.service.DebriefSignals.Observation;
import com.interview.simulator.assistant.service.DebriefSignals.SignalType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.simulation.dto.SimulationResultDTO.QuestionStatus;
import com.interview.simulator.simulation.dto.SimulationResultDTO.QuestionSummaryDTO;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebriefSignalsTest {

    private static final int PLANNED = 100;

    private final DebriefSignals signals = new DebriefSignals();

    @Test
    void veryFastPaceIsDetectedBelowThirtyFivePercentAndIgnoredAtThreshold() {
        List<QuestionSummaryDTO> fast = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 34000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 34000L),
                answered(3L, DifficultyLevel.INTERMEDIATE, true, 34000L),
                answered(4L, DifficultyLevel.INTERMEDIATE, true, 34000L));
        List<QuestionSummaryDTO> atThreshold = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 35000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 35000L),
                answered(3L, DifficultyLevel.INTERMEDIATE, true, 35000L),
                answered(4L, DifficultyLevel.INTERMEDIATE, true, 35000L));

        assertTrue(hasType(analyze(fast, planned(1, 2, 3, 4)), SignalType.PACE_FAST));
        assertFalse(hasType(analyze(atThreshold, planned(1, 2, 3, 4)), SignalType.PACE_FAST));
    }

    @Test
    void slowPaceIsDetectedAboveSeventyFivePercentAndIgnoredAtThreshold() {
        List<QuestionSummaryDTO> slow = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 76000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 76000L));
        List<QuestionSummaryDTO> atThreshold = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 75000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 75000L));

        assertTrue(hasType(analyze(slow, planned(1, 2)), SignalType.PACE_SLOW));
        assertFalse(hasType(analyze(atThreshold, planned(1, 2)), SignalType.PACE_SLOW));
    }

    @Test
    void precipitationIsDetectedAtTwoRushedWrongAnswersAndIgnoredBelow() {
        List<QuestionSummaryDTO> twoRushed = List.of(
                answered(1L, DifficultyLevel.INTERMEDIATE, false, 34000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, false, 34000L),
                answered(3L, DifficultyLevel.JUNIOR, true, 50000L));
        List<QuestionSummaryDTO> oneRushed = List.of(
                answered(1L, DifficultyLevel.INTERMEDIATE, false, 34000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 50000L));
        List<QuestionSummaryDTO> atThreshold = List.of(
                answered(1L, DifficultyLevel.INTERMEDIATE, false, 35000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, false, 35000L),
                answered(3L, DifficultyLevel.JUNIOR, true, 50000L));

        List<Observation> observations = analyze(twoRushed, planned(1, 2, 3));

        Observation precipitation = find(observations, SignalType.PRECIPITATION);
        assertEquals("Précipitation : 2 réponses fausses données en moins de 35 % du temps prévu (moyenne 34 s)",
                precipitation.line());
        assertFalse(hasType(analyze(oneRushed, planned(1, 2)), SignalType.PRECIPITATION));
        assertFalse(hasType(analyze(atThreshold, planned(1, 2, 3)), SignalType.PRECIPITATION));
    }

    @Test
    void inattentionIsDetectedAtOneFailedEasierQuestionAndIgnoredBelow() {
        List<QuestionSummaryDTO> failedJunior = List.of(
                answered(1L, DifficultyLevel.JUNIOR, false, 50000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, true, 50000L));
        List<QuestionSummaryDTO> twoFailedJunior = List.of(
                answered(1L, DifficultyLevel.JUNIOR, false, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, false, 50000L),
                answered(3L, DifficultyLevel.INTERMEDIATE, true, 50000L));
        List<QuestionSummaryDTO> noHigherSuccess = List.of(
                answered(1L, DifficultyLevel.JUNIOR, false, 50000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, false, 50000L));

        Observation single = find(analyze(failedJunior, planned(1, 2)), SignalType.INATTENTION);
        assertEquals("Inattention : 1 question Junior ratée alors qu'une question Intermédiaire est réussie",
                single.line());
        Observation plural = find(analyze(twoFailedJunior, planned(1, 2, 3)), SignalType.INATTENTION);
        assertEquals("Inattention : 2 questions Junior ratées alors qu'une question Intermédiaire est réussie",
                plural.line());
        assertFalse(hasType(analyze(noHigherSuccess, planned(1, 2)), SignalType.INATTENTION));
    }

    @Test
    void chronoIsDetectedAtTwoTimeoutsOrOneInShortSimulationAndIgnoredBelow() {
        List<QuestionSummaryDTO> twoTimeouts = List.of(
                timedOut(1L, DifficultyLevel.JUNIOR, 50000L),
                timedOut(2L, DifficultyLevel.JUNIOR, 50000L),
                answered(3L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(4L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(5L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(6L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(7L, DifficultyLevel.JUNIOR, true, 50000L));
        List<QuestionSummaryDTO> oneTimeoutLongSimulation = List.of(
                timedOut(1L, DifficultyLevel.JUNIOR, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(3L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(4L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(5L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(6L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(7L, DifficultyLevel.JUNIOR, true, 50000L));
        List<QuestionSummaryDTO> oneTimeoutSixQuestions = List.of(
                timedOut(1L, DifficultyLevel.JUNIOR, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(3L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(4L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(5L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(6L, DifficultyLevel.JUNIOR, true, 50000L));

        Observation two = find(analyze(twoTimeouts, planned(1, 2)), SignalType.CHRONO);
        assertEquals("Chrono : 2 questions hors temps sur 7", two.line());
        assertFalse(hasType(analyze(oneTimeoutLongSimulation, planned(1)), SignalType.CHRONO));
        Observation shortSimulation = find(
                analyze(oneTimeoutSixQuestions, planned(1)), SignalType.CHRONO);
        assertEquals("Chrono : 1 question hors temps sur 6", shortSimulation.line());
    }

    @Test
    void hardEaseIsDetectedAtOneQuickSuccessOnHardestDifficultyAndIgnoredBelow() {
        List<QuestionSummaryDTO> quick = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 49000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, true, 49000L));
        List<QuestionSummaryDTO> atThreshold = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, true, 50000L));
        List<QuestionSummaryDTO> juniorOnly = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 10000L));

        Observation hardEase = find(analyze(quick, planned(1, 2)), SignalType.HARD_EASE);
        assertEquals("Aisance sur le difficile : 1 question Intermédiaire réussie en 49 s", hardEase.line());
        assertTrue(analyze(atThreshold, planned(1, 2)).isEmpty());
        assertFalse(hasType(analyze(juniorOnly, planned(1)), SignalType.HARD_EASE));
    }

    @Test
    void regularityDetectsDropAndRiseAndIgnoresSmallGap() {
        List<QuestionSummaryDTO> drop = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(3L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(4L, DifficultyLevel.INTERMEDIATE, true, 50000L),
                answered(5L, DifficultyLevel.INTERMEDIATE, true, 50000L),
                answered(6L, DifficultyLevel.INTERMEDIATE, false, 50000L));
        List<QuestionSummaryDTO> rise = List.of(
                answered(1L, DifficultyLevel.INTERMEDIATE, true, 50000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, false, 50000L),
                answered(3L, DifficultyLevel.INTERMEDIATE, false, 50000L),
                answered(4L, DifficultyLevel.INTERMEDIATE, true, 50000L),
                answered(5L, DifficultyLevel.INTERMEDIATE, true, 50000L),
                answered(6L, DifficultyLevel.INTERMEDIATE, true, 50000L));
        List<QuestionSummaryDTO> smallGap = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(3L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(4L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(5L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(6L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(7L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(8L, DifficultyLevel.JUNIOR, false, 50000L));

        Observation dropObservation = find(analyze(drop, planned(1, 2, 3, 4, 5, 6)),
                SignalType.REGULARITY_DROP);
        assertTrue(dropObservation.line().contains("baisse en fin de test"));
        Observation riseObservation = find(analyze(rise, planned(1, 2, 3, 4, 5, 6)),
                SignalType.REGULARITY_RISE);
        assertTrue(riseObservation.line().contains("montée en puissance"));
        assertTrue(analyze(smallGap, planned(1, 2, 3, 4, 5, 6, 7, 8)).isEmpty());
    }

    @Test
    void reliabilityIsDetectedOnLowestDifficultyWithTwoAnswersAndIgnoredBelow() {
        List<QuestionSummaryDTO> twoCorrect = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 50000L));
        List<QuestionSummaryDTO> oneCorrect = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, true, 50000L));
        List<QuestionSummaryDTO> oneWrong = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, false, 50000L),
                answered(3L, DifficultyLevel.JUNIOR, true, 50000L));
        List<QuestionSummaryDTO> lowestIsIntermediate = List.of(
                answered(1L, DifficultyLevel.JUNIOR, false, 50000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, true, 50000L),
                answered(3L, DifficultyLevel.INTERMEDIATE, true, 50000L));

        Observation reliability = find(analyze(twoCorrect, planned(1, 2)), SignalType.RELIABILITY);
        assertEquals("Fiabilité : aucune erreur sur les 2 questions Junior", reliability.line());
        assertFalse(hasType(analyze(oneCorrect, planned(1, 2)), SignalType.RELIABILITY));
        assertFalse(hasType(analyze(oneWrong, planned(1, 2, 3)), SignalType.RELIABILITY));
        assertFalse(hasType(analyze(lowestIsIntermediate, planned(1, 2, 3)), SignalType.RELIABILITY));
    }

    @Test
    void placementTestDetectsReliabilityWithOneAnswerOnLowestDifficulty() {
        List<QuestionSummaryDTO> questions = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, true, 50000L),
                answered(3L, DifficultyLevel.ADVANCED, true, 50000L));

        Observation reliability = find(
                signals.analyze(questions, planned(1, 2, 3), true), SignalType.RELIABILITY);

        assertEquals("Fiabilité : aucune erreur sur la question Junior", reliability.line());
        assertFalse(hasType(signals.analyze(questions, planned(1, 2, 3), false), SignalType.RELIABILITY));
    }

    @Test
    void timedOutAndUnansweredAreExcludedFromPrecipitation() {
        List<QuestionSummaryDTO> questions = List.of(
                timedOut(1L, DifficultyLevel.JUNIOR, 1000L),
                timedOut(2L, DifficultyLevel.JUNIOR, 1000L),
                unanswered(3L, DifficultyLevel.JUNIOR, 1000L),
                answered(4L, DifficultyLevel.INTERMEDIATE, true, 50000L));

        assertFalse(hasType(analyze(questions, planned(1, 2, 3, 4)), SignalType.PRECIPITATION));
    }

    @Test
    void timedOutAndUnansweredAreExcludedFromInattention() {
        List<QuestionSummaryDTO> questions = List.of(
                answered(1L, DifficultyLevel.INTERMEDIATE, true, 50000L),
                timedOut(2L, DifficultyLevel.JUNIOR, 50000L),
                timedOut(3L, DifficultyLevel.JUNIOR, 50000L),
                unanswered(4L, DifficultyLevel.JUNIOR, null));

        assertFalse(hasType(analyze(questions, planned(1, 2, 3, 4)), SignalType.INATTENTION));
    }

    @Test
    void timedOutAndUnansweredAreExcludedFromPace() {
        List<QuestionSummaryDTO> questions = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 50000L),
                timedOut(3L, DifficultyLevel.JUNIOR, 10000L),
                unanswered(4L, DifficultyLevel.JUNIOR, 10000L),
                timedOut(5L, DifficultyLevel.JUNIOR, 10000L));

        List<Observation> observations = analyze(questions, planned(1, 2, 3, 4, 5));

        assertFalse(hasType(observations, SignalType.PACE_FAST));
        assertFalse(hasType(observations, SignalType.PACE_SLOW));
    }

    @Test
    void timedOutAndUnansweredAreExcludedFromHardEase() {
        List<QuestionSummaryDTO> questions = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                timedOut(2L, DifficultyLevel.INTERMEDIATE, 1000L),
                unanswered(3L, DifficultyLevel.INTERMEDIATE, 1000L));

        assertFalse(hasType(analyze(questions, planned(1, 2, 3)), SignalType.HARD_EASE));
    }

    @Test
    void timedOutOnLowestDifficultyDoesNotBreakReliabilityButDoesNotCountInMinimum() {
        List<QuestionSummaryDTO> twoCorrectAndOneTimedOut = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 50000L),
                timedOut(3L, DifficultyLevel.JUNIOR, 1000L));
        List<QuestionSummaryDTO> oneCorrectAndOneTimedOut = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                timedOut(2L, DifficultyLevel.JUNIOR, 1000L));

        assertTrue(hasType(analyze(twoCorrectAndOneTimedOut, planned(1, 2, 3)),
                SignalType.RELIABILITY));
        assertFalse(hasType(analyze(oneCorrectAndOneTimedOut, planned(1, 2)),
                SignalType.RELIABILITY));
    }

    @Test
    void regularityCountsTimedOutAndUnansweredAsFailed() {
        List<QuestionSummaryDTO> questions = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(3L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(4L, DifficultyLevel.JUNIOR, true, 50000L),
                unanswered(5L, DifficultyLevel.JUNIOR, null),
                unanswered(6L, DifficultyLevel.JUNIOR, null));

        Observation drop = find(analyze(questions, planned(1, 2, 3, 4, 5, 6)), SignalType.REGULARITY_DROP);

        assertEquals("Régularité : 100 % de réussite sur la première moitié, 33 % sur la seconde "
                + "(baisse en fin de test)", drop.line());
    }

    @Test
    void priorityOrderIsRespectedAndAtMostThreeLinesAreKept() {
        List<QuestionSummaryDTO> questions = List.of(
                answered(1L, DifficultyLevel.JUNIOR, false, 10000L),
                answered(2L, DifficultyLevel.JUNIOR, false, 10000L),
                answered(3L, DifficultyLevel.INTERMEDIATE, true, 10000L),
                answered(4L, DifficultyLevel.JUNIOR, true, 10000L),
                answered(5L, DifficultyLevel.JUNIOR, true, 10000L),
                timedOut(6L, DifficultyLevel.JUNIOR, 10000L));

        List<Observation> observations = analyze(questions, planned(1, 2, 3, 4, 5, 6));

        assertEquals(3, observations.size());
        assertEquals(List.of(SignalType.INATTENTION, SignalType.PRECIPITATION, SignalType.CHRONO),
                types(observations));
    }

    @Test
    void lowerPrioritySignalsFollowRegularityThenHardEaseThenReliabilityThenPace() {
        List<QuestionSummaryDTO> questions = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 10000L),
                answered(2L, DifficultyLevel.JUNIOR, true, 10000L),
                answered(3L, DifficultyLevel.JUNIOR, true, 10000L),
                answered(4L, DifficultyLevel.INTERMEDIATE, true, 10000L),
                answered(5L, DifficultyLevel.INTERMEDIATE, true, 10000L),
                answered(6L, DifficultyLevel.INTERMEDIATE, false, 60000L));

        List<Observation> observations = analyze(questions, planned(1, 2, 3, 4, 5, 6));

        assertEquals(List.of(SignalType.REGULARITY_DROP, SignalType.HARD_EASE, SignalType.RELIABILITY),
                types(observations));
    }

    @Test
    void questionsWithoutRecordedTimeAreIgnored() {
        List<QuestionSummaryDTO> questions = List.of(
                answered(1L, DifficultyLevel.INTERMEDIATE, false, null),
                answered(2L, DifficultyLevel.INTERMEDIATE, false, null),
                answered(3L, DifficultyLevel.JUNIOR, false, 50000L),
                answered(4L, DifficultyLevel.JUNIOR, false, 50000L));

        List<Observation> observations = analyze(questions, planned(1, 2, 3, 4));

        assertTrue(observations.isEmpty());
    }

    @Test
    void defaultEstimatedTimeIsNinetySeconds() {
        List<QuestionSummaryDTO> rushedAgainstDefault = List.of(
                answered(1L, DifficultyLevel.INTERMEDIATE, false, 30000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, false, 30000L));
        List<QuestionSummaryDTO> comfortableAgainstPlanned = List.of(
                answered(1L, DifficultyLevel.INTERMEDIATE, false, 30000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, false, 30000L));
        List<QuestionSummaryDTO> partialMap = List.of(
                answered(1L, DifficultyLevel.INTERMEDIATE, false, 30000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, false, 30000L));

        assertTrue(hasType(analyze(rushedAgainstDefault, Map.of()), SignalType.PRECIPITATION));
        assertTrue(analyze(comfortableAgainstPlanned, Map.of(1L, 40, 2L, 40)).isEmpty());
        assertTrue(hasType(analyze(partialMap, Map.of(1L, 100)), SignalType.PRECIPITATION));
    }

    @Test
    void noSignalDetectedReturnsEmptyList() {
        List<QuestionSummaryDTO> questions = List.of(
                answered(1L, DifficultyLevel.JUNIOR, false, 50000L),
                answered(2L, DifficultyLevel.JUNIOR, false, 50000L),
                answered(3L, DifficultyLevel.INTERMEDIATE, false, 50000L),
                answered(4L, DifficultyLevel.INTERMEDIATE, false, 50000L));

        assertTrue(analyze(questions, planned(1, 2, 3, 4)).isEmpty());
    }

    @Test
    void threeQuestionSimulationDetectsChronoWithoutRegularity() {
        List<QuestionSummaryDTO> questions = List.of(
                answered(1L, DifficultyLevel.JUNIOR, true, 50000L),
                answered(2L, DifficultyLevel.INTERMEDIATE, false, 10000L),
                timedOut(3L, DifficultyLevel.JUNIOR, 50000L));

        List<Observation> observations = analyze(questions, planned(1, 2, 3));

        assertTrue(hasType(observations, SignalType.CHRONO));
        assertFalse(hasType(observations, SignalType.REGULARITY_DROP));
        assertFalse(hasType(observations, SignalType.REGULARITY_RISE));
    }

    private List<Observation> analyze(List<QuestionSummaryDTO> questions, Map<Long, Integer> estimatedTimes) {
        return signals.analyze(questions, estimatedTimes, false);
    }

    private List<SignalType> types(List<Observation> observations) {
        return observations.stream().map(Observation::type).toList();
    }

    private boolean hasType(List<Observation> observations, SignalType type) {
        return observations.stream().anyMatch(observation -> observation.type() == type);
    }

    private Observation find(List<Observation> observations, SignalType type) {
        return observations.stream()
                .filter(observation -> observation.type() == type)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Signal absent : " + type));
    }

    private Map<Long, Integer> planned(int... ids) {
        Map<Long, Integer> map = new HashMap<>();
        for (int id : ids) {
            map.put((long) id, PLANNED);
        }
        return map;
    }

    private QuestionSummaryDTO answered(
            long id, DifficultyLevel difficulty, boolean correct, Long timeSpentMs) {
        return question(id, difficulty, QuestionStatus.ANSWERED, correct, timeSpentMs);
    }

    private QuestionSummaryDTO timedOut(long id, DifficultyLevel difficulty, Long timeSpentMs) {
        return question(id, difficulty, QuestionStatus.TIMED_OUT, false, timeSpentMs);
    }

    private QuestionSummaryDTO unanswered(long id, DifficultyLevel difficulty, Long timeSpentMs) {
        return question(id, difficulty, QuestionStatus.UNANSWERED, false, timeSpentMs);
    }

    private QuestionSummaryDTO question(
            long id,
            DifficultyLevel difficulty,
            QuestionStatus status,
            boolean correct,
            Long timeSpentMs) {
        return new QuestionSummaryDTO(
                id,
                "Titre",
                "Contexte",
                "Énoncé",
                "Option choisie",
                "Bonne réponse",
                correct,
                status,
                "Explication",
                1,
                timeSpentMs,
                List.of("Docker"),
                List.of("Debugging"),
                difficulty);
    }
}
