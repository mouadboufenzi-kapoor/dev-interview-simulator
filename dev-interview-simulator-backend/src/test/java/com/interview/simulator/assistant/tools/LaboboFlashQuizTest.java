package com.interview.simulator.assistant.tools;

import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeOption;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.profile.entity.Profile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class LaboboFlashQuizTest {

    private ChallengeRepository challenges;
    private LaboboToolData data;
    private FlashQuestionStore store;
    private LaboboFlashQuiz quiz;

    @BeforeEach
    void setUp() {
        challenges = mock(ChallengeRepository.class);
        data = mock(LaboboToolData.class);
        store = new FlashQuestionStore();
        quiz = new LaboboFlashQuiz(challenges, data, store, order -> { });
        Profile profile = mock(Profile.class);
        given(profile.getId()).willReturn(1L);
        given(profile.getName()).willReturn("DevOps & Cloud");
        given(data.activeProfile("DEVOPS_CLOUD")).willReturn(Optional.of(profile));
        given(data.levelFor(any(), eq(profile), any())).willReturn(DifficultyLevel.JUNIOR);
        Challenge challenge = mock(Challenge.class);
        given(challenge.getId()).willReturn(99L);
        given(challenge.getContext()).willReturn("Un conteneur redémarre en boucle.");
        given(challenge.getQuestion()).willReturn("Que vérifies-tu d'abord ?");
        given(challenge.getExplanation()).willReturn("Les logs montrent la cause de l'arrêt.");
        List<ChallengeOption> options = List.of(
                option("Supprimer l'image", false, 2),
                option("Lire les logs du conteneur", true, 1),
                option("Redémarrer la machine", false, 3));
        given(challenge.getOptions()).willReturn(options);
        given(challenges.findFlashCandidate(1L, "JUNIOR", 0L)).willReturn(List.of(99L));
        given(challenges.findById(99L)).willReturn(Optional.of(challenge));
    }

    @Test
    void drawShowsChoicesInOrderButNeverTheAnswer() {
        String text = quiz.draw(new LaboboToolSession(null, "conv"), "DEVOPS_CLOUD", null, null);

        assertTrue(text.contains("A) Lire les logs du conteneur\nB) Supprimer l'image\nC) Redémarrer la machine"));
        assertFalse(text.contains("Les logs montrent"));
        assertTrue(text.endsWith("ne la devine pas et ne donne aucun indice."));
        assertFalse(text.contains("Résultat"));
        assertTrue(store.find("conv").isPresent());
    }

    @Test
    void correctionIsRefusedInTheSameMessageAsTheQuestion() {
        LaboboToolSession session = new LaboboToolSession(null, "conv");
        quiz.draw(session, "DEVOPS_CLOUD", null, null);

        assertEquals(LaboboFlashQuiz.WAIT_FOR_ANSWER, quiz.correct(session, "A"));
        assertTrue(store.find("conv").isPresent());
    }

    @Test
    void nextMessageCorrectsOnceWithTheOfficialExplanation() {
        quiz.draw(new LaboboToolSession(null, "conv"), "DEVOPS_CLOUD", null, null);
        LaboboToolSession next = new LaboboToolSession(null, "conv");

        String wrong = quiz.correct(next, "b");

        assertTrue(wrong.contains("raté"));
        assertTrue(wrong.contains("La bonne réponse était A) Lire les logs du conteneur"));
        assertTrue(wrong.contains("Les logs montrent la cause"));
        assertEquals(LaboboFlashQuiz.NO_PENDING, quiz.correct(next, "A"));
    }

    @Test
    void unreadableAnswerKeepsTheQuestionOpen() {
        quiz.draw(new LaboboToolSession(null, "conv"), "DEVOPS_CLOUD", null, null);
        LaboboToolSession next = new LaboboToolSession(null, "conv");

        assertEquals(LaboboFlashQuiz.UNREADABLE_ANSWER, quiz.correct(next, "je sais pas"));
        assertEquals(LaboboFlashQuiz.UNREADABLE_ANSWER, quiz.correct(next, "F"));
        assertTrue(quiz.correct(next, "A)").contains("bonne réponse"));
    }

    @Test
    void conversationsDoNotShareQuestions() {
        quiz.draw(new LaboboToolSession(null, "conv"), "DEVOPS_CLOUD", null, null);

        assertEquals(LaboboFlashQuiz.NO_PENDING, quiz.correct(new LaboboToolSession(null, "autre"), "A"));
    }

    @Test
    void expiredQuestionCannotBeCorrected() {
        Instant start = Instant.parse("2026-12-26T10:00:00Z");
        MutableClock clock = new MutableClock(start);
        FlashQuestionStore expiring = new FlashQuestionStore(clock);
        expiring.put("conv", 99L, "session");

        clock.now = start.plus(FlashQuestionStore.TTL).plus(Duration.ofSeconds(1));

        assertTrue(expiring.find("conv").isEmpty());
    }

    @Test
    void unknownProfileOrEmptyPoolGivesAClearMessage() {
        given(challenges.findFlashCandidate(anyLong(), any(), anyLong())).willReturn(List.of());

        assertEquals(LaboboFlashQuiz.UNKNOWN_PROFILE, quiz.draw(new LaboboToolSession(null, "c"), "X", null, null));
        assertEquals(LaboboFlashQuiz.NO_QUESTION,
                quiz.draw(new LaboboToolSession(null, "c"), "DEVOPS_CLOUD", null, null));
    }

    @Test
    void letterAnswerIsCorrectedByTheServerWithoutTheModel() {
        quiz.draw(new LaboboToolSession(null, "conv"), "DEVOPS_CLOUD", null, null);

        String reply = quiz.answerDirectly("conv", "c'est la B").orElseThrow();

        assertTrue(reply.startsWith("❌ Raté : tu as choisi B) Supprimer l'image"));
        assertTrue(reply.contains("La bonne réponse était A) Lire les logs du conteneur"));
        assertTrue(reply.contains("Les logs montrent la cause"));
        assertTrue(quiz.answerDirectly("conv", "A").isEmpty());
    }

    @Test
    void rightLetterIsAnnouncedAsSuccess() {
        quiz.draw(new LaboboToolSession(null, "conv"), "DEVOPS_CLOUD", null, null);

        assertTrue(quiz.answerDirectly("conv", " a) ").orElseThrow()
                .startsWith("✅ Bonne réponse : A) Lire les logs du conteneur"));
    }

    @Test
    void onlyLetterMessagesWithAPendingQuestionAreIntercepted() {
        assertTrue(quiz.answerDirectly("conv", "A").isEmpty());
        quiz.draw(new LaboboToolSession(null, "conv"), "DEVOPS_CLOUD", null, null);

        assertTrue(quiz.answerDirectly("conv", "Pourquoi la A ?").isEmpty());
        assertTrue(quiz.answerDirectly("conv", "je pense que c'est A car les logs").isEmpty());
        assertTrue(quiz.answerDirectly("conv", "D").orElseThrow().contains("ne fait pas partie des choix"));
        assertTrue(store.find("conv").isPresent());
    }

    @Test
    void shuffledLettersAreCorrectedAgainstTheOrderThatWasShown() {
        LaboboFlashQuiz reversed = new LaboboFlashQuiz(challenges, data, store, Collections::reverse);
        String shown = reversed.draw(new LaboboToolSession(null, "conv"), "DEVOPS_CLOUD", null, null);

        assertTrue(shown.contains("A) Redémarrer la machine"));
        assertTrue(reversed.answerDirectly("conv", "C").orElseThrow()
                .startsWith("✅ Bonne réponse : C) Lire les logs du conteneur"));
    }

    private static ChallengeOption option(String content, boolean correct, int order) {
        ChallengeOption option = mock(ChallengeOption.class);
        given(option.getContent()).willReturn(content);
        given(option.isCorrect()).willReturn(correct);
        given(option.getDisplayOrder()).willReturn(order);
        return option;
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
