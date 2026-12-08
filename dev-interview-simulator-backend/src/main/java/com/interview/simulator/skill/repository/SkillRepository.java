package com.interview.simulator.skill.repository;

import com.interview.simulator.skill.entity.Skill;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Set;

@Repository
public interface SkillRepository extends JpaRepository<Skill, Long> {

    Set<Skill> findByNameIn(Set<String> names);

    List<Skill> findAllByOrderByNameAsc();

    @Query("SELECT DISTINCT s FROM Challenge c JOIN c.profiles p JOIN c.skills s "
            + "WHERE p.id IN :profileIds ORDER BY s.name")
    List<Skill> findDistinctByProfileIds(@Param("profileIds") Collection<Long> profileIds);
}