package com.portfolio.payrollservice.dto;

import com.portfolio.payrollservice.client.EmployeeDto;
import java.math.BigDecimal;

public record EmployeeSummaryDto(Long id, String fullName, String email, String position,
                                 String department, BigDecimal currentBaseSalary) {

    public static EmployeeSummaryDto from(EmployeeDto e) {
        return new EmployeeSummaryDto(
                e.id(),
                e.firstName() + " " + e.lastName(),
                e.email(),
                e.position(),
                e.department() == null ? null : e.department().name(),
                e.baseSalary());
    }
}