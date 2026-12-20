package com.portfolio.leaveservice.query;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.portfolio.leaveservice.dto.EmployeeSummaryDto;
import com.portfolio.leaveservice.dto.LeaveDetailsDto;
import com.portfolio.leaveservice.entity.LeaveStatus;
import com.portfolio.leaveservice.entity.LeaveType;
import com.portfolio.leaveservice.entity.SagaPhase;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "leave_view")
@Getter
@Setter
public class LeaveView {
    @Id
    private Long id;
    private Long employeeId;
    private LocalDate startDate;
    private LocalDate endDate;
    private String idempotencyKey;
    private String reason;
    private String decisionReason;
    @Enumerated(EnumType.STRING)
    private LeaveType type;
    @Enumerated(EnumType.STRING)
    private LeaveStatus status;
    @Enumerated(EnumType.STRING)
    private SagaPhase sagaPhase;

    @JsonIgnore private String employeeName;
    @JsonIgnore private String employeeEmail;
    @JsonIgnore private String employeePosition;
    @JsonIgnore private String departmentName;
    @JsonIgnore private String employeeStatus;
    @JsonIgnore private int progress;

    public LeaveDetailsDto details() {
        var employee = employeeName == null && employeeEmail == null ? null :
                new EmployeeSummaryDto(employeeId, employeeName, employeeEmail, employeePosition, departmentName);
        return new LeaveDetailsDto(id, employeeId, type, status, startDate, endDate,
                ChronoUnit.DAYS.between(startDate, endDate) + 1, reason, employee, employeeStatus,
                sagaPhase, decisionReason);
    }
}
