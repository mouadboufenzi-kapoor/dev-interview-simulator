package com.interview.simulator.challenge.repository;

import com.interview.simulator.challenge.entity.ChallengeCondenseBackup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ChallengeCondenseBackupRepository extends JpaRepository<ChallengeCondenseBackup, Long> {

    Optional<ChallengeCondenseBackup> findByChallengeId(Long challengeId);
}
