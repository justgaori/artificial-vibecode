package com.promptbench.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PromptLogRepository extends JpaRepository<PromptLog, Long> {
    List<PromptLog> findBySessionIdOrderBySeqAsc(Long sessionId);
    int countBySessionId(Long sessionId);
}
