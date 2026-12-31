package com.interview.simulator.assistant.daily;

import com.interview.simulator.assistant.daily.DailyChallengeStore.CategoryStat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class DailyChallengeRules {

    static final int MIN_RELIABLE_ANSWERS = 3;
    static final int MAX_TARGETS = 5;
    static final int MAX_EXPLANATION_LENGTH = 170;

    private static final List<String> MISSED_ENDINGS = List.of(
            "Demain, je remets ça. 😏",
            "Note-la, elle tombe en entretien.",
            "On en reparle demain. 🧐");

    private static final List<String> SUCCESS_LINES = List.of(
            "Bonne réponse. Mais une question, ça prouve rien : demain, ce sera plus vicieux. 😏",
            "Juste. Je note, mais je reste méfiant. 🧐",
            "Bien vu. Je note. Demain, je monte d'un cran.");

    private static final Comparator<CategoryStat> WEAKEST_FIRST = Comparator
            .comparingDouble(DailyChallengeRules::rate)
            .thenComparing(CategoryStat::answered, Comparator.reverseOrder())
            .thenComparing(stat -> stat.name().toLowerCase())
            .thenComparing(CategoryStat::id);

    private DailyChallengeRules() {
    }

    public static List<CategoryStat> targets(Collection<CategoryStat> stats) {
        List<CategoryStat> missed = stats.stream()
                .filter(stat -> stat.answered() > 0 && stat.correct() < stat.answered())
                .toList();
        List<CategoryStat> reliable = missed.stream()
                .filter(stat -> stat.answered() >= MIN_RELIABLE_ANSWERS)
                .sorted(WEAKEST_FIRST)
                .toList();
        List<CategoryStat> ordered = new ArrayList<>(reliable);
        missed.stream()
                .filter(stat -> stat.answered() < MIN_RELIABLE_ANSWERS)
                .sorted(WEAKEST_FIRST)
                .forEach(ordered::add);
        return ordered.stream().limit(MAX_TARGETS).toList();
    }

    public static DailyChallengeReason reasonWithoutTarget(Collection<CategoryStat> stats) {
        boolean anyAnswer = stats.stream().anyMatch(stat -> stat.answered() > 0);
        if (!anyAnswer) {
            return DailyChallengeReason.DISCOVERY;
        }
        boolean anyMiss = stats.stream().anyMatch(stat -> stat.correct() < stat.answered());
        return anyMiss ? DailyChallengeReason.RANDOM : DailyChallengeReason.MASTERED;
    }

    public static int streak(Collection<LocalDate> answeredDays, LocalDate today) {
        Set<LocalDate> days = new HashSet<>(answeredDays);
        LocalDate cursor = days.contains(today) ? today : today.minusDays(1);
        int count = 0;
        while (days.contains(cursor)) {
            count++;
            cursor = cursor.minusDays(1);
        }
        return count;
    }

    public static LocalDate weekStart(LocalDate today) {
        return today.minusDays(today.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue());
    }

    public static List<Boolean> week(Collection<LocalDate> answeredDays, LocalDate today) {
        Set<LocalDate> days = new HashSet<>(answeredDays);
        LocalDate monday = weekStart(today);
        List<Boolean> week = new ArrayList<>();
        for (int index = 0; index < 7; index++) {
            week.add(days.contains(monday.plusDays(index)));
        }
        return week;
    }

    public static int todayIndex(LocalDate today) {
        return today.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue();
    }

    public static String line(long seed, boolean correct, String correctOptionExplanation, String explanation) {
        int index = (int) Math.floorMod(seed, 3L);
        if (correct) {
            return SUCCESS_LINES.get(index);
        }
        String reason = firstSentence(correctOptionExplanation);
        if (reason == null) {
            reason = firstSentence(explanation);
        }
        String start = reason == null ? "Raté." : "Raté. " + reason;
        return start + " " + MISSED_ENDINGS.get(index);
    }

    static String firstSentence(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String clean = text.strip().replaceAll("\\s+", " ");
        int end = -1;
        for (int index = 0; index < clean.length() - 1; index++) {
            char current = clean.charAt(index);
            if ((current == '.' || current == '!' || current == '?') && clean.charAt(index + 1) == ' ') {
                end = index + 1;
                break;
            }
        }
        String sentence = end > 0 ? clean.substring(0, end) : clean;
        if (sentence.length() <= MAX_EXPLANATION_LENGTH) {
            return sentence.endsWith(".") || sentence.endsWith("!") || sentence.endsWith("?")
                    ? sentence
                    : sentence + ".";
        }
        int cut = sentence.lastIndexOf(' ', MAX_EXPLANATION_LENGTH - 1);
        return sentence.substring(0, cut > 0 ? cut : MAX_EXPLANATION_LENGTH - 1) + "…";
    }

    private static double rate(CategoryStat stat) {
        return stat.answered() == 0 ? 1.0 : (double) stat.correct() / stat.answered();
    }
}
