package com.interview.simulator.assistant.daily;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public class DailyChallengeStore {

    public record Stored(
            Long id,
            Long profileId,
            Long challengeId,
            LocalDate day,
            DailyChallengeReason reason,
            Long categoryId,
            String categoryName,
            Long selectedOptionId,
            Boolean correct
    ) {
        public boolean answered() {
            return correct != null;
        }
    }

    public record CategoryStat(Long id, String name, int answered, int correct) {}

    public record QuestionRow(
            Long id,
            String context,
            String question,
            String codeSnippet,
            String codeLanguage,
            String difficulty,
            String explanation,
            boolean servable
    ) {}

    public record OptionRow(Long id, String content, boolean correct, String explanation) {}

    private static final String STORED_COLUMNS = """
            SELECT d.id, d.profile_id, d.challenge_id, d.challenge_day, d.reason, d.category_id, cat.name,
                   d.selected_option_id, d.correct
            FROM labobo_daily_challenge d
            LEFT JOIN categories cat ON cat.id = d.category_id
            """;

    private static final String CATEGORY_STATS = """
            SELECT cat.id, cat.name, COUNT(a.id), COUNT(CASE WHEN a.is_correct THEN 1 END)
            FROM simulations s
            JOIN simulation_challenges sc ON sc.simulation_id = s.id
            JOIN simulation_answers a ON a.simulation_challenge_id = sc.id
            JOIN challenge_categories cc ON cc.challenge_id = sc.challenge_id
            JOIN categories cat ON cat.id = cc.category_id
            WHERE s.user_id = ? AND s.profile_id = ? AND s.status = 'COMPLETED'
            GROUP BY cat.id, cat.name
            """;

    private static final String PICK = """
            SELECT c.id FROM challenges c
            JOIN challenge_profiles cp ON cp.challenge_id = c.id AND cp.profile_id = ?
            WHERE c.active = true
              AND c.status = 'VALIDATED'
              AND c.type = 'SITUATIONAL_QCM'
              AND c.selection_type = 'SINGLE_CHOICE'
              AND (CAST(? AS BIGINT) IS NULL OR EXISTS (
                    SELECT 1 FROM challenge_categories cc WHERE cc.challenge_id = c.id AND cc.category_id = ?))
              AND (CAST(? AS VARCHAR) IS NULL OR c.difficulty = ?)
              AND NOT EXISTS (
                    SELECT 1 FROM simulation_challenges sc JOIN simulations s ON s.id = sc.simulation_id
                    WHERE sc.challenge_id = c.id AND s.user_id = ?)
              AND NOT EXISTS (
                    SELECT 1 FROM labobo_daily_challenge d WHERE d.challenge_id = c.id AND d.user_id = ?)
              AND (? = false OR (
                    c.code_snippet IS NULL
                    AND LENGTH(COALESCE(c.context, '')) <= 260
                    AND LENGTH(c.question) <= 160
                    AND NOT EXISTS (
                        SELECT 1 FROM challenge_options o WHERE o.challenge_id = c.id AND LENGTH(o.content) > 110)))
            ORDER BY RANDOM()
            LIMIT 1
            """;

    private final JdbcTemplate jdbcTemplate;

    public DailyChallengeStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<Stored> findForDay(Long userId, Long profileId, LocalDate day) {
        return jdbcTemplate.query(STORED_COLUMNS + " WHERE d.user_id = ? AND d.profile_id = ? AND d.challenge_day = ?",
                STORED, userId, profileId, Date.valueOf(day)).stream().findFirst();
    }

    public Optional<Stored> findById(Long id, Long userId) {
        return jdbcTemplate.query(STORED_COLUMNS + " WHERE d.id = ? AND d.user_id = ?", STORED, id, userId)
                .stream().findFirst();
    }

    public void insert(Long userId, Long profileId, Long challengeId, LocalDate day,
                       DailyChallengeReason reason, Long categoryId) {
        jdbcTemplate.update("""
                INSERT INTO labobo_daily_challenge (user_id, profile_id, challenge_id, challenge_day, reason, category_id)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, profile_id, challenge_day) DO NOTHING
                """, userId, profileId, challengeId, Date.valueOf(day), reason.name(), categoryId);
    }

    public void delete(Long id) {
        jdbcTemplate.update("DELETE FROM labobo_daily_challenge WHERE id = ? AND answered_at IS NULL", id);
    }

    public boolean saveAnswer(Long id, Long optionId, boolean correct) {
        return jdbcTemplate.update("""
                UPDATE labobo_daily_challenge SET selected_option_id = ?, correct = ?, answered_at = NOW()
                WHERE id = ? AND answered_at IS NULL
                """, optionId, correct, id) == 1;
    }

    public List<CategoryStat> categoryStats(Long userId, Long profileId) {
        return jdbcTemplate.query(CATEGORY_STATS, (rs, row) -> new CategoryStat(
                rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getInt(4)), userId, profileId);
    }

    public Optional<String> level(Long userId, Long profileId) {
        return jdbcTemplate.query("SELECT level FROM user_levels WHERE user_id = ? AND profile_id = ?",
                (rs, row) -> rs.getString(1), userId, profileId).stream().findFirst();
    }

    public Optional<Long> pick(Long userId, Long profileId, Long categoryId, String difficulty, boolean compactOnly) {
        return jdbcTemplate.query(PICK, (rs, row) -> rs.getLong(1),
                profileId, categoryId, categoryId, difficulty, difficulty, userId, userId, compactOnly)
                .stream().findFirst();
    }

    public Optional<Long> firstCategory(Long challengeId) {
        return jdbcTemplate.query("""
                SELECT cc.category_id FROM challenge_categories cc JOIN categories cat ON cat.id = cc.category_id
                WHERE cc.challenge_id = ? ORDER BY cat.name LIMIT 1
                """, (rs, row) -> rs.getLong(1), challengeId).stream().findFirst();
    }

    public Optional<QuestionRow> question(Long challengeId) {
        return jdbcTemplate.query("""
                SELECT id, context, question, code_snippet, code_language, difficulty, explanation,
                       (active = true AND status = 'VALIDATED')
                FROM challenges WHERE id = ?
                """, (rs, row) -> new QuestionRow(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getBoolean(8)),
                challengeId).stream().findFirst();
    }

    public List<OptionRow> options(Long challengeId) {
        return jdbcTemplate.query("""
                SELECT id, content, is_correct, explanation FROM challenge_options
                WHERE challenge_id = ? ORDER BY display_order, id
                """, (rs, row) -> new OptionRow(rs.getLong(1), rs.getString(2), rs.getBoolean(3),
                rs.getString(4)), challengeId);
    }

    public List<LocalDate> answeredDays(Long userId, LocalDate since) {
        return jdbcTemplate.query("""
                SELECT DISTINCT challenge_day FROM labobo_daily_challenge
                WHERE user_id = ? AND answered_at IS NOT NULL AND challenge_day >= ?
                """, (rs, row) -> rs.getDate(1).toLocalDate(), userId, Date.valueOf(since));
    }

    private static final RowMapper<Stored> STORED = (rs, row) -> new Stored(
            rs.getLong(1),
            rs.getLong(2),
            rs.getLong(3),
            rs.getDate(4).toLocalDate(),
            DailyChallengeReason.valueOf(rs.getString(5)),
            (Long) rs.getObject(6, Long.class),
            rs.getString(7),
            (Long) rs.getObject(8, Long.class),
            (Boolean) rs.getObject(9, Boolean.class));
}
