package com.portfolio.payrollservice.service;

import com.portfolio.payrollservice.client.ResilientEmployeeClient;
import com.portfolio.payrollservice.client.ResilientLeaveClient;
import com.portfolio.payrollservice.dto.EmployeePayrollSummaryDto;
import com.portfolio.payrollservice.dto.EmployeeSummaryDto;
import com.portfolio.payrollservice.dto.PayslipDetailsDto;
import com.portfolio.payrollservice.dto.PayslipLineDto;
import com.portfolio.payrollservice.entity.Payslip;
import com.portfolio.payrollservice.exception.RemoteServiceUnavailableException;
import com.portfolio.payrollservice.repository.PayslipRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Slf4j
public class PayrollAggregationService {

    public static final String OK = "OK";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String UNAVAILABLE = "UNAVAILABLE";

    private final PayslipRepository repo;
    private final PayrollService payrollService;
    private final ResilientEmployeeClient employeeClient;
    private final ResilientLeaveClient leaveClient;

    // Une fiche + son employé
    public PayslipDetailsDto getDetails(Long id) {
        Payslip p = payrollService.findById(id);                       // 404 si la fiche n'existe pas
        Lookup lookup = lookupEmployee(p.getEmployeeId());

        BigDecimal unpaid = p.getUnpaidLeaveDeducation() == null ? BigDecimal.ZERO : p.getUnpaidLeaveDeducation();
        BigDecimal bonus = p.getBonus() == null ? BigDecimal.ZERO : p.getBonus();
        BigDecimal gross = p.getBaseSalary().subtract(unpaid).add(bonus);

        return new PayslipDetailsDto(
                p.getId(), p.getEmployeeId(), p.getMonth(), p.getYear(),
                period(p),
                p.getBaseSalary(), p.getBonus(), p.getUnpaidLeaveDays(), p.getUnpaidLeaveDeducation(),
                gross, p.getDeductions(), p.getNetSalary(), p.getGeneratedAt(),
                lookup.employee(), lookup.status());
    }

    // Un employé : identité (Employee) + jours sans solde du mois courant (Leave) + fiches (base locale)
    public EmployeePayrollSummaryDto getEmployeeSummary(Long employeeId) {
        List<Payslip> payslips = repo.findByEmployeeId(employeeId);

        // 1er service distant
        Lookup lookup = lookupEmployee(employeeId);
        if (payslips.isEmpty() && NOT_FOUND.equals(lookup.status())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found: " + employeeId);
        }

        // 2e service distant
        Long unpaidDays = null;
        String leaveStatus = OK;
        LocalDate today = LocalDate.now();
        try {
            unpaidDays = leaveClient.getUnpaidDays(employeeId, today.getMonthValue(), today.getYear());
        } catch (RemoteServiceUnavailableException ex) {
            log.warn("Leave unavailable while aggregating (employee {}): {}", employeeId, ex.getMessage());
            leaveStatus = UNAVAILABLE;
        }

        // Données locales
        BigDecimal totalNet = payslips.stream().map(Payslip::getNetSalary)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalDeductions = payslips.stream().map(Payslip::getDeductions)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal averageNet = payslips.isEmpty()
                ? BigDecimal.ZERO
                : totalNet.divide(BigDecimal.valueOf(payslips.size()), 2, RoundingMode.HALF_UP);

        List<PayslipLineDto> lines = payslips.stream()
                .sorted(Comparator.comparingInt(Payslip::getYear).thenComparingInt(Payslip::getMonth))
                .map(p -> new PayslipLineDto(p.getId(), period(p), p.getNetSalary()))
                .toList();

        return new EmployeePayrollSummaryDto(
                employeeId, lookup.employee(), lookup.status(),
                unpaidDays, leaveStatus,
                payslips.size(), totalDeductions, totalNet, averageNet, lines);
    }

    private Lookup lookupEmployee(Long employeeId) {
        try {
            return employeeClient.findById(employeeId)
                    .map(e -> new Lookup(EmployeeSummaryDto.from(e), OK))
                    .orElseGet(() -> new Lookup(null, NOT_FOUND));
        } catch (RemoteServiceUnavailableException ex) {
            log.warn("Employee unavailable while aggregating (employee {}): {}", employeeId, ex.getMessage());
            return new Lookup(null, UNAVAILABLE);
        }
    }

    private String period(Payslip p) {
        return String.format("%d-%02d", p.getYear(), p.getMonth());
    }

    private record Lookup(EmployeeSummaryDto employee, String status) {
    }
}