package com.interview.simulator.assistant.debrief;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SimulationDebriefRepository extends JpaRepository<SimulationDebrief, Long> {
}
