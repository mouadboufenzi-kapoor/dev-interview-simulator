package com.interview.simulator.user.account;

import com.interview.simulator.user.account.AccountResponse.AccountProfile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class AccountStore {

    private static final String USER_SIMULATIONS = "SELECT id FROM simulations WHERE user_id = ?";
    private static final String USER_SIMULATION_CHALLENGES =
            "SELECT id FROM simulation_challenges WHERE simulation_id IN (" + USER_SIMULATIONS + ")";
    private static final String USER_ANSWERS =
            "SELECT id FROM simulation_answers WHERE simulation_challenge_id IN (" + USER_SIMULATION_CHALLENGES + ")";

    private static final List<String> DELETIONS = List.of(
            "DELETE FROM simulation_answer_options WHERE simulation_answer_id IN (" + USER_ANSWERS + ")",
            "DELETE FROM simulation_answers WHERE simulation_challenge_id IN (" + USER_SIMULATION_CHALLENGES + ")",
            "DELETE FROM simulation_debrief WHERE simulation_id IN (" + USER_SIMULATIONS + ")",
            "DELETE FROM simulation_challenges WHERE simulation_id IN (" + USER_SIMULATIONS + ")",
            "DELETE FROM guest_assistant_usage WHERE simulation_id IN (" + USER_SIMULATIONS + ")",
            "DELETE FROM guest_assistant_usage WHERE user_id = ?",
            "DELETE FROM analytics_events WHERE user_id = ?",
            "DELETE FROM simulations WHERE user_id = ?",
            "DELETE FROM labobo_daily_challenge WHERE user_id = ?",
            "DELETE FROM labobo_verdict WHERE user_id = ?",
            "DELETE FROM user_levels WHERE user_id = ?",
            "DELETE FROM user_profiles WHERE user_id = ?",
            "DELETE FROM users WHERE id = ?");

    private final JdbcTemplate jdbcTemplate;

    public AccountStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long completedSimulations(long userId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM simulations WHERE user_id = ? AND status = 'COMPLETED'", Long.class, userId);
        return count == null ? 0 : count;
    }

    public List<AccountProfile> profiles(long userId) {
        return jdbcTemplate.query("""
                SELECT p.code, p.name, (u.active_profile_id = p.id) AS active
                FROM user_profiles up
                JOIN profiles p ON p.id = up.profile_id
                JOIN users u ON u.id = up.user_id
                WHERE up.user_id = ?
                ORDER BY p.display_order, p.id
                """,
                (rs, row) -> new AccountProfile(rs.getString("code"), rs.getString("name"), rs.getBoolean("active")),
                userId);
    }

    public void deleteEverything(long userId) {
        for (String sql : DELETIONS) {
            jdbcTemplate.update(sql, userId);
        }
    }
}
