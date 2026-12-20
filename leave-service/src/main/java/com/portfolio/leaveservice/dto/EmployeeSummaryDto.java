package com.portfolio.leaveservice.dto;

public record EmployeeSummaryDto(Long id, String fullName, String email,
                                 String position, String department) {
}
