package com.portfolio.payrollservice.dto;

import java.math.BigDecimal;

public record PayslipUpdateRequest(BigDecimal bonus) {
}