package com.interview.simulator.assistant.service;

import com.interview.simulator.simulation.dto.SimulationResultDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Component
public class DebriefFallbackWriter {

    private static final String CONSOLIDATE_RECOMMENDATION =
            " Relance une simulation complète pour consolider tes acquis.";
    private static final String READY_RECOMMENDATION =
            " Enchaîne 2 ou 3 simulations pour confirmer que tu es prêt.";
    private static final int FRAGILE_MAX_SCORE = 50;
    private static final int ENCOURAGING_MAX_SCORE = 65;
    private static final int SOLID_MAX_SCORE = 80;
    private static final int PERFECT_SCORE = 100;
    private static final int EXPLANATION_MIN_SCORE = 50;
    private static final String JUNIOR_LEVEL = "Junior";
    private static final String BEGINNER_LEVEL = "Débutant";
    private static final String DEFAULT_LEVEL = "profil visé";

    private enum Verdict {
        FRAGILE,
        ENCOURAGING,
        SOLID,
        READY
    }

    public record CompetencyComparison(
            String name,
            int beforeCorrect,
            int beforeTotal,
            int afterCorrect,
            int afterTotal) {
    }

    public record Comparison(int previousScorePercent, List<CompetencyComparison> competencies) {
    }

    public record DifficultyBreakdown(String label, int correct, int total) {
    }

    public record ProfileHistory(long previousCount, String lastType, String lastDifficulty,
                                 int lastScorePercent) {
    }

    public record DebriefFacts(
            String profileName,
            String difficulty,
            String mode,
            boolean placement,
            String estimatedLevel,
            String nextPlacementLevel,
            int scorePercent,
            int correctAnswers,
            int answeredQuestions,
            int totalQuestions,
            int timedOutQuestions,
            int unansweredQuestions,
            long averageSecondsPerQuestion,
            List<SimulationResultDTO.CompetencyResult> categories,
            List<SimulationResultDTO.CompetencyResult> skills,
            List<SimulationResultDTO.CompetencyResult> weakCategories,
            List<SimulationResultDTO.CompetencyResult> weakSkills,
            Comparison comparison,
            List<DifficultyBreakdown> difficultyBreakdown,
            ProfileHistory profileHistory) {
    }

    public String write(DebriefFacts facts) {
        Verdict verdict = verdictFor(facts.scorePercent());
        SimulationResultDTO.CompetencyResult weakest = weakest(facts);
        StringBuilder text = new StringBuilder(verdictSentence(verdict, facts));
        String link = previousAttemptSentence(facts);
        text.append(link.isEmpty() ? levelExplanation(facts) : link);
        text.append(weakPointSentence(facts, weakest));
        text.append(actionSentence(facts, weakest, verdict));
        return text.toString();
    }

    private Verdict verdictFor(int score) {
        if (score < FRAGILE_MAX_SCORE) {
            return Verdict.FRAGILE;
        }
        if (score < ENCOURAGING_MAX_SCORE) {
            return Verdict.ENCOURAGING;
        }
        if (score < SOLID_MAX_SCORE) {
            return Verdict.SOLID;
        }
        return Verdict.READY;
    }

    private String verdictSentence(Verdict verdict, DebriefFacts facts) {
        String result = facts.scorePercent() + " % en " + profileLabel(facts)
                + " (" + facts.correctAnswers() + "/" + facts.totalQuestions() + ").";
        return switch (verdict) {
            case FRAGILE -> "Devant un recruteur, là, tu passerais pour fragile : " + result;
            case ENCOURAGING -> "Tu tiens la route sur les bases, mais un recruteur sentirait vite tes limites : "
                    + result;
            case SOLID -> "Franchement, c'est solide pour un " + levelLabel(facts) + " : " + result;
            case READY -> "Là, tu serais crédible en entretien " + levelLabel(facts) + " : " + result;
        };
    }

    private String previousAttemptSentence(DebriefFacts facts) {
        if (facts.comparison() != null) {
            int previousScore = facts.comparison().previousScorePercent();
            return " Par rapport à ta simulation précédente, tu "
                    + trend(previousScore, facts.scorePercent())
                    + " : " + previousScore + " % avant, " + facts.scorePercent() + " % maintenant.";
        }
        ProfileHistory history = facts.profileHistory();
        if (history == null) {
            return "";
        }
        return " Par rapport à ta simulation précédente (" + history.lastType() + ", "
                + history.lastDifficulty() + "), tu "
                + trend(history.lastScorePercent(), facts.scorePercent())
                + " : " + history.lastScorePercent() + " % avant, " + facts.scorePercent() + " % maintenant.";
    }

    private String trend(int previousScore, int currentScore) {
        if (currentScore > previousScore) {
            return "progresses";
        }
        if (currentScore < previousScore) {
            return "recules";
        }
        return "stagnes";
    }

    private String levelExplanation(DebriefFacts facts) {
        String estimated = facts.estimatedLevel();
        boolean lowLevel = JUNIOR_LEVEL.equals(estimated) || BEGINNER_LEVEL.equals(estimated);
        if (!lowLevel || facts.scorePercent() < EXPLANATION_MIN_SCORE) {
            return "";
        }
        String dominant = dominantCorrectDifficulty(facts.difficultyBreakdown());
        if (dominant == null) {
            return "";
        }
        return " Tes bonnes réponses viennent surtout des questions " + dominant
                + " : c'est pour ça que le niveau estimé reste " + estimated + ".";
    }

    private String dominantCorrectDifficulty(List<DifficultyBreakdown> breakdown) {
        if (breakdown == null || breakdown.isEmpty()) {
            return null;
        }
        DifficultyBreakdown dominant = null;
        for (DifficultyBreakdown item : breakdown) {
            if (item.correct() <= 0) {
                continue;
            }
            if (dominant == null || item.correct() > dominant.correct()) {
                dominant = item;
            }
        }
        return dominant == null ? null : dominant.label();
    }

    private String weakPointSentence(DebriefFacts facts, SimulationResultDTO.CompetencyResult weakest) {
        if (weakest == null) {
            return facts.scorePercent() >= PERFECT_SCORE
                    ? " Aucun point faible : tu as tout bon sur cette simulation."
                    : " Aucun point faible net sur cette simulation.";
        }
        return " Ton point faible, c'est " + competency(weakest)
                + " : un recruteur te ferait travailler ça.";
    }

    private String actionSentence(DebriefFacts facts, SimulationResultDTO.CompetencyResult weakest,
                                  Verdict verdict) {
        if (facts.placement() && facts.nextPlacementLevel() != null
                && !facts.nextPlacementLevel().isBlank()) {
            String continuation = " Continue le test en niveau " + facts.nextPlacementLevel();
            if (weakest != null) {
                return continuation + ", en surveillant " + weakest.name() + '.';
            }
            return continuation + '.';
        }
        if (verdict == Verdict.READY) {
            return READY_RECOMMENDATION;
        }
        if (weakest != null) {
            return " Lance une simulation ciblée sur " + weakest.name() + '.';
        }
        return CONSOLIDATE_RECOMMENDATION;
    }

    private String levelLabel(DebriefFacts facts) {
        if (facts.estimatedLevel() != null && !facts.estimatedLevel().isBlank()) {
            return facts.estimatedLevel();
        }
        if (facts.difficulty() != null && !facts.difficulty().isBlank()) {
            return facts.difficulty();
        }
        return DEFAULT_LEVEL;
    }

    private SimulationResultDTO.CompetencyResult weakest(DebriefFacts facts) {
        List<SimulationResultDTO.CompetencyResult> weak = firstNonEmpty(facts.weakCategories(), facts.weakSkills());
        return weak.isEmpty() ? null : weak.get(0);
    }

    private List<SimulationResultDTO.CompetencyResult> firstNonEmpty(
            List<SimulationResultDTO.CompetencyResult> first,
            List<SimulationResultDTO.CompetencyResult> second) {
        if (first != null && !first.isEmpty()) {
            return first;
        }
        if (second != null && !second.isEmpty()) {
            return second;
        }
        return List.of();
    }

    private String profileLabel(DebriefFacts facts) {
        String profile = facts.profileName() == null || facts.profileName().isBlank()
                ? "entretien technique"
                : facts.profileName();
        if (facts.difficulty() == null || facts.difficulty().isBlank()) {
            return profile;
        }
        return profile + " " + facts.difficulty();
    }

    private String competency(SimulationResultDTO.CompetencyResult result) {
        return result.name() + " (" + result.correct() + "/" + result.total() + ")";
    }
}
