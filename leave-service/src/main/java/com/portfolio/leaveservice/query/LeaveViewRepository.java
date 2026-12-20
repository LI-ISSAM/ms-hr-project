package com.portfolio.leaveservice.query;

import com.portfolio.leaveservice.entity.LeaveStatus;
import com.portfolio.leaveservice.entity.LeaveType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveViewRepository extends JpaRepository<LeaveView, Long> {
    List<LeaveView> findByEmployeeId(Long employeeId);
    List<LeaveView> findByStatus(LeaveStatus status);
    List<LeaveView> findByEmployeeIdAndTypeAndStatus(Long employeeId, LeaveType type, LeaveStatus status);
}
