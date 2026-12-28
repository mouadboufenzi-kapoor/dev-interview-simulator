package com.interview.simulator.admin.quality.service;

import com.interview.simulator.admin.quality.dto.QualityQuestion;
import com.interview.simulator.admin.quality.dto.QualityScanResult;
import com.interview.simulator.admin.quality.dto.QualitySummary;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class QuestionQualityService {

    public static final int EASY_SCORE = 60;
    public static final int MEDIUM_SCORE = 30;
    public static final int MAX_LIMIT = 100;

    private static final Logger log = LoggerFactory.getLogger(QuestionQualityService.class);

    private static final String SCANNED_FILTER = """
            c.active = TRUE AND c.status = 'VALIDATED' AND c.selection_type = 'SINGLE_CHOICE'
            """;

    private static final String QUESTIONS = """
            SELECT c.id, c.type, c.difficulty, c.context, c.question, c.explanation
            FROM challenges c
            WHERE %s
            """.formatted(SCANNED_FILTER);

    private static final String OPTIONS = """
            SELECT o.challenge_id, o.content, o.is_correct
            FROM challenge_options o
            JOIN challenges c ON c.id = o.challenge_id
            WHERE %s
            """.formatted(SCANNED_FILTER);

    private static final String ANSWERS = """
            SELECT sc.challenge_id, COUNT(*), COALESCE(SUM(CASE WHEN sa.is_correct THEN 1 ELSE 0 END), 0)
            FROM simulation_answers sa
            JOIN simulation_challenges sc ON sc.id = sa.simulation_challenge_id
            GROUP BY sc.challenge_id
            """;

    private static final String INSERT = """
            INSERT INTO challenge_quality
                (challenge_id, ease_score, reasons, answers_count, success_rate, suspicious, scanned_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String TOTALS = """
            SELECT COUNT(*),
                   COALESCE(SUM(CASE WHEN ease_score >= %d THEN 1 ELSE 0 END), 0),
                   COALESCE(SUM(CASE WHEN ease_score >= %d AND ease_score < %d THEN 1 ELSE 0 END), 0),
                   COALESCE(SUM(CASE WHEN suspicious THEN 1 ELSE 0 END), 0),
                   COALESCE(AVG(ease_score), 0),
                   MAX(scanned_at)
            FROM challenge_quality
            """.formatted(EASY_SCORE, MEDIUM_SCORE, EASY_SCORE);

    private static final String REASON_COUNT = """
            SELECT COUNT(*) FROM challenge_quality WHERE (',' || reasons || ',') LIKE ?
            """;

    private static final String PROFILES = """
            SELECT p.code, p.name, COUNT(*),
                   COALESCE(SUM(CASE WHEN q.ease_score >= %d THEN 1 ELSE 0 END), 0),
                   COALESCE(AVG(q.ease_score), 0)
            FROM challenge_quality q
            JOIN challenge_profiles cp ON cp.challenge_id = q.challenge_id
            JOIN profiles p ON p.id = cp.profile_id
            GROUP BY p.code, p.name, p.display_order
            ORDER BY p.display_order
            """.formatted(EASY_SCORE);

    private static final String WORST = """
            SELECT q.challenge_id, c.title, c.type, c.difficulty, q.ease_score, q.reasons,
                   q.answers_count, q.success_rate,
                   COALESCE((SELECT STRING_AGG(p.code, ',' ORDER BY p.display_order)
                             FROM challenge_profiles cp JOIN profiles p ON p.id = cp.profile_id
                             WHERE cp.challenge_id = q.challenge_id), '')
            FROM challenge_quality q
            JOIN challenges c ON c.id = q.challenge_id
            WHERE (CAST(? AS VARCHAR) IS NULL OR EXISTS (
                      SELECT 1 FROM challenge_profiles cp JOIN profiles p ON p.id = cp.profile_id
                      WHERE cp.challenge_id = q.challenge_id AND p.code = CAST(? AS VARCHAR)))
              AND (CAST(? AS VARCHAR) IS NULL OR (',' || q.reasons || ',') LIKE CAST(? AS VARCHAR))
            ORDER BY q.ease_score DESC, q.answers_count DESC, q.challenge_id
            LIMIT ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public QuestionQualityService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public QualityScanResult scan() {
        long start = System.nanoTime();
        Map<Long, List<QualityRules.Option>> options = new HashMap<>();
        jdbcTemplate.query(OPTIONS, row -> {
            options.computeIfAbsent(row.getLong(1), id -> new ArrayList<>())
                    .add(new QualityRules.Option(row.getString(2), row.getBoolean(3)));
        });
        Map<Long, int[]> answers = new HashMap<>();
        jdbcTemplate.query(ANSWERS, row -> {
            answers.put(row.getLong(1), new int[] {row.getInt(2), row.getInt(3)});
        });
        Timestamp now = new Timestamp(System.currentTimeMillis());
        List<Object[]> rows = new ArrayList<>();
        int[] counters = new int[2];
        jdbcTemplate.query(QUESTIONS, row -> {
            long id = row.getLong(1);
            int[] stats = answers.getOrDefault(id, new int[] {0, 0});
            QualityRules.Result result = QualityRules.evaluate(new QualityRules.Question(
                    ChallengeType.valueOf(row.getString(2)),
                    DifficultyLevel.valueOf(row.getString(3)),
                    row.getString(4),
                    row.getString(5),
                    row.getString(6),
                    options.getOrDefault(id, List.of()),
                    stats[0],
                    stats[1]));
            if (result.score() >= EASY_SCORE) {
                counters[0]++;
            }
            if (result.suspicious()) {
                counters[1]++;
            }
            rows.add(new Object[] {id, result.score(), String.join(",", result.reasons()), stats[0],
                    result.successRate(), result.suspicious(), now});
        });
        jdbcTemplate.update("DELETE FROM challenge_quality");
        jdbcTemplate.batchUpdate(INSERT, rows);
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        log.info("Scan qualité : {} questions notées, {} faciles, {} suspectes en {} ms",
                rows.size(), counters[0], counters[1], durationMs);
        return new QualityScanResult(rows.size(), counters[0], counters[1], durationMs);
    }

    @Transactional(readOnly = true)
    public QualitySummary summary() {
        QualitySummary base = jdbcTemplate.query(TOTALS, row -> {
            row.next();
            long scanned = row.getLong(1);
            long easy = row.getLong(2);
            long medium = row.getLong(3);
            Timestamp scannedAt = row.getTimestamp(6);
            return new QualitySummary(scanned, easy, medium, scanned - easy - medium, row.getLong(4),
                    round(row.getDouble(5)), Map.of(), List.of(),
                    scannedAt == null ? null : scannedAt.toLocalDateTime());
        });
        Map<String, Long> reasons = new LinkedHashMap<>();
        for (String reason : QualityRules.ALL_REASONS) {
            Long count = jdbcTemplate.queryForObject(REASON_COUNT, Long.class, "%," + reason + ",%");
            reasons.put(reason, count == null ? 0L : count);
        }
        List<QualitySummary.ProfileQuality> profiles = jdbcTemplate.query(PROFILES, (row, index) ->
                new QualitySummary.ProfileQuality(row.getString(1), row.getString(2), row.getLong(3),
                        row.getLong(4), round(row.getDouble(5))));
        return new QualitySummary(base.scanned(), base.easy(), base.medium(), base.fine(), base.suspicious(),
                base.averageScore(), reasons, profiles, base.scannedAt());
    }

    @Transactional(readOnly = true)
    public List<QualityQuestion> worst(String profileCode, String reason, int limit) {
        String pattern = reason == null ? null : "%," + reason + ",%";
        return jdbcTemplate.query(WORST, (row, index) -> {
            Object rate = row.getObject(8);
            return new QualityQuestion(
                    row.getLong(1),
                    row.getString(2),
                    row.getString(3),
                    row.getString(4),
                    split(row.getString(9)),
                    row.getInt(5),
                    split(row.getString(6)),
                    row.getInt(7),
                    rate == null ? null : ((Number) rate).doubleValue());
        }, profileCode, profileCode, pattern, pattern, Math.max(1, Math.min(limit, MAX_LIMIT)));
    }

    private static List<String> split(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.asList(value.split(","));
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
