package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.dto.DebriefNextStep;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Optional;

public class LaboboCatalogueTools {

    static final String NO_SUGGESTION =
            "Impossible de préparer cette simulation : profil, catégorie ou niveau sans questions. "
                    + "Vérifie avec catalogue puis réessaie, ou réponds sans bouton.";

    private final LaboboToolSession session;
    private final LaboboToolData data;

    public LaboboCatalogueTools(LaboboToolSession session, LaboboToolData data) {
        this.session = session;
        this.data = data;
    }

    @Tool(name = "catalogue", description = "Nombre de questions disponibles. Sans profil : par profil et "
            + "niveau. Avec un code de profil : par catégorie et niveau. Jamais le contenu des questions.")
    public String catalogue(
            @ToolParam(required = false, description = "Code du profil : DEVELOPER, DEVOPS_CLOUD, "
                    + "AI_ENGINEER, CYBERSECURITY, DATA_SCIENCE ou IT_PROJECT_MANAGER")
            String profileCode) {
        return session.run("catalogue", () -> data.catalogue(profileCode));
    }

    @Tool(name = "proposer_test_niveau", description = "Prépare un bouton qui lance le test de niveau "
            + "(6 questions, 4 minutes, sans inscription). À utiliser au lieu de demander « tu veux le lancer ? ».")
    public String suggestPlacement(
            @ToolParam(required = false, description = "Code du profil visé, par exemple DEVOPS_CLOUD") String profileCode) {
        return session.run("proposer_test_niveau", () -> {
            DebriefNextStep step = data.placement(data.activeProfile(profileCode).orElse(null));
            session.suggest(step);
            return "Bouton prêt : « " + step.label() + " ». Annonce-le en une phrase, sans recopier ce message.";
        });
    }

    @Tool(name = "proposer_simulation", description = "Prépare un bouton qui lance une simulation. "
            + "Ne lance rien : la personne décide en cliquant. Un seul bouton par réponse.")
    public String suggestSimulation(
            @ToolParam(description = "Code du profil, par exemple DEVELOPER") String profileCode,
            @ToolParam(required = false, description = "Nom exact d'une catégorie du profil") String category,
            @ToolParam(required = false, description = "Junior, Intermédiaire ou Avancé") String difficulty) {
        return session.run("proposer_simulation", () -> {
            Optional<DebriefNextStep> prepared =
                    data.suggestion(session.userId(), profileCode, category, difficulty);
            if (prepared.isEmpty()) {
                return NO_SUGGESTION;
            }
            session.suggest(prepared.get());
            return "Bouton prêt : « " + prepared.get().label() + " ». Annonce-le en une phrase, "
                    + "sans recopier d'identifiant.";
        });
    }
}
