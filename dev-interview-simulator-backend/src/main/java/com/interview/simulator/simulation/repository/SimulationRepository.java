package com.interview.simulator.simulation.repository;

import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.simulation.entity.Simulation;
import com.interview.simulator.simulation.entity.SimulationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface SimulationRepository extends JpaRepository<Simulation, Long> {

    long countByStatus(SimulationStatus status);

    long countByUserUsernameNot(String username);

    long countByPlacementTrue();

    long countByPlacementTrueAndStatus(SimulationStatus status);

    long countByPlacementTrueAndUserUsername(String username);

    Optional<Simulation> findByGuestAccessTokenHash(String guestAccessTokenHash);

    @Query("SELECT DISTINCT s.profile.id FROM Simulation s WHERE s.user.id = :userId AND s.profile IS NOT NULL")
    List<Long> findDistinctProfileIdsByUserId(@Param("userId") Long userId);

    @Query("""
        SELECT s FROM Simulation s
        WHERE s.user.username = :username
          AND s.profile.id = :profileId
          AND s.difficulty = :difficulty
          AND s.placement = :placement
          AND s.status = :status
          AND s.id <> :simulationId
          AND (s.completedAt < :completedAt
               OR (s.completedAt = :completedAt AND s.id < :simulationId))
        ORDER BY s.completedAt DESC, s.id DESC
        """)
    List<Simulation> findPreviousCompletedSimulation(
            @Param("username") String username,
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("placement") boolean placement,
            @Param("status") SimulationStatus status,
            @Param("simulationId") Long simulationId,
            @Param("completedAt") LocalDateTime completedAt,
            Pageable pageable);

    @Query("""
        SELECT COUNT(s) FROM Simulation s
        WHERE s.user.username = :username
          AND s.profile.id = :profileId
          AND s.status = :status
          AND s.id <> :simulationId
          AND (s.completedAt < :completedAt
               OR (s.completedAt = :completedAt AND s.id < :simulationId))
        """)
    long countPreviousCompletedSimulations(
            @Param("username") String username,
            @Param("profileId") Long profileId,
            @Param("status") SimulationStatus status,
            @Param("simulationId") Long simulationId,
            @Param("completedAt") LocalDateTime completedAt);

    @Query("""
        SELECT s FROM Simulation s
        WHERE s.user.username = :username
          AND s.profile.id = :profileId
          AND s.status = :status
          AND s.id <> :simulationId
          AND (s.completedAt < :completedAt
               OR (s.completedAt = :completedAt AND s.id < :simulationId))
        ORDER BY s.completedAt DESC, s.id DESC
        """)
    List<Simulation> findPreviousCompletedSimulations(
            @Param("username") String username,
            @Param("profileId") Long profileId,
            @Param("status") SimulationStatus status,
            @Param("simulationId") Long simulationId,
            @Param("completedAt") LocalDateTime completedAt,
            Pageable pageable);

    @Query("SELECT COUNT(DISTINCT s.user.id) FROM Simulation s WHERE s.user.username <> :guestUsername")
    long countDistinctRegisteredUsersWithSimulations(@Param("guestUsername") String guestUsername);

    @Query("""
        SELECT s.profile.id, s.status, COUNT(s.id),
               SUM(CASE WHEN s.placement = true THEN 1 ELSE 0 END)
        FROM Simulation s
        WHERE s.profile IS NOT NULL
        GROUP BY s.profile.id, s.status
    """)
    List<Object[]> countByProfileAndStatus();

    @Query(value = """
        SELECT COUNT(s.id), COUNT(CASE WHEN s.status = 'COMPLETED' THEN 1 END)
        FROM simulations s
        WHERE s.user_id = :userId AND s.profile_id = :profileId
        """, nativeQuery = true)
    Object[] findUserSimulationCounts(@Param("userId") Long userId,
                                      @Param("profileId") Long profileId);

    @Query(value = """
        SELECT COUNT(a.id), COUNT(CASE WHEN a.is_correct THEN 1 END)
        FROM simulations s
        JOIN simulation_challenges sc ON sc.simulation_id = s.id
        JOIN simulation_answers a ON a.simulation_challenge_id = sc.id
        WHERE s.user_id = :userId AND s.profile_id = :profileId
        """, nativeQuery = true)
    Object[] findUserAnswerCounts(@Param("userId") Long userId,
                                  @Param("profileId") Long profileId);

    @Query(value = """
        SELECT c.type, COUNT(a.id), COUNT(CASE WHEN a.is_correct THEN 1 END)
        FROM simulations s
        JOIN simulation_challenges sc ON sc.simulation_id = s.id
        JOIN challenges c ON c.id = sc.challenge_id
        JOIN simulation_answers a ON a.simulation_challenge_id = sc.id
        WHERE s.user_id = :userId AND s.profile_id = :profileId
        GROUP BY c.type
        """, nativeQuery = true)
    List<Object[]> findUserTypeStats(@Param("userId") Long userId,
                                     @Param("profileId") Long profileId);

    /**
     * Statut correct/incorrect des N dernières réponses d'un utilisateur à des
     * questions d'un niveau donné (challenges.difficulty, pas simulations.difficulty),
     * simulations terminées uniquement, de la plus récente à la plus ancienne.
     * Les questions sans ligne de réponse sont absentes ; les expirées
     * (is_correct = false) sont incluses.
     */
    @Query(value = """
        SELECT a.is_correct
        FROM simulation_answers a
        JOIN simulation_challenges sc ON sc.id = a.simulation_challenge_id
        JOIN challenges c ON c.id = sc.challenge_id
        JOIN simulations s ON s.id = sc.simulation_id
        WHERE s.user_id = :userId AND s.status = 'COMPLETED' AND c.difficulty = :difficulty
          AND s.profile_id = :profileId
        ORDER BY a.answered_at DESC
        LIMIT :limit
        """, nativeQuery = true)
    List<Boolean> findRecentAnswerCorrectness(@Param("userId") Long userId,
                                              @Param("difficulty") String difficulty,
                                              @Param("limit") int limit,
                                              @Param("profileId") Long profileId);

    @Query(value = """
        SELECT COUNT(DISTINCT recent.category_id)
        FROM (
            SELECT (SELECT MIN(cc.category_id) FROM challenge_categories cc WHERE cc.challenge_id = c.id) AS category_id
            FROM simulation_answers a
            JOIN simulation_challenges sc ON sc.id = a.simulation_challenge_id
            JOIN challenges c ON c.id = sc.challenge_id
            JOIN simulations s ON s.id = sc.simulation_id
            WHERE s.user_id = :userId AND s.status = 'COMPLETED' AND c.difficulty = :difficulty
              AND s.profile_id = :profileId
            ORDER BY a.answered_at DESC
            LIMIT :limit
        ) recent
        """, nativeQuery = true)
    int countRecentAnswerCategories(@Param("userId") Long userId,
                                    @Param("difficulty") String difficulty,
                                    @Param("limit") int limit,
                                    @Param("profileId") Long profileId);

    @Query(value = """
        SELECT COUNT(DISTINCT recent.simulation_id)
        FROM (
            SELECT s.id AS simulation_id
            FROM simulation_answers a
            JOIN simulation_challenges sc ON sc.id = a.simulation_challenge_id
            JOIN challenges c ON c.id = sc.challenge_id
            JOIN simulations s ON s.id = sc.simulation_id
            WHERE s.user_id = :userId AND s.status = 'COMPLETED' AND c.difficulty = :difficulty
              AND s.profile_id = :profileId
            ORDER BY a.answered_at DESC
            LIMIT :limit
        ) recent
        """, nativeQuery = true)
    int countRecentAnswerSimulations(@Param("userId") Long userId,
                                     @Param("difficulty") String difficulty,
                                     @Param("limit") int limit,
                                     @Param("profileId") Long profileId);

    @Query(value = """
        SELECT s.difficulty, COUNT(a.id), COUNT(CASE WHEN a.is_correct THEN 1 END)
        FROM simulations s
        JOIN simulation_challenges sc ON sc.simulation_id = s.id
        JOIN simulation_answers a ON a.simulation_challenge_id = sc.id
        WHERE s.user_id = :userId AND s.profile_id = :profileId
          AND s.status = 'COMPLETED' AND s.difficulty IS NOT NULL
        GROUP BY s.difficulty
        """, nativeQuery = true)
    List<Object[]> findUserDifficultyStats(@Param("userId") Long userId,
                                           @Param("profileId") Long profileId);

    @Query(value = """
        SELECT cat.id, cat.name, COUNT(a.id), COUNT(CASE WHEN a.is_correct THEN 1 END)
        FROM simulations s
        JOIN simulation_challenges sc ON sc.simulation_id = s.id
        JOIN challenges c ON c.id = sc.challenge_id
        JOIN simulation_answers a ON a.simulation_challenge_id = sc.id
        JOIN challenge_categories cc ON cc.challenge_id = c.id
        JOIN categories cat ON cat.id = cc.category_id
        WHERE s.user_id = :userId AND s.profile_id = :profileId
          AND s.status = 'COMPLETED'
        GROUP BY cat.id, cat.name
        """, nativeQuery = true)
    List<Object[]> findUserCategoryStats(@Param("userId") Long userId,
                                        @Param("profileId") Long profileId);

    @Query(value = """
        SELECT skill.id, skill.name, COUNT(a.id), COUNT(CASE WHEN a.is_correct THEN 1 END)
        FROM simulations s
        JOIN simulation_challenges sc ON sc.simulation_id = s.id
        JOIN challenges c ON c.id = sc.challenge_id
        JOIN simulation_answers a ON a.simulation_challenge_id = sc.id
        JOIN challenge_skills cs ON cs.challenge_id = c.id
        JOIN skills skill ON skill.id = cs.skill_id
        WHERE s.user_id = :userId AND s.profile_id = :profileId
          AND s.status = 'COMPLETED'
        GROUP BY skill.id, skill.name
        """, nativeQuery = true)
    List<Object[]> findUserSkillStats(@Param("userId") Long userId,
                                     @Param("profileId") Long profileId);

    @Query(value = """
        SELECT AVG(CASE WHEN session.total_questions = 0 THEN 0.0
                        ELSE session.correct_answers * 100.0 / session.total_questions END),
               MAX(CASE WHEN session.total_questions = 0 THEN 0.0
                        ELSE session.correct_answers * 100.0 / session.total_questions END)
        FROM (
            SELECT s.id, COUNT(sc.id) AS total_questions,
                   COUNT(CASE WHEN a.is_correct THEN 1 END) AS correct_answers
            FROM simulations s
            LEFT JOIN simulation_challenges sc ON sc.simulation_id = s.id
            LEFT JOIN simulation_answers a ON a.simulation_challenge_id = sc.id
            WHERE s.user_id = :userId AND s.profile_id = :profileId
              AND s.status = 'COMPLETED'
            GROUP BY s.id
        ) session
        """, nativeQuery = true)
    Object[] findCompletedSimulationRateSummary(@Param("userId") Long userId,
                                                @Param("profileId") Long profileId);

    @Query(value = """
        SELECT COUNT(a.id), COUNT(CASE WHEN a.is_correct THEN 1 END)
        FROM simulations s
        LEFT JOIN simulation_challenges sc ON sc.simulation_id = s.id
        LEFT JOIN simulation_answers a ON a.simulation_challenge_id = sc.id
        WHERE s.user_id = :userId AND s.profile_id = :profileId
          AND s.status = 'COMPLETED'
        GROUP BY s.id, s.started_at
        ORDER BY s.started_at DESC, s.id DESC
        LIMIT 6
        """, nativeQuery = true)
    List<Object[]> findRecentCompletedSimulationRates(@Param("userId") Long userId,
                                                      @Param("profileId") Long profileId);

    @Query(value = """
        SELECT s.id, s.mode, s.difficulty, COUNT(sc.id),
               COUNT(CASE WHEN a.is_correct THEN 1 END), COALESCE(s.total_score, 0),
               s.status, s.started_at
        FROM simulations s
        LEFT JOIN simulation_challenges sc ON sc.simulation_id = s.id
        LEFT JOIN simulation_answers a ON a.simulation_challenge_id = sc.id
        WHERE s.user_id = :userId AND s.profile_id = :profileId
        GROUP BY s.id, s.mode, s.difficulty, s.total_score, s.status, s.started_at
        ORDER BY s.started_at DESC, s.id DESC
        """, countQuery = "SELECT COUNT(*) FROM simulations WHERE user_id = :userId AND profile_id = :profileId",
        nativeQuery = true)
    Page<Object[]> findRecentSimulationsByUserId(@Param("userId") Long userId,
                                                 @Param("profileId") Long profileId,
                                                 Pageable pageable);

    @Query(value = """
        SELECT p.code, cat.name, COUNT(a.id), COUNT(CASE WHEN a.is_correct THEN 1 END)
        FROM simulation_answers a
        JOIN simulation_challenges sc ON sc.id = a.simulation_challenge_id
        JOIN simulations s ON s.id = sc.simulation_id
        JOIN profiles p ON p.id = s.profile_id
        JOIN challenge_categories cc ON cc.challenge_id = sc.challenge_id
        JOIN categories cat ON cat.id = cc.category_id
        WHERE s.user_id = :userId AND s.status = 'COMPLETED'
        GROUP BY p.code, cat.name
        HAVING COUNT(a.id) >= :minAnswers
        """, nativeQuery = true)
    List<Object[]> findUserCategoryStats(@Param("userId") Long userId,
                                         @Param("minAnswers") int minAnswers);

    @Query(value = """
        SELECT s.profile_id, COUNT(a.id), COUNT(CASE WHEN a.is_correct THEN 1 END), COUNT(DISTINCT s.id)
        FROM simulation_answers a
        JOIN simulation_challenges sc ON sc.id = a.simulation_challenge_id
        JOIN simulations s ON s.id = sc.simulation_id
        WHERE s.user_id = :userId AND s.status = 'COMPLETED' AND s.profile_id IS NOT NULL
        GROUP BY s.profile_id
        """, nativeQuery = true)
    List<Object[]> findUserProfileStats(@Param("userId") Long userId);

    @Query(value = """
        SELECT a.id
        FROM simulation_answers a
        JOIN simulation_challenges sc ON sc.id = a.simulation_challenge_id
        JOIN simulations s ON s.id = sc.simulation_id
        JOIN challenges c ON c.id = sc.challenge_id
        WHERE s.user_id = :userId AND a.is_correct = false
          AND c.type IN ('SITUATIONAL_QCM', 'PROBLEM_SOLVING')
          AND (c.title ILIKE :pattern OR EXISTS (
              SELECT 1 FROM challenge_categories cc
              JOIN categories cat ON cat.id = cc.category_id
              WHERE cc.challenge_id = c.id AND cat.name ILIKE :pattern))
        ORDER BY a.answered_at DESC NULLS LAST
        LIMIT :limit
        """, nativeQuery = true)
    List<Long> findRecentWrongAnswerIds(@Param("userId") Long userId,
                                        @Param("pattern") String pattern,
                                        @Param("limit") int limit);

    @Query(value = """
        SELECT s.completed_at, p.name, s.mode, s.difficulty, s.placement,
               COUNT(sc.id), COUNT(CASE WHEN a.is_correct THEN 1 END)
        FROM simulations s
        JOIN profiles p ON p.id = s.profile_id
        JOIN simulation_challenges sc ON sc.simulation_id = s.id
        LEFT JOIN simulation_answers a ON a.simulation_challenge_id = sc.id
        WHERE s.user_id = :userId AND s.status = 'COMPLETED'
        GROUP BY s.id, s.completed_at, p.name, s.mode, s.difficulty, s.placement
        ORDER BY s.completed_at DESC NULLS LAST
        LIMIT :limit
        """, nativeQuery = true)
    List<Object[]> findRecentCompletedSimulations(@Param("userId") Long userId,
                                                  @Param("limit") int limit);
}
