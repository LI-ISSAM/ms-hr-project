package com.portfolio.payrollservice.dto;

import java.math.BigDecimal;
import java.util.List;

public record EmployeePayrollSummaryDto(
        Long employeeId,
        EmployeeSummaryDto employee,       // Employee Service (null si indisponible ou supprimé)
        String employeeStatus,             // OK, NOT_FOUND ou UNAVAILABLE
        Long unpaidDaysCurrentMonth,       // Leave Service (null si indisponible)
        String leaveServiceStatus,         // OK ou UNAVAILABLE
        int payslipCount,                  // base locale
        BigDecimal totalDeductions,
        BigDecimal totalNet,
        BigDecimal averageNet,
        List<PayslipLineDto> payslips) {
}