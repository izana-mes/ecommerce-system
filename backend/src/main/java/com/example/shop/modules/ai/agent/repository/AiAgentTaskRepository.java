package com.example.shop.modules.ai.agent.repository;

import com.example.shop.modules.ai.agent.entity.AiAgentTask;
import com.example.shop.modules.ai.agent.entity.TaskStatus;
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
public interface AiAgentTaskRepository extends JpaRepository<AiAgentTask, UUID> {

    Page<AiAgentTask> findByUserOrderByCreatedAtDesc(User user, Pageable pageable);

    @Query("SELECT t FROM AiAgentTask t WHERE t.user = :user AND t.role = :role ORDER BY t.createdAt DESC")
    Page<AiAgentTask> findByUserAndRole(@Param("user") User user, @Param("role") String role, Pageable pageable);

    List<AiAgentTask> findByStatus(TaskStatus status);

    @Query("SELECT t FROM AiAgentTask t LEFT JOIN FETCH t.steps WHERE t.id = :id")
    Optional<AiAgentTask> findByIdWithSteps(@Param("id") UUID id);
}
