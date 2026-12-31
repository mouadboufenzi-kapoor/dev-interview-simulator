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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;

@Service
public class DailyChallengeService {

    static final ZoneId ZONE = ZoneId.of("Europe/Paris");
    static final String DEFAULT_LEVEL = "JUNIOR";
    static final int STREAK_LOOKBACK_DAYS = 400;

    private final UserResolver userResolver;
    private final ProfileService profileService;
    private final DailyChallengeStore store;
    private final Clock clock;

    @Autowired
    public DailyChallengeService(UserResolver userResolver, ProfileService profileService, DailyChallengeStore store) {
        this(userResolver, profileService, store, Clock.system(ZONE));
    }

    DailyChallengeService(UserResolver userResolver, ProfileService profileService, DailyChallengeStore store,
                          Clock clock) {
        this.userResolver = userResolver;
        this.profileService = profileService;
        this.store = store;
        this.clock = clock;
    }

    public DailyChallengeResponse today(Long profileId) {
        User user = currentUser();
        Profile profile = profileService.resolveDashboardProfile(profileId, user);
        LocalDate today = LocalDate.now(clock);
        Optional<Stored> stored = store.findForDay(user.getId(), profile.getId(), today);
        if (stored.isPresent() && !stored.get().answered() && !servable(stored.get().challengeId())) {
            store.delete(stored.get().id());
            stored = Optional.empty();
        }
        if (stored.isEmpty()) {
            assign(user.getId(), profile.getId(), today);
            stored = store.findForDay(user.getId(), profile.getId(), today);
        }
        return stored.map(value -> build(user.getId(), value, today))
                .orElseGet(() -> empty(user.getId(), profile.getId(), today));
    }

    public DailyChallengeResponse answer(DailyChallengeAnswerRequest request) {
        User user = currentUser();
        LocalDate today = LocalDate.now(clock);
        Stored stored = store.findById(request.dailyChallengeId(), user.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Ce défi n'existe pas."));
        if (stored.answered()) {
            return build(user.getId(), stored, today);
        }
        OptionRow chosen = store.options(stored.challengeId()).stream()
                .filter(option -> option.id().equals(request.optionId()))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                        "Cette réponse ne fait pas partie du défi."));
        store.saveAnswer(stored.id(), chosen.id(), chosen.correct());
        Stored saved = store.findById(stored.id(), user.getId()).orElse(stored);
        return build(user.getId(), saved, today);
    }

    private void assign(Long userId, Long profileId, LocalDate today) {
        List<CategoryStat> stats = store.categoryStats(userId, profileId);
        String level = store.level(userId, profileId).orElse(DEFAULT_LEVEL);
        for (CategoryStat target : DailyChallengeRules.targets(stats)) {
            Optional<Long> picked = pickIn(userId, profileId, target.id(), level);
            if (picked.isPresent()) {
                store.insert(userId, profileId, picked.get(), today, DailyChallengeReason.WEAK_POINT, target.id());
                return;
            }
        }
        Optional<Long> picked = pickIn(userId, profileId, null, level);
        picked.ifPresent(challengeId -> store.insert(userId, profileId, challengeId, today,
                DailyChallengeRules.reasonWithoutTarget(stats), store.firstCategory(challengeId).orElse(null)));
    }

    private Optional<Long> pickIn(Long userId, Long profileId, Long categoryId, String level) {
        return store.pick(userId, profileId, categoryId, level, true)
                .or(() -> store.pick(userId, profileId, categoryId, null, true))
                .or(() -> store.pick(userId, profileId, categoryId, level, false))
                .or(() -> store.pick(userId, profileId, categoryId, null, false));
    }

    private boolean servable(Long challengeId) {
        return store.question(challengeId).map(QuestionRow::servable).orElse(false);
    }

    private DailyChallengeResponse build(Long userId, Stored stored, LocalDate today) {
        Optional<QuestionRow> question = store.question(stored.challengeId());
        if (question.isEmpty()) {
            return empty(userId, stored.profileId(), today);
        }
        List<OptionRow> options = store.options(stored.challengeId());
        List<DailyChallengeResponse.Option> shuffled = new ArrayList<>(options.stream()
                .map(option -> new DailyChallengeResponse.Option(option.id(), option.content()))
                .toList());
        Collections.shuffle(shuffled, new Random(stored.id()));
        QuestionRow row = question.get();
        DailyChallengeResponse.Question view = new DailyChallengeResponse.Question(
                row.context(), row.question(), row.codeSnippet(), row.codeLanguage(), shuffled);
        DailyChallengeResponse.Result result = stored.answered() ? result(stored, row, options) : null;
        List<LocalDate> days = store.answeredDays(userId, today.minusDays(STREAK_LOOKBACK_DAYS));
        return new DailyChallengeResponse(
                stored.answered() ? DailyChallengeResponse.ANSWERED : DailyChallengeResponse.QUESTION,
                stored.id(),
                stored.reason().name(),
                stored.profileId(),
                stored.categoryId(),
                stored.categoryName(),
                row.difficulty(),
                DailyChallengeRules.streak(days, today),
                DailyChallengeRules.week(days, today),
                DailyChallengeRules.todayIndex(today),
                view,
                result);
    }

    private DailyChallengeResponse.Result result(Stored stored, QuestionRow row, List<OptionRow> options) {
        Optional<OptionRow> correct = options.stream().filter(OptionRow::correct).findFirst();
        String line = DailyChallengeRules.line(stored.id(), Boolean.TRUE.equals(stored.correct()),
                correct.map(OptionRow::explanation).orElse(null), row.explanation());
        return new DailyChallengeResponse.Result(stored.selectedOptionId(),
                correct.map(OptionRow::id).orElse(null), Boolean.TRUE.equals(stored.correct()), line);
    }

    private DailyChallengeResponse empty(Long userId, Long profileId, LocalDate today) {
        List<LocalDate> days = store.answeredDays(userId, today.minusDays(STREAK_LOOKBACK_DAYS));
        return new DailyChallengeResponse(DailyChallengeResponse.EMPTY, null, null, profileId, null, null, null,
                DailyChallengeRules.streak(days, today), DailyChallengeRules.week(days, today),
                DailyChallengeRules.todayIndex(today), null, null);
    }

    private User currentUser() {
        return userResolver.currentAuthenticatedOrNull()
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "Connecte-toi pour relever le défi du jour."));
    }
}
