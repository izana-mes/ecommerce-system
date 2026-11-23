package com.example.shop.modules.ai.agent.repository;

import com.example.shop.modules.ai.agent.entity.AiAutomationExecution;
import com.example.shop.modules.ai.agent.entity.AiAutomationRule;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface AiAutomationExecutionRepository extends JpaRepository<AiAutomationExecution, UUID> {

    Page<AiAutomationExecution> findByRuleOrderByTriggeredAtDesc(AiAutomationRule rule, Pageable pageable);
}
