package com.interview.simulator.assistant.verdict;

import com.interview.simulator.assistant.chat.AssistantChatGateway;
import com.interview.simulator.assistant.chat.ChatResult;
import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.assistant.tools.LaboboToolData;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.user.dto.UserLevelResponse;
import com.interview.simulator.user.dto.UserStatsResponse;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.service.UserLevelService;
import com.interview.simulator.user.service.UserResolver;
import com.interview.simulator.user.service.UserStatsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class LaboboVerdictService {

    static final int MAX_DAILY_GENERATIONS = 3;
    static final int MAX_SENTENCE_LENGTH = 280;

    private static final Logger log = LoggerFactory.getLogger(LaboboVerdictService.class);
    private static final Pattern THINK_BLOCK = Pattern.compile("(?s)<think>.*?</think>");
    private static final Pattern MARKDOWN = Pattern.compile("[*_#`>]+");
    private static final String FALLBACK_PROVIDER = "fallback";

    private static final String FIND = """
            SELECT signature, sentence, generation_day, generation_count
            FROM labobo_verdict WHERE user_id = ?
            """;

    private static final String UPSERT = """
            INSERT INTO labobo_verdict (user_id, signature, stamp, sentence, provider, generation_day, generation_count, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, NOW())
            ON CONFLICT (user_id) DO UPDATE SET
                signature = EXCLUDED.signature,
                stamp = EXCLUDED.stamp,
                sentence = EXCLUDED.sentence,
                provider = EXCLUDED.provider,
                generation_day = EXCLUDED.generation_day,
                generation_count = EXCLUDED.generation_count,
                updated_at = NOW()
            """;

    private final UserResolver userResolver;
    private final UserStatsService userStatsService;
    private final UserLevelService userLevelService;
    private final ProfileService profileService;
    private final LaboboToolData toolData;
    private final AssistantChatGateway gateway;
    private final VerdictFallbackWriter fallbackWriter;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;
    private final String prompt;

    @Autowired
    public LaboboVerdictService(
            UserResolver userResolver,
            UserStatsService userStatsService,
            UserLevelService userLevelService,
            ProfileService profileService,
            LaboboToolData toolData,
            @Qualifier("assistantDebriefChatGateway") AssistantChatGateway gateway,
            VerdictFallbackWriter fallbackWriter,
            JdbcTemplate jdbcTemplate,
            @Value("classpath:prompts/assistant-verdict.st") Resource promptResource) {
        this(userResolver, userStatsService, userLevelService, profileService, toolData, gateway,
                fallbackWriter, jdbcTemplate, Clock.systemDefaultZone(), loadPrompt(promptResource));
    }

    LaboboVerdictService(
            UserResolver userResolver,
            UserStatsService userStatsService,
            UserLevelService userLevelService,
            ProfileService profileService,
            LaboboToolData toolData,
            AssistantChatGateway gateway,
            VerdictFallbackWriter fallbackWriter,
            JdbcTemplate jdbcTemplate,
            Clock clock,
            String prompt) {
        this.userResolver = userResolver;
        this.userStatsService = userStatsService;
        this.userLevelService = userLevelService;
        this.profileService = profileService;
        this.toolData = toolData;
        this.gateway = gateway;
        this.fallbackWriter = fallbackWriter;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
        this.prompt = prompt;
    }

    public LaboboVerdictResponse verdict() {
        User user = userResolver.currentAuthenticatedOrNull()
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "Connecte-toi pour recevoir le verdict de Labobo."));
        Profile profile = profileService.resolveDashboardProfile(null, user);
        UserStatsResponse stats = userStatsService.getStats(0, 1, null);
        UserLevelResponse level = userLevelService.getCurrentProgress(null);
        VerdictFacts facts = VerdictRules.facts(stats, profile.getName(), level.currentLevel());
        VerdictStamp stamp = VerdictRules.stamp(facts);
        DebriefNextStep nextStep = nextStep(user, profile, stamp, facts);

        String sentence = stamp == VerdictStamp.NEW
                ? fallbackWriter.write(stamp, facts)
                : sentence(user.getId(), VerdictRules.signature(profile.getId(), facts), stamp, facts);
        return new LaboboVerdictResponse(stamp.name(), stamp.label(), sentence, facts.strong(), facts.weak(),
                facts.completedSimulations(), nextStep);
    }

    private String sentence(Long userId, String signature, VerdictStamp stamp, VerdictFacts facts) {
        Optional<Stored> stored = find(userId);
        if (stored.isPresent() && stored.get().signature().equals(signature)) {
            return stored.get().sentence();
        }
        LocalDate today = LocalDate.now(clock);
        int usedToday = stored.filter(value -> today.equals(value.day())).map(Stored::count).orElse(0);
        String provider = FALLBACK_PROVIDER;
        String text = null;
        if (usedToday < MAX_DAILY_GENERATIONS) {
            usedToday++;
            try {
                ChatResult result = gateway.chat(prompt, List.of(), dataBlock(stamp, facts));
                text = clean(result.reply());
                provider = result.step();
            } catch (RuntimeException exception) {
                log.warn("Verdict Labobo : génération impossible ({}), phrase de secours", exception.getMessage());
            }
        }
        if (text == null) {
            text = fallbackWriter.write(stamp, facts);
            provider = FALLBACK_PROVIDER;
        }
        jdbcTemplate.update(UPSERT, userId, signature, stamp.name(), text, provider,
                Date.valueOf(today), usedToday);
        return text;
    }

    private Optional<Stored> find(Long userId) {
        return jdbcTemplate.query(FIND, (row, index) -> {
            Date day = row.getDate(3);
            return new Stored(row.getString(1), row.getString(2),
                    day == null ? null : day.toLocalDate(), row.getInt(4));
        }, userId).stream().findFirst();
    }

    private DebriefNextStep nextStep(User user, Profile profile, VerdictStamp stamp, VerdictFacts facts) {
        if (stamp == VerdictStamp.NEW) {
            return toolData.placement(profile);
        }
        try {
            return toolData.suggestion(user.getId(), profile.getCode(), facts.weak(), null)
                    .or(() -> toolData.suggestion(user.getId(), profile.getCode(), null, null))
                    .orElse(null);
        } catch (RuntimeException exception) {
            log.warn("Verdict Labobo : suggestion impossible ({})", exception.getMessage());
            return null;
        }
    }

    static String dataBlock(VerdictStamp stamp, VerdictFacts facts) {
        StringBuilder block = new StringBuilder()
                .append("Tampon : ").append(stamp.label()).append('\n')
                .append("Profil visé : ").append(facts.profileName()).append('\n')
                .append("Niveau actuel : ").append(levelLabel(facts.currentLevel())).append('\n')
                .append("Simulations terminées : ").append(facts.completedSimulations()).append('\n')
                .append("Questions répondues : ").append(facts.totalAnswers()).append('\n')
                .append("Réussite récente : ").append(facts.successRate()).append(" %\n")
                .append("Tendance : ").append(trendLabel(facts.trend())).append('\n');
        block.append("Point fort : ").append(facts.strong() == null ? "aucun net"
                : facts.strong() + " (" + facts.strongRate() + " %)").append('\n');
        block.append("Point faible : ").append(facts.weak() == null ? "aucun net"
                : facts.weak() + " (" + facts.weakRate() + " %)").append('\n');
        return block.toString();
    }

    static String clean(String reply) {
        if (reply == null) {
            return null;
        }
        String text = THINK_BLOCK.matcher(reply).replaceAll("");
        text = MARKDOWN.matcher(text).replaceAll("").replace('"', ' ').replace('«', ' ').replace('»', ' ');
        text = text.replaceAll("\\s+", " ").strip();
        if (text.isEmpty() || text.length() > MAX_SENTENCE_LENGTH) {
            return null;
        }
        return text;
    }

    private static String levelLabel(String level) {
        if (level == null) {
            return "non défini";
        }
        return switch (level) {
            case "JUNIOR" -> "Junior";
            case "INTERMEDIATE" -> "Intermédiaire";
            case "ADVANCED" -> "Senior";
            default -> level;
        };
    }

    private static String trendLabel(String trend) {
        if (trend == null) {
            return "pas encore de tendance";
        }
        return switch (trend) {
            case "UP" -> "en progrès";
            case "DOWN" -> "en baisse";
            default -> "stable";
        };
    }

    private static String loadPrompt(Resource resource) {
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Impossible de charger le prompt du verdict de Labobo.", exception);
        }
    }

    private record Stored(String signature, String sentence, LocalDate day, int count) {
    }
}
