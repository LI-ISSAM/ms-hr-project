package com.portfolio.leaveservice.controller;


import com.portfolio.leaveservice.client.UnpaidDaysDto;
import com.portfolio.leaveservice.dto.CreationResult;
import com.portfolio.leaveservice.dto.LeaveDetailsDto;
import com.portfolio.leaveservice.dto.LeaveUpdateRequest;
import com.portfolio.leaveservice.entity.LeaveRequest;
import com.portfolio.leaveservice.entity.LeaveStatus;
import com.portfolio.leaveservice.service.LeaveAggregationService;
import com.portfolio.leaveservice.service.LeaveService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/leaves")
@RequiredArgsConstructor
public class LeaveController {

    private final LeaveService service;
    private final LeaveAggregationService aggregationService;

    @GetMapping
    public List<LeaveRequest> all() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    public LeaveRequest one(@PathVariable Long id) {
        return service.findById(id);
    }

    @GetMapping("/employee/{employeeId}")
    public List<LeaveRequest> byEmployee(@PathVariable Long employeeId) {
        return service.findByEmployee(employeeId);
    }

    @GetMapping("/status/{status}")
    public List<LeaveRequest> byStatus(@PathVariable LeaveStatus status) {
        return service.findByStatus(status);
    }

    @GetMapping("/employee/{employeeId}/unpaid-days")
    public UnpaidDaysDto unpaidDays(@PathVariable Long employeeId,
                                    @RequestParam int month,
                                    @RequestParam int year
                                    ){
        return new UnpaidDaysDto(employeeId,month,year,
                service.countUnpaidDays(employeeId,month,year)
                );
    }

    @PostMapping
    public ResponseEntity<LeaveRequest> create(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                               @RequestBody LeaveRequest req) {
        CreationResult<LeaveRequest> result = service.create(req, idempotencyKey);
        return ResponseEntity.status(result.created() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                .header("Location", "leaves/" + result.value().getId())
                .header("Idempotent-Replayed", String.valueOf(!result.created()))
                .body(result.value());
    }
    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.CREATED)
    public LeaveRequest update(@PathVariable Long id,@RequestBody LeaveUpdateRequest req) {return service.update(id,req);}
    @PutMapping("/{id}/approve")
    public LeaveRequest approve(@PathVariable Long id) {
        return service.changeStatus(id, LeaveStatus.APPROVED);
    }
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @PutMapping("/{id}/reject")
    public LeaveRequest reject(@PathVariable Long id) {
        return service.changeStatus(id, LeaveStatus.REJECTED);
    }

    @GetMapping("/{id}/details")
    public LeaveDetailsDto details (@PathVariable Long id){
        return aggregationService.getDetails(id);
    }
    @GetMapping("/details")
    public List<LeaveDetailsDto> listDetails(@RequestParam(required = false) LeaveStatus status){
        return aggregationService.listDetails(status);
    }
}
