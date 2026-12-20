package com.portfolio.leaveservice.repository;


import com.portfolio.leaveservice.entity.LeaveRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select l from LeaveRequest l where l.id = :id")
    Optional<LeaveRequest> lockById(Long id);

    Optional<LeaveRequest> findByIdempotencyKey(String idempotencyKey);
}
