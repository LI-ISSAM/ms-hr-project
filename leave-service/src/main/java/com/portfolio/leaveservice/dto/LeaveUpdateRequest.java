package com.portfolio.leaveservice.dto;

import com.portfolio.leaveservice.entity.LeaveType;
import java.time.LocalDate;

public record LeaveUpdateRequest(LocalDate startDate, LocalDate endDate, LeaveType type, String reason) {
}