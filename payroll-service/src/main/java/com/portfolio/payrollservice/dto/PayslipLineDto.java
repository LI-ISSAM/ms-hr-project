package com.portfolio.payrollservice.dto;

import java.math.BigDecimal;

public record PayslipLineDto(Long id, String period, BigDecimal netSalary) {
}