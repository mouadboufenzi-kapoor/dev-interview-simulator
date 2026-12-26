package com.interview.simulator.assistant.tools;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

public class LaboboQuizTools {

    private final LaboboToolSession session;
    private final LaboboFlashQuiz quiz;

    public LaboboQuizTools(LaboboToolSession session, LaboboFlashQuiz quiz) {
        this.session = session;
        this.quiz = quiz;
    }

    @Tool(name = "question_flash", description = "Tire une question d'entraînement à poser dans le chat, "
            + "sans sa réponse. La correction se fait ensuite avec corriger_question_flash.")
    public String flashQuestion(
            @ToolParam(description = "Code du profil, par exemple DEVELOPER") String profileCode,
            @ToolParam(required = false, description = "Nom d'une catégorie du profil, par exemple Docker")
            String category,
            @ToolParam(required = false, description = "Junior, Intermédiaire ou Avancé") String difficulty) {
        return session.run("question_flash",
                () -> quiz.draw(session, profileCode, category, difficulty));
    }

    @Tool(name = "corriger_question_flash", description = "Corrige la réponse de la personne à la dernière "
            + "question flash. À appeler seulement quand elle a donné sa lettre.")
    public String correctFlashQuestion(
            @ToolParam(description = "Lettre choisie par la personne : A, B, C, D, E ou F") String answer) {
        return session.run("corriger_question_flash", () -> quiz.correct(session, answer));
    }
}
