package com.portfolio.leaveservice.service;

import com.portfolio.leaveservice.dto.CreationResult;
import com.portfolio.leaveservice.dto.LeaveUpdateRequest;
import com.portfolio.leaveservice.entity.LeaveRequest;
import com.portfolio.leaveservice.entity.LeaveStatus;
import com.portfolio.leaveservice.entity.LeaveType;
import com.portfolio.leaveservice.repository.LeaveRequestRepository;
import com.portfolio.leaveservice.query.LeaveViewInitializer;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.portfolio.contratevent.LeaveEvent;
import com.portfolio.contratevent.Topics;
import com.portfolio.sagamessaging.SagaOutbox;
import com.portfolio.sagamessaging.journal.ProcessedEvents;
import com.portfolio.leaveservice.entity.SagaPhase;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.dao.DataIntegrityViolationException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class LeaveService {

    private final LeaveRequestRepository repo;
    private final SagaOutbox outbox;
    private final ProcessedEvents inbox;
    private final TransactionTemplate tx;
    private final LeaveViewInitializer views;

    public List<LeaveRequest> findAll() {
        return repo.findAll();
    }

    public LeaveRequest findById(Long id) {
        return repo.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Leave request not found: " + id));
    }

    public List<LeaveRequest> findByEmployee(Long employeeId) {
        return repo.findByEmployeeId(employeeId);
    }

    public List<LeaveRequest> findByStatus(LeaveStatus status) {
        return repo.findByStatus(status);
    }

    public CreationResult<LeaveRequest> create(LeaveRequest req, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key header is required");
        }

        Optional<LeaveRequest> existing = repo.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return new CreationResult<>(existing.get(), false);
        }

        // 2. Validations locales
        if (req.getEmployeeId() == null || req.getStartDate() == null
                || req.getEndDate() == null || req.getType() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "employeeId, startDate, endDate and type are required");
        }
        if (req.getEndDate().isBefore(req.getStartDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "endDate must be >= startDate");
        }

        try {
            return tx.execute(status -> {
                req.setId(null);
                req.setStatus(LeaveStatus.PENDING);
                req.setSagaPhase(SagaPhase.VALIDATING);
                req.setIdempotencyKey(idempotencyKey);
                repo.saveAndFlush(req);
                views.initialize(req);
                publish(req, Topics.REQUESTED, null);
                return new CreationResult<>(req, true);
            });
        } catch (DataIntegrityViolationException ex) {
            // A concurrent POST may have committed the same key.
            return repo.findByIdempotencyKey(idempotencyKey)
                    .map(row -> new CreationResult<>(row, false)).orElseThrow(() -> ex);
        }
    }

    private LeaveRequest locked(Long id) {
        return repo.lockById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Leave request not found: " + id));
    }

    private void publish(LeaveRequest row, String topic, String reason) {
        var snapshot = new LeaveEvent.Snapshot(row.getId(), row.getEmployeeId(), row.getStartDate(),
                row.getEndDate(), row.getType().name(), row.getEmployeeEmail(), row.getReason(),
                null, null, null);
        var event = LeaveEvent.create(row.getIdempotencyKey(), row.getLastEventId(), snapshot, reason);
        row.setLastEventId(event.eventId());
        outbox.enqueue(topic, event);
    }

    @KafkaListener(topics = Topics.RESERVED, groupId = "leave-decisions-v8")
    @Transactional
    public void ready(LeaveEvent event) {
        if (!inbox.firstDelivery(event.eventId())) return;
        LeaveRequest row = locked(event.leave().id());
        if (row.getSagaPhase() != SagaPhase.VALIDATING) return;
        row.setEmployeeEmail(event.leave().email());
        row.setLastEventId(event.eventId());
        row.setSagaPhase(SagaPhase.READY_FOR_DECISION);
    }

    @KafkaListener(topics = {Topics.INVALID, Topics.INSUFFICIENT}, groupId = "leave-decisions-v8")
    @Transactional
    public void refused(LeaveEvent event) {
        if (!inbox.firstDelivery(event.eventId())) return;
        LeaveRequest row = locked(event.leave().id());
        if (row.getSagaPhase() != SagaPhase.VALIDATING) return;
        row.setLastEventId(event.eventId());
        row.setEmployeeEmail(event.leave().email());
        finish(row, LeaveStatus.REJECTED, event.reason());
    }

    @Transactional
    public LeaveRequest changeStatus(Long id, LeaveStatus decision) {
        LeaveRequest row = locked(id);
        if (row.getStatus() != LeaveStatus.PENDING || row.getSagaPhase() == SagaPhase.VALIDATING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Request is not ready for a decision");
        }
        if (row.getSagaPhase() == null) {
            row.setStatus(decision);
            views.initialize(row);
            return row;
        }
        finish(row, decision, decision == LeaveStatus.REJECTED ? "Refus du responsable" : null);
        return row;
    }

    private void finish(LeaveRequest row, LeaveStatus decision, String reason) {
        row.setStatus(decision);
        row.setDecisionReason(reason);
        row.setSagaPhase(SagaPhase.COMPLETED);
        publish(row, decision == LeaveStatus.APPROVED ? Topics.APPROVED : Topics.REJECTED, reason);
    }

    public long countUnpaidDays(Long employeeId , int month, int year){
        if(month < 1 || month > 12){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"month must be 1...12");
        }

        YearMonth ym = YearMonth.of(year,month);
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();

        return repo.findByEmployeeIdAndTypeAndStatus(employeeId, LeaveType.UNPAID, LeaveStatus.APPROVED)
                .stream()
                .mapToLong(l -> {
                    LocalDate from = l.getStartDate().isAfter(monthStart) ? l.getStartDate() : monthStart;
                    LocalDate to = l.getEndDate().isBefore(monthEnd) ? l.getEndDate() : monthEnd;
                    return from.isAfter(to) ? 0 : ChronoUnit.DAYS.between(from, to) + 1;
                })
                .sum();
    }


    @Transactional
    public LeaveRequest update(Long id, LeaveUpdateRequest req) {
        LeaveRequest leave = locked(id);                                   // 404 si inconnu

        if (leave.getSagaPhase() != null || leave.getStatus() != LeaveStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only a legacy pending request can be edited; reject and submit a new request");
        }
        if (req.startDate() == null || req.endDate() == null || req.type() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "startDate, endDate and type are required");
        }
        if (req.endDate().isBefore(req.startDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "endDate must be >= startDate");
        }

        leave.setStartDate(req.startDate());
        leave.setEndDate(req.endDate());
        leave.setType(req.type());
        leave.setReason(req.reason());
        views.initialize(leave);
        return repo.save(leave);
    }

    @Transactional
    public void delete(Long id) {
        LeaveRequest leave = locked(id);                                   // 404 si inconnu
        if (leave.getSagaPhase() != null || leave.getStatus() != LeaveStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Use the reject endpoint for a saga request");
        }
        views.deleteLegacy(id);
        repo.delete(leave);
    }
}
