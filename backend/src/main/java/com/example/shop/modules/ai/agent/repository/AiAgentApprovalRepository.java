package com.example.shop.modules.ai.agent.repository;

import com.example.shop.modules.ai.agent.entity.AiAgentApproval;
import com.example.shop.modules.ai.agent.entity.ApprovalStatus;
import com.example.shop.modules.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AiAgentApprovalRepository extends JpaRepository<AiAgentApproval, UUID> {

    Optional<AiAgentApproval> findByToken(String token);

    List<AiAgentApproval> findByUserAndStatus(User user, ApprovalStatus status);

    @Query("SELECT a FROM AiAgentApproval a WHERE a.task.id = :taskId ORDER BY a.createdAt DESC")
    List<AiAgentApproval> findByTaskId(@Param("taskId") UUID taskId);

    @Query("SELECT a FROM AiAgentApproval a WHERE a.status = 'PENDING' AND a.expiresAt < :now")
    List<AiAgentApproval> findExpiredPending(@Param("now") LocalDateTime now);
}
