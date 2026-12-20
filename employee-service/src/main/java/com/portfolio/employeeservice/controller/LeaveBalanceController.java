package com.portfolio.employeeservice.controller;

import com.portfolio.employeeservice.saga.LeaveBalance;
import com.portfolio.employeeservice.services.EmployeeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/employees")
public class LeaveBalanceController {
    private final LeaveBalance balances;
    private final EmployeeService employees;

    public record Balance(int year, int remainingDays) {}

    @GetMapping("/{id}/leave-balance")
    public Balance balance(@PathVariable long id, @RequestParam int year) {
        employees.findById(id);
        return new Balance(year, balances.remaining(id, year));
    }
}
