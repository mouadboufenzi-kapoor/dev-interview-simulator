package com.interview.simulator.assistant.service;

import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.simulation.dto.SimulationResultDTO.QuestionStatus;
import com.interview.simulator.simulation.dto.SimulationResultDTO.QuestionSummaryDTO;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class DebriefSignals {

    public static final int DEFAULT_ESTIMATED_TIME_SECONDS = 90;
    static final double FAST_RATIO = 0.35;
    static final double SLOW_RATIO = 0.75;
    static final double QUICK_CORRECT_RATIO = 0.50;
    static final int MIN_RUSHED_WRONG_ANSWERS = 2;
    static final int MIN_TIMEOUTS = 2;
    static final int SHORT_SIMULATION_MAX_QUESTIONS = 6;
    static final int MIN_QUESTIONS_FOR_REGULARITY = 6;
    static final int REGULARITY_GAP_PERCENT = 30;
    static final int MIN_LOWEST_ANSWERS_FOR_RELIABILITY = 2;
    static final int MIN_PLACEMENT_LOWEST_ANSWERS_FOR_RELIABILITY = 1;
    static final int MAX_OBSERVATIONS = 3;

    public enum SignalType {
        INATTENTION,
        PRECIPITATION,
        CHRONO,
        REGULARITY_DROP,
        REGULARITY_RISE,
        HARD_EASE,
        RELIABILITY,
        PACE_FAST,
        PACE_SLOW
    }

    public record Observation(SignalType type, String line) {
    }

    private record Attempt(QuestionSummaryDTO question, double seconds, double ratio) {
    }

    public List<Observation> analyze(
            List<QuestionSummaryDTO> questions, Map<Long, Integer> estimatedTimes, boolean placement) {
        List<QuestionSummaryDTO> all = questions == null ? List.of() : questions;
        Map<Long, Integer> planned = estimatedTimes == null ? Map.of() : estimatedTimes;
        List<Attempt> timed = timedAttempts(all, planned);
        List<Observation> observations = new ArrayList<>();
        add(observations, inattention(all));
        add(observations, precipitation(timed));
        add(observations, chrono(all));
        add(observations, regularity(all));
        add(observations, hardEase(all, timed));
        add(observations, reliability(all, placement));
        add(observations, pace(timed));
        return observations.size() > MAX_OBSERVATIONS
                ? List.copyOf(observations.subList(0, MAX_OBSERVATIONS))
                : List.copyOf(observations);
    }

    private void add(List<Observation> observations, Observation observation) {
        if (observation != null) {
            observations.add(observation);
        }
    }

    private List<Attempt> timedAttempts(List<QuestionSummaryDTO> all, Map<Long, Integer> estimatedTimes) {
        List<Attempt> attempts = new ArrayList<>();
        for (QuestionSummaryDTO question : all) {
            if (question.timeSpentMs() == null) {
                continue;
            }
            double seconds = question.timeSpentMs() / 1000.0;
            double plannedSeconds = plannedSeconds(question, estimatedTimes);
            attempts.add(new Attempt(question, seconds, seconds / plannedSeconds));
        }
        return attempts;
    }

    private double plannedSeconds(QuestionSummaryDTO question, Map<Long, Integer> estimatedTimes) {
        Integer value = question.challengeId() == null ? null : estimatedTimes.get(question.challengeId());
        if (value == null || value <= 0) {
            return DEFAULT_ESTIMATED_TIME_SECONDS;
        }
        return value;
    }

    private Observation inattention(List<QuestionSummaryDTO> all) {
        DifficultyLevel highestCorrect = null;
        for (QuestionSummaryDTO question : all) {
            if (!isAnswered(question) || !Boolean.TRUE.equals(question.isCorrect())
                    || question.difficulty() == null) {
                continue;
            }
            if (highestCorrect == null || question.difficulty().ordinal() > highestCorrect.ordinal()) {
                highestCorrect = question.difficulty();
            }
        }
        if (highestCorrect == null) {
            return null;
        }
        DifficultyLevel highest = highestCorrect;
        List<QuestionSummaryDTO> wrongEasier = all.stream()
                .filter(question -> isAnswered(question)
                        && !Boolean.TRUE.equals(question.isCorrect())
                        && question.difficulty() != null
                        && question.difficulty().ordinal() < highest.ordinal())
                .toList();
        if (wrongEasier.isEmpty()) {
            return null;
        }
        int count = wrongEasier.size();
        String difficultyPart = sharedDifficultyLabel(wrongEasier).orElse("plus faciles");
        String line = "Inattention : " + count + (count == 1 ? " question " : " questions ")
                + difficultyPart + (count == 1 ? " ratée" : " ratées")
                + " alors qu'une question " + label(highest) + " est réussie";
        return new Observation(SignalType.INATTENTION, line);
    }

    private Optional<String> sharedDifficultyLabel(List<QuestionSummaryDTO> questions) {
        DifficultyLevel first = questions.get(0).difficulty();
        boolean same = questions.stream().allMatch(question -> question.difficulty() == first);
        return same ? Optional.of(label(first)) : Optional.empty();
    }

    private Observation precipitation(List<Attempt> timed) {
        List<Attempt> rushed = timed.stream()
                .filter(attempt -> isAnswered(attempt.question())
                        && !Boolean.TRUE.equals(attempt.question().isCorrect())
                        && attempt.ratio() < FAST_RATIO)
                .toList();
        if (rushed.size() < MIN_RUSHED_WRONG_ANSWERS) {
            return null;
        }
        long averageSeconds = Math.round(
                rushed.stream().mapToDouble(Attempt::seconds).average().orElse(0));
        String line = "Précipitation : " + rushed.size() + " réponses fausses données en moins de "
                + percent(FAST_RATIO) + " % du temps prévu (moyenne " + averageSeconds + " s)";
        return new Observation(SignalType.PRECIPITATION, line);
    }

    private Observation chrono(List<QuestionSummaryDTO> all) {
        long count = all.stream()
                .filter(question -> question.status() == QuestionStatus.TIMED_OUT)
                .count();
        if (count == 0) {
            return null;
        }
        boolean detected = count >= MIN_TIMEOUTS || all.size() <= SHORT_SIMULATION_MAX_QUESTIONS;
        if (!detected) {
            return null;
        }
        String line = "Chrono : " + count
                + (count == 1 ? " question hors temps" : " questions hors temps")
                + " sur " + all.size();
        return new Observation(SignalType.CHRONO, line);
    }

    private Observation regularity(List<QuestionSummaryDTO> all) {
        if (all.size() < MIN_QUESTIONS_FOR_REGULARITY) {
            return null;
        }
        int half = all.size() / 2;
        double firstRate = successRate(all.subList(0, half));
        double secondRate = successRate(all.subList(half, all.size()));
        if (Math.abs(firstRate - secondRate) < REGULARITY_GAP_PERCENT) {
            return null;
        }
        boolean drop = secondRate < firstRate;
        SignalType type = drop ? SignalType.REGULARITY_DROP : SignalType.REGULARITY_RISE;
        String trend = drop ? "baisse en fin de test" : "montée en puissance";
        String line = "Régularité : " + Math.round(firstRate) + " % de réussite sur la première moitié, "
                + Math.round(secondRate) + " % sur la seconde (" + trend + ")";
        return new Observation(type, line);
    }

    private double successRate(List<QuestionSummaryDTO> questions) {
        if (questions.isEmpty()) {
            return 0;
        }
        long correct = questions.stream()
                .filter(question -> isAnswered(question) && Boolean.TRUE.equals(question.isCorrect()))
                .count();
        return correct * 100.0 / questions.size();
    }

    private Observation hardEase(List<QuestionSummaryDTO> all, List<Attempt> timed) {
        DifficultyLevel highest = null;
        for (QuestionSummaryDTO question : all) {
            if (question.difficulty() == null) {
                continue;
            }
            if (highest == null || question.difficulty().ordinal() > highest.ordinal()) {
                highest = question.difficulty();
            }
        }
        if (highest == null || highest.ordinal() <= DifficultyLevel.JUNIOR.ordinal()) {
            return null;
        }
        DifficultyLevel target = highest;
        List<Attempt> quick = timed.stream()
                .filter(attempt -> isAnswered(attempt.question())
                        && Boolean.TRUE.equals(attempt.question().isCorrect())
                        && attempt.question().difficulty() == target
                        && attempt.ratio() < QUICK_CORRECT_RATIO)
                .toList();
        if (quick.isEmpty()) {
            return null;
        }
        int count = quick.size();
        long averageSeconds = Math.round(
                quick.stream().mapToDouble(Attempt::seconds).average().orElse(0));
        String line = "Aisance sur le difficile : " + count + (count == 1 ? " question " : " questions ")
                + label(target) + (count == 1 ? " réussie en " : " réussies en ")
                + averageSeconds + " s";
        return new Observation(SignalType.HARD_EASE, line);
    }

    private Observation reliability(List<QuestionSummaryDTO> all, boolean placement) {
        DifficultyLevel lowest = lowestDifficulty(all);
        if (lowest == null) {
            return null;
        }
        List<QuestionSummaryDTO> lowestAnswered = all.stream()
                .filter(question -> isAnswered(question) && question.difficulty() == lowest)
                .toList();
        int minimum = placement
                ? MIN_PLACEMENT_LOWEST_ANSWERS_FOR_RELIABILITY
                : MIN_LOWEST_ANSWERS_FOR_RELIABILITY;
        if (lowestAnswered.size() < minimum) {
            return null;
        }
        boolean anyWrong = lowestAnswered.stream()
                .anyMatch(question -> !Boolean.TRUE.equals(question.isCorrect()));
        if (anyWrong) {
            return null;
        }
        String line = lowestAnswered.size() == 1
                ? "Fiabilité : aucune erreur sur la question " + label(lowest)
                : "Fiabilité : aucune erreur sur les " + lowestAnswered.size() + " questions " + label(lowest);
        return new Observation(SignalType.RELIABILITY, line);
    }

    private DifficultyLevel lowestDifficulty(List<QuestionSummaryDTO> all) {
        DifficultyLevel lowest = null;
        for (QuestionSummaryDTO question : all) {
            if (question.difficulty() == null) {
                continue;
            }
            if (lowest == null || question.difficulty().ordinal() < lowest.ordinal()) {
                lowest = question.difficulty();
            }
        }
        return lowest;
    }

    private Observation pace(List<Attempt> timed) {
        List<Attempt> answered = timed.stream()
                .filter(attempt -> isAnswered(attempt.question()))
                .toList();
        if (answered.isEmpty()) {
            return null;
        }
        double averageRatio = answered.stream().mapToDouble(Attempt::ratio).average().orElse(0);
        if (averageRatio < FAST_RATIO) {
            String line = "Rythme : réponses données en moyenne en " + percent(averageRatio)
                    + " % du temps prévu (très rapide)";
            return new Observation(SignalType.PACE_FAST, line);
        }
        if (averageRatio > SLOW_RATIO) {
            String line = "Rythme : réponses données en moyenne en " + percent(averageRatio)
                    + " % du temps prévu (lent)";
            return new Observation(SignalType.PACE_SLOW, line);
        }
        return null;
    }

    private boolean isAnswered(QuestionSummaryDTO question) {
        return question.status() == QuestionStatus.ANSWERED;
    }

    private int percent(double ratio) {
        return (int) Math.round(ratio * 100);
    }

    private String label(DifficultyLevel difficulty) {
        return switch (difficulty) {
            case JUNIOR -> "Junior";
            case INTERMEDIATE -> "Intermédiaire";
            case ADVANCED -> "Avancé";
        };
    }
}
