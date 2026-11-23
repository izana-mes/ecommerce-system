package com.example.shop.modules.ai.agent.repository;

import com.example.shop.modules.ai.agent.entity.AiProactiveInsight;
import com.example.shop.modules.ai.agent.entity.InsightStatus;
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
public interface AiProactiveInsightRepository extends JpaRepository<AiProactiveInsight, UUID> {

    Optional<AiProactiveInsight> findByDedupKey(String dedupKey);

    @Query("SELECT i FROM AiProactiveInsight i WHERE i.targetRole = :role " +
           "AND (i.targetUser IS NULL OR i.targetUser = :user) " +
           "AND i.status = :status ORDER BY i.createdAt DESC")
    Page<AiProactiveInsight> findActiveForUserAndRole(
            @Param("user") User user,
            @Param("role") String role,
            @Param("status") InsightStatus status,
            Pageable pageable
    );

    List<AiProactiveInsight> findByStatus(InsightStatus status);
}
