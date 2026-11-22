package com.portfolio.payrollservice.controller;

import com.portfolio.payrollservice.dto.CreationResult;
import com.portfolio.payrollservice.dto.EmployeePayrollSummaryDto;
import com.portfolio.payrollservice.dto.PayslipDetailsDto;
import com.portfolio.payrollservice.dto.PayslipUpdateRequest;
import com.portfolio.payrollservice.entity.Payslip;
import com.portfolio.payrollservice.service.PayrollAggregationService;
import com.portfolio.payrollservice.service.PayrollService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/payrolls")
@RequiredArgsConstructor
public class PayrollController {

    private final PayrollService service;
    private final PayrollAggregationService aggregationService;

    @GetMapping
    public List<Payslip> all() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public Payslip one(@PathVariable Long id) {
        return service.findById(id);
    }

    @GetMapping("/employee/{employeeId}")
    public List<Payslip> byEmployee(@PathVariable Long employeeId) {
        return service.findByEmployee(employeeId);
    }

    @PostMapping("/generate")
    public ResponseEntity<Payslip> generate(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                            @RequestParam Long employeeId,
                                            @RequestParam int month,
                                            @RequestParam int year,
                                            @RequestParam(required = false) BigDecimal bonus) {
        CreationResult<Payslip> result = service.generate(employeeId, month, year, bonus, idempotencyKey);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .header("Idempotent-Replayed", String.valueOf(!result.created()))
                .body(result.value());
    }
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
    @PutMapping("/{id}")
    public Payslip updateBonus(@PathVariable Long id, @RequestBody PayslipUpdateRequest req) {
        return service.updateBonus(id, req.bonus());
    }
    @GetMapping("/{id}/details")
    public PayslipDetailsDto details(@PathVariable Long id) {
        return aggregationService.getDetails(id);
    }

    @GetMapping("/employee/{employeeId}/summary")
    public EmployeePayrollSummaryDto employeeSummary(@PathVariable Long employeeId) {
        return aggregationService.getEmployeeSummary(employeeId);
    }

}