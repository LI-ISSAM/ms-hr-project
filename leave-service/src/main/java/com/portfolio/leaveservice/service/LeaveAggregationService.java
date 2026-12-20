package com.portfolio.leaveservice.service;

import com.portfolio.leaveservice.client.ResilientEmployeeClient;
import com.portfolio.leaveservice.dto.EmployeeSummaryDto;
import com.portfolio.leaveservice.dto.LeaveDetailsDto;
import com.portfolio.leaveservice.entity.LeaveRequest;
import com.portfolio.leaveservice.entity.LeaveStatus;
import com.portfolio.leaveservice.exception.RemoteServiceUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class LeaveAggregationService {

    public static final String EMPLOYEE_OK = "OK";
    public static final String EMPLOYEE_NOT_FOUND = "NOT_FOUND";
    public static final String EMPLOYEE_UNAVAILABLE = "UNAVAILABLE";

    private final LeaveService leaveService;
    private final ResilientEmployeeClient employeeClient;

    // Une demande + son employé
    public LeaveDetailsDto getDetails(Long id) {
        LeaveRequest leave = leaveService.findById(id);               // 404 si la demande n'existe pas
        return toDetails(leave, lookup(leave.getEmployeeId()));
    }

    // Toutes les demandes (ou celles d'un statut) + leurs employés
    public List<LeaveDetailsDto> listDetails(LeaveStatus status) {
        List<LeaveRequest> leaves = (status == null)
                ? leaveService.findAll()
                : leaveService.findByStatus(status);

        // Une seule recherche par employé distinct (pas une par demande)
        Map<Long, Lookup> lookups = new HashMap<>();
        boolean serviceDown = false;
        for (Long employeeId : leaves.stream().map(LeaveRequest::getEmployeeId).distinct().toList()) {
            if (serviceDown) {
                // Employee est en panne : inutile d'insister pour chaque employé
                lookups.put(employeeId, Lookup.unavailable());
                continue;
            }
            Lookup lookup = lookup(employeeId);
            lookups.put(employeeId, lookup);
            serviceDown = EMPLOYEE_UNAVAILABLE.equals(lookup.status());
        }
        return leaves.stream()
                .map(l -> toDetails(l, lookups.get(l.getEmployeeId())))
                .toList();
    }

    private Lookup lookup(Long employeeId) {
        try {
            return employeeClient.findById(employeeId)
                    .map(e -> new Lookup(EmployeeSummaryDto.from(e), EMPLOYEE_OK))
                    .orElseGet(() -> new Lookup(null, EMPLOYEE_NOT_FOUND));
        } catch (RemoteServiceUnavailableException ex) {
            log.warn("Employee unavailable while aggregating (employee {}): {}", employeeId, ex.getMessage());
            return Lookup.unavailable();
        }
    }

    private LeaveDetailsDto toDetails(LeaveRequest l, Lookup lookup) {
        return new LeaveDetailsDto(
                l.getId(),
                l.getEmployeeId(),
                l.getType(),
                l.getStatus(),
                l.getStartDate(),
                l.getEndDate(),
                ChronoUnit.DAYS.between(l.getStartDate(), l.getEndDate()) + 1,
                l.getReason(),
                lookup.employee(),
                lookup.status(), l.getSagaPhase(), l.getDecisionReason());
    }

    private record Lookup(EmployeeSummaryDto employee, String status) {
        static Lookup unavailable() {
            return new Lookup(null, EMPLOYEE_UNAVAILABLE);
        }
    }
}
