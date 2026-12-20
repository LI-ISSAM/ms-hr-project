package com.portfolio.leaveservice.dto;

import com.portfolio.leaveservice.entity.LeaveStatus;
import com.portfolio.leaveservice.entity.LeaveType;
import com.portfolio.leaveservice.entity.SagaPhase;
import java.time.LocalDate;

public record LeaveDetailsDto(
        Long id,
        Long employeeId,
        LeaveType type,
        LeaveStatus status,
        LocalDate startDate,
        LocalDate endDate,
        long durationDays,
        String reason,
        EmployeeSummaryDto employee,
        String employeeStatus,
        SagaPhase sagaPhase,
        String decisionReason
) {
}
