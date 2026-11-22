package com.portfolio.leaveservice.dto;

import com.portfolio.leaveservice.client.EmployeeDto;

public record EmployeeSummaryDto(Long id, String fullName, String email,
                                 String position, String department) {

    public static EmployeeSummaryDto from(EmployeeDto e) {
        return new EmployeeSummaryDto(
                e.id(),
                e.firstName() + " " + e.lastName(),
                e.email(),
                e.position(),
                e.department() == null ? null : e.department().name());
    }
}