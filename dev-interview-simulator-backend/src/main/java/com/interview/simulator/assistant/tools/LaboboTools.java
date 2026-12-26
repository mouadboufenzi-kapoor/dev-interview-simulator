package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.dto.DebriefNextStep;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

public class LaboboTools {

    public static final int MAX_CALLS = 4;
    static final String LIMIT_REACHED = "Limite d'outils atteinte pour ce message. Réponds avec ce que tu as.";
    static final String LOGIN_REQUIRED =
            "La personne n'est pas connectée : ses résultats ne sont pas disponibles. "
                    + "Propose-lui de créer un compte gratuit pour suivre sa progression.";
    static final String TOOL_FAILED = "Donnée indisponible pour le moment. Réponds sans elle.";
    static final String NO_SUGGESTION =
            "Impossible de préparer cette simulation : profil, catégorie ou niveau sans questions. "
                    + "Vérifie avec catalogue puis réessaie, ou réponds sans bouton.";

    private static final Logger log = LoggerFactory.getLogger(LaboboTools.class);

    private final LaboboToolData data;
    private final Long userId;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<DebriefNextStep> suggestion = new AtomicReference<>();

    public LaboboTools(LaboboToolData data, Long userId) {
        this.data = data;
        this.userId = userId;
    }

    @Tool(name = "mon_niveau", description = "Niveau estimé, taux de réussite et nombre de simulations "
            + "de la personne connectée, pour chaque profil qu'elle a pratiqué.")
    public String myLevel() {
        return run("mon_niveau", () -> userId == null ? LOGIN_REQUIRED : data.levels(userId));
    }

    @Tool(name = "mes_points_faibles", description = "Catégories où la personne connectée réussit le moins, "
            + "avec son taux de réussite. À utiliser pour conseiller quoi travailler.")
    public String myWeakPoints() {
        return run("mes_points_faibles", () -> userId == null ? LOGIN_REQUIRED : data.weakCategories(userId));
    }

    @Tool(name = "catalogue", description = "Nombre de questions disponibles. Sans profil : par profil et "
            + "niveau. Avec un code de profil : par catégorie et niveau. Ne renvoie jamais le contenu des questions.")
    public String catalogue(
            @ToolParam(required = false, description = "Code du profil, par exemple DEVELOPER, "
                    + "DEVOPS_CLOUD, AI_ENGINEER, CYBERSECURITY, DATA_SCIENCE, IT_PROJECT_MANAGER")
            String profileCode) {
        return run("catalogue", () -> data.catalogue(profileCode));
    }

    @Tool(name = "proposer_simulation", description = "Prépare un bouton qui lance une simulation. "
            + "Ne lance rien : la personne décide en cliquant. Un seul bouton par réponse.")
    public String suggestSimulation(
            @ToolParam(description = "Code du profil, par exemple DEVELOPER") String profileCode,
            @ToolParam(required = false, description = "Nom exact d'une catégorie du profil, "
                    + "tel que renvoyé par catalogue ou mes_points_faibles") String category,
            @ToolParam(required = false, description = "Junior, Intermédiaire ou Avancé. "
                    + "Par défaut, le niveau actuel de la personne") String difficulty) {
        return run("proposer_simulation", () -> {
            Optional<DebriefNextStep> prepared = data.suggestion(userId, profileCode, category, difficulty);
            if (prepared.isEmpty()) {
                return NO_SUGGESTION;
            }
            suggestion.set(prepared.get());
            return "Bouton prêt : « " + prepared.get().label() + " ». Annonce-le en une phrase, "
                    + "sans recopier d'identifiant.";
        });
    }

    public Optional<DebriefNextStep> suggestion() {
        return Optional.ofNullable(suggestion.get());
    }

    public int callCount() {
        return calls.get();
    }

    private String run(String tool, Supplier<String> action) {
        if (calls.incrementAndGet() > MAX_CALLS) {
            return LIMIT_REACHED;
        }
        try {
            String result = action.get();
            log.debug("Labobo outil {} appelé ({} caractères)", tool, result.length());
            return result;
        } catch (RuntimeException exception) {
            log.warn("Labobo outil {} en échec ({})", tool, exception.getClass().getSimpleName());
            return TOOL_FAILED;
        }
    }
}
