package com.portfolio.payrollservice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PayslipDetailsDto(
        Long id,
        Long employeeId,
        int month,
        int year,
        String period,                    // calculé : "2026-11"
        BigDecimal baseSalary,            // salaire de base AU MOMENT de la génération
        BigDecimal bonus,
        Long unpaidLeaveDays,
        BigDecimal unpaidLeaveDeduction,
        BigDecimal grossSalary,           // calculé : base - retenue + prime
        BigDecimal deductions,
        BigDecimal netSalary,
        LocalDateTime generatedAt,
        EmployeeSummaryDto employee,      // données issues d'Employee Service (null si indisponible)
        String employeeStatus) {          // OK, NOT_FOUND ou UNAVAILABLE
}