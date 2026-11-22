package com.portfolio.leaveservice.client;

public record EmployeeDto(Long id, String firstName, String lastName, String email,
                          String position, DepartmentDto department) {
}