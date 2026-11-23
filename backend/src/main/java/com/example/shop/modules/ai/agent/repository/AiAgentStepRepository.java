package com.example.shop.modules.ai.agent.repository;

import com.example.shop.modules.ai.agent.entity.AiAgentStep;
import com.example.shop.modules.ai.agent.entity.AiAgentTask;
import com.example.shop.modules.ai.agent.entity.StepStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AiAgentStepRepository extends JpaRepository<AiAgentStep, UUID> {

    List<AiAgentStep> findByTaskOrderByStepIndexAsc(AiAgentTask task);

    Optional<AiAgentStep> findByTaskAndStepIndex(AiAgentTask task, Integer stepIndex);

    List<AiAgentStep> findByTaskAndStatus(AiAgentTask task, StepStatus status);
}
