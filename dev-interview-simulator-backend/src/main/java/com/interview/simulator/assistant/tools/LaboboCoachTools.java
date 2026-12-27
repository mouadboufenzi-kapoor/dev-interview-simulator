package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.tools.LaboboToolData.PreparationPlan;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

public class LaboboCoachTools {

    private final LaboboToolSession session;
    private final LaboboToolData data;

    public LaboboCoachTools(LaboboToolSession session, LaboboToolData data) {
        if (session.userId() == null) {
            throw new IllegalArgumentException("Les outils personnels exigent un utilisateur connecté.");
        }
        this.session = session;
        this.data = data;
    }

    @Tool(name = "mon_niveau", description = "Niveau, taux de réussite et nombre de simulations de la personne, "
            + "pour chaque profil pratiqué.")
    public String myLevel() {
        return session.run("mon_niveau", () -> data.levels(session.userId()));
    }

    @Tool(name = "mes_points_faibles", description = "Catégories où la personne réussit le moins, "
            + "avec son taux de réussite.")
    public String myWeakPoints() {
        return session.run("mes_points_faibles", () -> data.weakCategories(session.userId()));
    }

    @Tool(name = "mes_erreurs_recentes", description = "Dernières questions ratées par la personne, déjà "
            + "corrigées : sa réponse, la bonne réponse et l'explication. Pour l'aider à comprendre une erreur.")
    public String myRecentMistakes(
            @ToolParam(required = false, description = "Mot-clé du sujet ou de la catégorie, par exemple Docker")
            String topic,
            @ToolParam(required = false, description = "Nombre d'erreurs, de 1 à 5 (3 par défaut)")
            Integer count) {
        return session.run("mes_erreurs_recentes", () -> data.recentMistakes(session.userId(), topic, count));
    }

    @Tool(name = "mon_historique", description = "Dernières simulations terminées : date, profil, type, "
            + "niveau et score.")
    public String myHistory(
            @ToolParam(required = false, description = "Nombre de simulations, de 1 à 10 (5 par défaut)")
            Integer count) {
        return session.run("mon_historique", () -> data.history(session.userId(), count));
    }

    @Tool(name = "plan_preparation", description = "Plan jour par jour pour préparer un entretien, construit "
            + "sur les points faibles et le niveau de la personne. Prépare aussi le bouton du jour 1.")
    public String preparationPlan(
            @ToolParam(description = "Code du profil, par exemple DEVELOPER") String profileCode,
            @ToolParam(required = false, description = "Nombre de jours avant l'entretien, de 1 à 14 (5 par défaut)")
            Integer days) {
        return session.run("plan_preparation", () -> {
            PreparationPlan plan = data.plan(session.userId(), profileCode, days);
            plan.firstDay().ifPresent(session::suggest);
            return plan.text();
        });
    }
}
