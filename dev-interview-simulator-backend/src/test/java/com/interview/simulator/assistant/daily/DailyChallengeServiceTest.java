package com.interview.simulator.assistant.daily;

import com.interview.simulator.assistant.daily.DailyChallengeStore.CategoryStat;
import com.interview.simulator.assistant.daily.DailyChallengeStore.OptionRow;
import com.interview.simulator.assistant.daily.DailyChallengeStore.QuestionRow;
import com.interview.simulator.assistant.daily.DailyChallengeStore.Stored;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.service.UserResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DailyChallengeServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 7);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2027-01-07T10:00:00Z"), DailyChallengeService.ZONE);

    @Mock private UserResolver userResolver;
    @Mock private ProfileService profileService;
    @Mock private DailyChallengeStore store;
    @Mock private User user;
    @Mock private Profile profile;

    private DailyChallengeService service;

    @BeforeEach
    void setUp() {
        service = new DailyChallengeService(userResolver, profileService, store, CLOCK);
        lenient().when(user.getId()).thenReturn(5L);
        lenient().when(profile.getId()).thenReturn(7L);
        lenient().when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        lenient().when(profileService.resolveDashboardProfile(null, user)).thenReturn(profile);
        lenient().when(store.answeredDays(eq(5L), any())).thenReturn(List.of());
        lenient().when(store.level(5L, 7L)).thenReturn(Optional.empty());
    }

    @Test
    void aGuestCannotGetADailyChallenge() {
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.empty());

        ApiException exception = assertThrows(ApiException.class, () -> service.today(null));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
    }

    @Test
    void theWeakestCategoryIsTargetedAtTheUserLevel() {
        when(store.findForDay(5L, 7L, TODAY)).thenReturn(Optional.empty(), Optional.of(stored(null, null)));
        when(store.categoryStats(5L, 7L)).thenReturn(List.of(
                new CategoryStat(10L, "Docker", 4, 3), new CategoryStat(11L, "Java", 9, 1)));
        when(store.level(5L, 7L)).thenReturn(Optional.of("INTERMEDIATE"));
        when(store.pick(5L, 7L, 11L, "INTERMEDIATE", true)).thenReturn(Optional.of(42L));
        stubQuestion();

        DailyChallengeResponse response = service.today(null);

        verify(store).insert(5L, 7L, 42L, TODAY, DailyChallengeReason.WEAK_POINT, 11L);
        assertEquals(DailyChallengeResponse.QUESTION, response.state());
        assertEquals(4, response.question().options().size());
        assertNull(response.result());
    }

    @Test
    void anExhaustedWeakCategoryFallsBackToTheNextOne() {
        when(store.findForDay(5L, 7L, TODAY)).thenReturn(Optional.empty(), Optional.of(stored(null, null)));
        when(store.categoryStats(5L, 7L)).thenReturn(List.of(
                new CategoryStat(10L, "Docker", 4, 3), new CategoryStat(11L, "Java", 9, 1)));
        when(store.pick(eq(5L), eq(7L), eq(11L), any(), anyBoolean())).thenReturn(Optional.empty());
        when(store.pick(5L, 7L, 10L, "JUNIOR", true)).thenReturn(Optional.of(42L));
        stubQuestion();

        service.today(null);

        verify(store).insert(5L, 7L, 42L, TODAY, DailyChallengeReason.WEAK_POINT, 10L);
    }

    @Test
    void aNewUserGetsADiscoveryQuestion() {
        when(store.findForDay(5L, 7L, TODAY)).thenReturn(Optional.empty(), Optional.of(stored(null, null)));
        when(store.categoryStats(5L, 7L)).thenReturn(List.of());
        when(store.pick(5L, 7L, null, "JUNIOR", true)).thenReturn(Optional.of(42L));
        when(store.firstCategory(42L)).thenReturn(Optional.of(11L));
        stubQuestion();

        service.today(null);

        verify(store).insert(5L, 7L, 42L, TODAY, DailyChallengeReason.DISCOVERY, 11L);
    }

    @Test
    void noFreshQuestionGivesAnEmptyState() {
        when(store.findForDay(5L, 7L, TODAY)).thenReturn(Optional.empty());
        when(store.categoryStats(5L, 7L)).thenReturn(List.of());
        when(store.pick(eq(5L), eq(7L), isNull(), any(), anyBoolean())).thenReturn(Optional.empty());

        DailyChallengeResponse response = service.today(null);

        assertEquals(DailyChallengeResponse.EMPTY, response.state());
        assertNull(response.question());
        verify(store, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aQuestionRemovedBeforeAnsweringIsReplaced() {
        Stored stale = stored(null, null);
        when(store.findForDay(5L, 7L, TODAY)).thenReturn(Optional.of(stale), Optional.of(stored(null, null)));
        when(store.question(42L)).thenReturn(Optional.of(question(false)), Optional.of(question(true)));
        when(store.categoryStats(5L, 7L)).thenReturn(List.of());
        when(store.pick(5L, 7L, null, "JUNIOR", true)).thenReturn(Optional.of(42L));
        when(store.options(42L)).thenReturn(options());

        service.today(null);

        verify(store).delete(1L);
        verify(store).insert(eq(5L), eq(7L), eq(42L), eq(TODAY), eq(DailyChallengeReason.DISCOVERY), any());
    }

    @Test
    void theOptionsNeverRevealTheAnswerBeforeSubmission() {
        when(store.findForDay(5L, 7L, TODAY)).thenReturn(Optional.of(stored(null, null)));
        stubQuestion();

        DailyChallengeResponse response = service.today(null);

        assertNull(response.result());
        assertEquals(List.of(100L, 101L, 102L, 103L).stream().sorted().toList(),
                response.question().options().stream().map(DailyChallengeResponse.Option::id).sorted().toList());
    }

    @Test
    void aWrongAnswerIsSavedAndExplained() {
        when(store.findById(1L, 5L)).thenReturn(Optional.of(stored(null, null)), Optional.of(stored(100L, false)));
        stubQuestion();

        DailyChallengeResponse response = service.answer(new DailyChallengeAnswerRequest(1L, 100L));

        verify(store).saveAnswer(1L, 100L, false);
        assertEquals(DailyChallengeResponse.ANSWERED, response.state());
        assertFalse(response.result().correct());
        assertEquals(101L, response.result().correctOptionId());
        assertTrue(response.result().laboboLine().startsWith("Raté. La clé n'a pas de hashCode()."));
    }

    @Test
    void answeringTwiceKeepsTheFirstAnswer() {
        when(store.findById(1L, 5L)).thenReturn(Optional.of(stored(101L, true)));
        stubQuestion();

        DailyChallengeResponse response = service.answer(new DailyChallengeAnswerRequest(1L, 100L));

        verify(store, never()).saveAnswer(any(), any(), anyBoolean());
        assertTrue(response.result().correct());
    }

    @Test
    void anOptionFromAnotherQuestionIsRejected() {
        when(store.findById(1L, 5L)).thenReturn(Optional.of(stored(null, null)));
        when(store.options(42L)).thenReturn(options());

        ApiException exception = assertThrows(ApiException.class,
                () -> service.answer(new DailyChallengeAnswerRequest(1L, 999L)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
    }

    @Test
    void someoneElseDailyChallengeIsNotFound() {
        when(store.findById(1L, 5L)).thenReturn(Optional.empty());

        ApiException exception = assertThrows(ApiException.class,
                () -> service.answer(new DailyChallengeAnswerRequest(1L, 100L)));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
    }

    private void stubQuestion() {
        lenient().when(store.question(42L)).thenReturn(Optional.of(question(true)));
        lenient().when(store.options(42L)).thenReturn(options());
    }

    private Stored stored(Long selected, Boolean correct) {
        return new Stored(1L, 7L, 42L, TODAY, DailyChallengeReason.DISCOVERY, 11L, "Java", selected, correct);
    }

    private QuestionRow question(boolean servable) {
        return new QuestionRow(42L, "Une HashMap perd ses clés.", "Pourquoi ?", null, null, "JUNIOR",
                "Explication générale.", servable);
    }

    private List<OptionRow> options() {
        return List.of(
                new OptionRow(100L, "Capacité trop faible", false, null),
                new OptionRow(101L, "hashCode() absent", true, "La clé n'a pas de hashCode(). Détail."),
                new OptionRow(102L, "rehash() oublié", false, null),
                new OptionRow(103L, "Clé objet interdite", false, null));
    }
}
