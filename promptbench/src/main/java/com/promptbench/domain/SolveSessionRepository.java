package com.promptbench.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SolveSessionRepository extends JpaRepository<SolveSession, Long> {
    List<SolveSession> findByProblemIdAndStatus(Long problemId, SessionStatus status);
    List<SolveSession> findByStatus(SessionStatus status);
    List<SolveSession> findTop20ByOrderByIdDesc();
    List<SolveSession> findByUserIdOrderByIdAsc(Long userId);
}
