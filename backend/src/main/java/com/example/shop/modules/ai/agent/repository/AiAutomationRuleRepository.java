package com.example.shop.modules.ai.agent.repository;

import com.example.shop.modules.ai.agent.entity.AiAutomationRule;
import com.example.shop.modules.ai.agent.entity.AutomationTriggerType;
import com.example.shop.modules.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AiAutomationRuleRepository extends JpaRepository<AiAutomationRule, UUID> {

    Page<AiAutomationRule> findByUserOrderByCreatedAtDesc(User user, Pageable pageable);

    @Query("SELECT r FROM AiAutomationRule r JOIN FETCH r.user WHERE r.isEnabled = true AND r.triggerType = :triggerType")
    List<AiAutomationRule> findByIsEnabledTrueAndTriggerType(@Param("triggerType") AutomationTriggerType triggerType);

    Optional<AiAutomationRule> findByIdAndUser(UUID id, User user);
}
