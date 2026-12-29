package com.interview.simulator.challenge.repository;

import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.InterviewScenario;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.skill.entity.Skill;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface ChallengeRepository extends JpaRepository<Challenge, Long> {

    boolean existsByScenarioIdAndStepOrderAndIdNot(Long scenarioId, Integer stepOrder, Long id);

    boolean existsByScenarioIdAndStepOrder(Long scenarioId, Integer stepOrder);

    Optional<Challenge> findByExternalId(String externalId);

    List<Challenge> findByContentHash(String contentHash);

    Optional<Challenge> findByTitleAndContentHash(String title, String contentHash);

    @Query("""
        SELECT DISTINCT c.id, c.showcase FROM Challenge c
        JOIN c.categories cat
        JOIN c.profiles p
        WHERE c.active = true
          AND c.status = com.interview.simulator.challenge.entity.ContentStatus.VALIDATED
          AND c.type = :type
          AND c.difficulty = :difficulty
          AND p = :profile
          AND cat.name IN :categories
    """)
    List<Object[]> findPlacementCandidateIds(
        @Param("profile") Profile profile,
        @Param("type") ChallengeType type,
        @Param("difficulty") DifficultyLevel difficulty,
        @Param("categories") Collection<String> categories
    );

    @Query("""
        SELECT DISTINCT c FROM Challenge c
        JOIN c.categories cat
        JOIN c.profiles p
        WHERE c.active = true
          AND c.status = com.interview.simulator.challenge.entity.ContentStatus.VALIDATED
          AND c.showcase = false
          AND c.type = :type
          AND c.difficulty = :difficulty
          AND p = :profile
          AND cat.name IN :categories
    """)
    List<Challenge> findShowcaseCandidates(
        @Param("profile") Profile profile,
        @Param("type") ChallengeType type,
        @Param("difficulty") DifficultyLevel difficulty,
        @Param("categories") Collection<String> categories
    );

    @Query("""
        SELECT COUNT(DISTINCT c) FROM Challenge c
        JOIN c.categories cat
        JOIN c.profiles p
        WHERE c.active = true
          AND c.status = com.interview.simulator.challenge.entity.ContentStatus.VALIDATED
          AND c.showcase = true
          AND c.type = :type
          AND c.difficulty = :difficulty
          AND p = :profile
          AND cat.name IN :categories
    """)
    long countShowcaseForPlacement(
        @Param("profile") Profile profile,
        @Param("type") ChallengeType type,
        @Param("difficulty") DifficultyLevel difficulty,
        @Param("categories") Collection<String> categories
    );

    long countByStatus(ContentStatus status);

    long countByType(ChallengeType type);

    @Query("""
        SELECT p.id, c.status, COUNT(DISTINCT c.id)
        FROM Challenge c JOIN c.profiles p
        GROUP BY p.id, c.status
    """)
    List<Object[]> countByProfileAndStatus();

    @Query("""
        SELECT p.id, c.type, COUNT(DISTINCT c.id)
        FROM Challenge c JOIN c.profiles p
        WHERE c.active = true
          AND c.status = com.interview.simulator.challenge.entity.ContentStatus.VALIDATED
        GROUP BY p.id, c.type
    """)
    List<Object[]> countValidatedByProfileAndType();

    @Query("""
        SELECT p.id, p.code, p.name, c.difficulty, COUNT(DISTINCT c.id)
        FROM Challenge c JOIN c.profiles p
        WHERE c.active = true AND c.status = :status AND p.active = true
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
          AND c.type <> com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
        GROUP BY p.id, p.code, p.name, c.difficulty
    """)
    List<Object[]> countAvailableChallengesByProfileAndDifficulty(@Param("status") ContentStatus status);

    @Query("SELECT COUNT(c) FROM Challenge c JOIN c.categories category WHERE category.id = :categoryId")
    long countByCategoryId(@Param("categoryId") Long categoryId);

    @Query("""
        SELECT p.id, p.code, p.name, c.difficulty, COUNT(DISTINCT sc.id)
        FROM InterviewScenario sc JOIN Challenge c ON c.scenario = sc
             JOIN c.profiles p
        WHERE c.active = true AND c.status = :status AND p.active = true
          AND c.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
          AND sc.active = true AND sc.mode = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND EXISTS (SELECT 1 FROM Challenge step JOIN step.profiles stepProfile
              WHERE step.scenario = sc AND step.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
                AND step.active = true AND step.status = :status AND step.difficulty = c.difficulty
                AND stepProfile.id = p.id)
        GROUP BY p.id, p.code, p.name, c.difficulty
    """)
    List<Object[]> countAvailableArchitectureScenariosByProfileAndDifficulty(@Param("status") ContentStatus status);

    @Query("""
        SELECT p.id, p.name, c.difficulty, c.type, cat.id, cat.name, COUNT(DISTINCT c.id)
        FROM Challenge c JOIN c.categories cat JOIN c.profiles p
        WHERE c.active = true AND c.status = :status AND p.active = true
          AND (:profileId IS NULL OR p.id = :profileId)
          AND (:difficulty IS NULL OR c.difficulty = :difficulty)
          AND (:type IS NULL OR c.type = :type)
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
          AND c.type <> com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
        GROUP BY p.id, p.name, c.difficulty, c.type, cat.id, cat.name
    """)
    List<Object[]> countCoverageByCategory(
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("type") ChallengeType type,
            @Param("status") ContentStatus status);

    @Query("""
        SELECT p.id, p.name, c.difficulty, c.type, cat.id, cat.name, COUNT(DISTINCT c.id)
        FROM Challenge c JOIN c.categories cat JOIN c.profiles p
        WHERE c.active = true AND c.status = :status
          AND (:profileId IS NULL OR p.id = :profileId)
          AND (:difficulty IS NULL OR c.difficulty = :difficulty)
          AND (:type IS NULL OR c.type = :type)
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
          AND c.type <> com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
        GROUP BY p.id, p.name, c.difficulty, c.type, cat.id, cat.name
    """)
    List<Object[]> countCoverageByCategoryIncludingInactiveProfiles(
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("type") ChallengeType type,
            @Param("status") ContentStatus status);

    @Query("""
        SELECT p.id, p.name, c.difficulty, c.type, skill.id, skill.name, COUNT(DISTINCT c.id)
        FROM Challenge c JOIN c.skills skill JOIN c.profiles p
        WHERE c.active = true AND c.status = :status AND p.active = true
          AND (:profileId IS NULL OR p.id = :profileId)
          AND (:difficulty IS NULL OR c.difficulty = :difficulty)
          AND (:type IS NULL OR c.type = :type)
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
          AND c.type <> com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
        GROUP BY p.id, p.name, c.difficulty, c.type, skill.id, skill.name
    """)
    List<Object[]> countCoverageBySkill(
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("type") ChallengeType type,
            @Param("status") ContentStatus status);

    @Query("""
        SELECT p.id, p.name, c.difficulty, c.type, cat.id, cat.name, COUNT(DISTINCT sc.id)
        FROM InterviewScenario sc JOIN Challenge c ON c.scenario = sc
             JOIN c.categories cat JOIN c.profiles p
        WHERE c.active = true AND c.status = :status AND p.active = true
          AND c.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
          AND sc.active = true AND sc.mode = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND (:profileId IS NULL OR p.id = :profileId)
          AND (:difficulty IS NULL OR c.difficulty = :difficulty)
          AND EXISTS (SELECT 1 FROM Challenge step JOIN step.profiles stepProfile
              WHERE step.scenario = sc AND step.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
                AND step.active = true AND step.status = :status AND step.difficulty = c.difficulty
                AND stepProfile.id = p.id)
        GROUP BY p.id, p.name, c.difficulty, c.type, cat.id, cat.name
    """)
    List<Object[]> countArchitectureCoverageByCategory(
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("status") ContentStatus status);

    @Query("""
        SELECT p.id, p.name, c.difficulty, c.type, cat.id, cat.name, COUNT(DISTINCT sc.id)
        FROM InterviewScenario sc JOIN Challenge c ON c.scenario = sc
             JOIN c.categories cat JOIN c.profiles p
        WHERE c.active = true AND c.status = :status
          AND c.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
          AND sc.active = true AND sc.mode = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND (:profileId IS NULL OR p.id = :profileId)
          AND (:difficulty IS NULL OR c.difficulty = :difficulty)
          AND EXISTS (SELECT 1 FROM Challenge step JOIN step.profiles stepProfile
              WHERE step.scenario = sc AND step.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
                AND step.active = true AND step.status = :status AND step.difficulty = c.difficulty
                AND stepProfile.id = p.id)
        GROUP BY p.id, p.name, c.difficulty, c.type, cat.id, cat.name
    """)
    List<Object[]> countArchitectureCoverageByCategoryIncludingInactiveProfiles(
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("status") ContentStatus status);

    @Query("""
        SELECT p.id, p.name, c.difficulty, c.type, skill.id, skill.name, COUNT(DISTINCT sc.id)
        FROM InterviewScenario sc JOIN Challenge c ON c.scenario = sc
             JOIN c.skills skill JOIN c.profiles p
        WHERE c.active = true AND c.status = :status AND p.active = true
          AND c.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
          AND sc.active = true AND sc.mode = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND (:profileId IS NULL OR p.id = :profileId)
          AND (:difficulty IS NULL OR c.difficulty = :difficulty)
          AND EXISTS (SELECT 1 FROM Challenge step JOIN step.profiles stepProfile
              WHERE step.scenario = sc AND step.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
                AND step.active = true AND step.status = :status AND step.difficulty = c.difficulty
                AND stepProfile.id = p.id)
        GROUP BY p.id, p.name, c.difficulty, c.type, skill.id, skill.name
    """)
    List<Object[]> countArchitectureCoverageBySkill(
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("status") ContentStatus status);

    @Query(value = """
        SELECT DISTINCT c FROM Challenge c JOIN c.categories cat JOIN c.profiles p
        WHERE c.active = true AND c.status = :status AND c.type = :type
          AND c.difficulty = :difficulty AND p.id = :profileId AND p.active = true AND cat.id = :taxonomyId
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
        """)
    Page<Challenge> findCoverageChallengesByCategory(
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("type") ChallengeType type,
            @Param("status") ContentStatus status,
            @Param("taxonomyId") Long taxonomyId,
            Pageable pageable);

    @Query(value = """
        SELECT DISTINCT c FROM Challenge c JOIN c.skills skill JOIN c.profiles p
        WHERE c.active = true AND c.status = :status AND c.type = :type
          AND c.difficulty = :difficulty AND p.id = :profileId AND p.active = true AND skill.id = :taxonomyId
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
        """)
    Page<Challenge> findCoverageChallengesBySkill(
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("type") ChallengeType type,
            @Param("status") ContentStatus status,
            @Param("taxonomyId") Long taxonomyId,
            Pageable pageable);

    List<Challenge> findByScenarioIdOrderByStepOrderAsc(Long scenarioId);

    long countByScenarioId(Long scenarioId);

    @Query("""
        SELECT DISTINCT c FROM Challenge c
        JOIN c.profiles p
        WHERE p.code IN :codes
          AND c.status = :status
        ORDER BY c.id
    """)
    List<Challenge> findForExport(
        @Param("codes") Collection<String> codes,
        @Param("status") ContentStatus status
    );

    @Query(value = """
        SELECT DISTINCT c.id FROM Challenge c
        JOIN c.profiles p
        WHERE p.code IN :codes
          AND c.status = :status
        ORDER BY c.id
    """, countQuery = """
        SELECT COUNT(DISTINCT c.id) FROM Challenge c
        JOIN c.profiles p
        WHERE p.code IN :codes
          AND c.status = :status
    """)
    Page<Long> findExportIds(
        @Param("codes") Collection<String> codes,
        @Param("status") ContentStatus status,
        Pageable pageable
    );

    @Query("""
        SELECT c FROM Challenge c
        WHERE (
            LOWER(c.title) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(c.question) LIKE LOWER(CONCAT('%', :search, '%')))
        AND (:status IS NULL OR c.status = :status)
        AND (:type IS NULL OR c.type = :type)
        AND (:difficulty IS NULL OR c.difficulty = :difficulty)
        AND (:profileId IS NULL OR EXISTS (
            SELECT 1 FROM Challenge c2 JOIN c2.profiles p2
            WHERE c2 = c AND p2.id = :profileId))
        ORDER BY c.updatedAt DESC
    """)
    Page<Challenge> searchForAdmin(
        @Param("search") String search,
        @Param("status") ContentStatus status,
        @Param("type") ChallengeType type,
        @Param("difficulty") DifficultyLevel difficulty,
        @Param("profileId") Long profileId,
        Pageable pageable
    );

    @Query("""
        SELECT DISTINCT c.id FROM Challenge c
        LEFT JOIN c.categories cat
        LEFT JOIN c.skills s
        LEFT JOIN c.profiles p
        WHERE c.active = true
        AND c.type = :type
        AND c.status = :status
        AND (:difficulty IS NULL OR c.difficulty = :difficulty)
        AND (:profile IS NULL OR p = :profile)
        AND (:categoryIds IS NULL OR cat.id IN :categoryIds)
        AND (:skillIds IS NULL OR s.id IN :skillIds)
    """)
    List<Long> findMatchingChallengeIds(
        @Param("type") ChallengeType type,
        @Param("difficulty") DifficultyLevel difficulty,
        @Param("profile") Profile profile,
        @Param("status") ContentStatus status,
        @Param("categoryIds") Set<Long> categoryIds,
        @Param("skillIds") Set<Long> skillIds
    );

    @Query("""
        SELECT c FROM Challenge c
        LEFT JOIN c.profiles p
        WHERE c.active = true
          AND c.type = :type
          AND c.status = :status
          AND (:difficulty IS NULL OR c.difficulty = :difficulty)
          AND (:profile IS NULL OR p = :profile)
          AND c.scenario = :scenario
        ORDER BY c.stepOrder ASC
    """)
    List<Challenge> findScenarioChallenges(
        @Param("type") ChallengeType type,
        @Param("difficulty") DifficultyLevel difficulty,
        @Param("profile") Profile profile,
        @Param("status") ContentStatus status,
        @Param("scenario") InterviewScenario scenario
    );


    @Query(value = """
        SELECT sc.id, sc.title, COUNT(DISTINCT step.id)
        FROM InterviewScenario sc JOIN Challenge c ON c.scenario = sc
             JOIN c.profiles p JOIN c.categories cat
             JOIN Challenge step ON step.scenario = sc JOIN step.profiles stepProfile
        WHERE c.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND c.active = true AND c.status = :status AND c.difficulty = :difficulty
          AND p.id = :profileId AND p.active = true AND sc.active = true AND cat.id = :taxonomyId
          AND sc.mode = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND step.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND step.active = true AND step.status = :status AND step.difficulty = :difficulty
          AND stepProfile.id = :profileId
        GROUP BY sc.id, sc.title
        ORDER BY sc.title, sc.id
        """,
        countQuery = """
        SELECT COUNT(DISTINCT sc.id) FROM InterviewScenario sc JOIN Challenge c ON c.scenario = sc
             JOIN c.profiles p JOIN c.categories cat
        WHERE c.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND c.active = true AND c.status = :status AND c.difficulty = :difficulty
          AND p.id = :profileId AND p.active = true AND sc.active = true AND cat.id = :taxonomyId
          AND sc.mode = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND EXISTS (SELECT 1 FROM Challenge step JOIN step.profiles stepProfile
              WHERE step.scenario = sc AND step.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
                AND step.active = true AND step.status = :status AND step.difficulty = :difficulty
                AND stepProfile.id = :profileId)
        """)
    Page<Object[]> findCoverageScenariosByCategory(
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("status") ContentStatus status,
            @Param("taxonomyId") Long taxonomyId,
            Pageable pageable);

    @Query(value = """
        SELECT sc.id, sc.title, COUNT(DISTINCT step.id)
        FROM InterviewScenario sc JOIN Challenge c ON c.scenario = sc
             JOIN c.profiles p JOIN c.skills skill JOIN Challenge step ON step.scenario = sc
             JOIN step.profiles stepProfile
        WHERE c.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND c.active = true AND c.status = :status AND c.difficulty = :difficulty
          AND p.id = :profileId AND p.active = true AND sc.active = true AND skill.id = :taxonomyId
          AND sc.mode = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND step.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND step.active = true AND step.status = :status AND step.difficulty = :difficulty
          AND stepProfile.id = :profileId
        GROUP BY sc.id, sc.title
        ORDER BY sc.title, sc.id
        """,
        countQuery = """
        SELECT COUNT(DISTINCT sc.id) FROM InterviewScenario sc JOIN Challenge c ON c.scenario = sc
             JOIN c.profiles p JOIN c.skills skill
        WHERE c.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND c.active = true AND c.status = :status AND c.difficulty = :difficulty
          AND p.id = :profileId AND p.active = true AND sc.active = true AND skill.id = :taxonomyId
          AND sc.mode = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND EXISTS (SELECT 1 FROM Challenge step JOIN step.profiles stepProfile
              WHERE step.scenario = sc AND step.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
                AND step.active = true AND step.status = :status AND step.difficulty = :difficulty
                AND stepProfile.id = :profileId)
        """)
    Page<Object[]> findCoverageScenariosBySkill(
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("status") ContentStatus status,
            @Param("taxonomyId") Long taxonomyId,
            Pageable pageable);

    @Query("""
        SELECT c FROM Challenge c JOIN c.profiles p
        WHERE c.type = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND c.active = true AND c.status = :status AND c.difficulty = :difficulty
          AND p.id = :profileId AND p.active = true AND c.scenario.id = :scenarioId AND c.scenario.active = true
          AND c.scenario.mode = com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
          AND (SIZE(p.allowedTypes) = 0 OR c.type MEMBER OF p.allowedTypes)
        ORDER BY c.stepOrder ASC
        """)
    Page<Challenge> findCoverageScenarioSteps(
            @Param("scenarioId") Long scenarioId,
            @Param("profileId") Long profileId,
            @Param("difficulty") DifficultyLevel difficulty,
            @Param("status") ContentStatus status,
            Pageable pageable);

    @Query("""
        SELECT c.id FROM Challenge c
        WHERE c.externalId IS NULL OR c.contentHash IS NULL
        ORDER BY c.id
    """)
    List<Long> findIdsMissingIdentity(Pageable pageable);

    @Query("""
        SELECT DISTINCT c FROM Challenge c
        LEFT JOIN FETCH c.options
        LEFT JOIN FETCH c.scenario
        WHERE c.id IN :ids
    """)
    List<Challenge> findAllByIdWithDetails(@Param("ids") List<Long> ids);

    @Query("""
        SELECT c.contentHash FROM Challenge c
        WHERE c.contentHash IS NOT NULL
        GROUP BY c.contentHash
        HAVING COUNT(c) > 1
    """)
    List<String> findDuplicatedContentHashes();

    @Query("""
        SELECT c.id, c.title FROM Challenge c
        WHERE c.contentHash = :contentHash
        ORDER BY c.id
    """)
    List<ChallengeTitleView> findIdTitleByContentHash(@Param("contentHash") String contentHash);

    @Query("""
        SELECT DISTINCT cat
        FROM Challenge c
        JOIN c.categories cat
        JOIN c.profiles p
        WHERE p.id = :profileId
          AND c.active = true
          AND c.status = com.interview.simulator.challenge.entity.ContentStatus.VALIDATED
        ORDER BY cat.id
    """)
    List<Category> findValidatedCategoriesByProfile(@Param("profileId") Long profileId);

    @Query("""
        SELECT DISTINCT s
        FROM Challenge c
        JOIN c.skills s
        JOIN c.profiles p
        WHERE p.id = :profileId
          AND c.active = true
          AND c.status = com.interview.simulator.challenge.entity.ContentStatus.VALIDATED
        ORDER BY s.id
    """)
    List<Skill> findValidatedSkillsByProfile(@Param("profileId") Long profileId);

    @Query("""
        SELECT DISTINCT cat
        FROM Challenge c
        JOIN c.categories cat
        JOIN c.profiles p
        WHERE p.id = :profileId
          AND c.active = true
          AND c.status = com.interview.simulator.challenge.entity.ContentStatus.VALIDATED
          AND (:type IS NULL OR c.type = :type)
          AND (:difficulty IS NULL OR c.difficulty = :difficulty)
        ORDER BY cat.id
    """)
    List<Category> findValidatedCategoriesByProfileAndFilters(
        @Param("profileId") Long profileId,
        @Param("type") ChallengeType type,
        @Param("difficulty") DifficultyLevel difficulty);

    @Query("""
        SELECT DISTINCT s
        FROM Challenge c
        JOIN c.skills s
        JOIN c.profiles p
        WHERE p.id = :profileId
          AND c.active = true
          AND c.status = com.interview.simulator.challenge.entity.ContentStatus.VALIDATED
          AND (:type IS NULL OR c.type = :type)
          AND (:difficulty IS NULL OR c.difficulty = :difficulty)
        ORDER BY s.id
    """)
    List<Skill> findValidatedSkillsByProfileAndFilters(
        @Param("profileId") Long profileId,
        @Param("type") ChallengeType type,
        @Param("difficulty") DifficultyLevel difficulty);

    interface ChallengeTitleView {
        Long getId();
        String getTitle();
    }

    @Query("""
        SELECT cat.name, c.difficulty, COUNT(DISTINCT c)
        FROM Challenge c JOIN c.categories cat JOIN c.profiles p
        WHERE c.active = true
          AND c.status = com.interview.simulator.challenge.entity.ContentStatus.VALIDATED
          AND p = :profile
          AND c.type <> com.interview.simulator.challenge.entity.ChallengeType.ARCHITECTURE
        GROUP BY cat.name, c.difficulty
    """)
    List<Object[]> countCatalogueByCategory(@Param("profile") Profile profile);

    @Query("""
        SELECT COUNT(DISTINCT c) FROM Challenge c
        JOIN c.categories cat
        JOIN c.profiles p
        WHERE c.active = true
          AND c.status = com.interview.simulator.challenge.entity.ContentStatus.VALIDATED
          AND c.type = :type
          AND c.difficulty = :difficulty
          AND p = :profile
          AND cat.name IN :categories
    """)
    long countForSuggestion(
        @Param("profile") Profile profile,
        @Param("type") ChallengeType type,
        @Param("difficulty") DifficultyLevel difficulty,
        @Param("categories") Collection<String> categories
    );

    @Query(value = """
        SELECT c.id FROM challenges c
        JOIN challenge_profiles cp ON cp.challenge_id = c.id
        WHERE cp.profile_id = :profileId AND c.active = true AND c.status = 'VALIDATED'
          AND c.type = 'SITUATIONAL_QCM' AND c.selection_type = 'SINGLE_CHOICE'
          AND c.code_snippet IS NULL AND c.difficulty = :difficulty
          AND (:categoryId = 0 OR EXISTS (
              SELECT 1 FROM challenge_categories cc
              WHERE cc.challenge_id = c.id AND cc.category_id = :categoryId))
        ORDER BY c.showcase DESC, random()
        LIMIT 1
        """, nativeQuery = true)
    List<Long> findFlashCandidate(@Param("profileId") Long profileId,
                                  @Param("difficulty") String difficulty,
                                  @Param("categoryId") long categoryId);
}
