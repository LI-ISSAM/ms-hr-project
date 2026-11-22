package com.portfolio.employeeservice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record EmployeeRequest(
        String firstName,
        String lastName,
        String email,
        String position,
        BigDecimal baseSalary,
        LocalDate hireDate,
        Long departmentId
) {}