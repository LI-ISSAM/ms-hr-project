package com.portfolio.leaveservice.query;

import com.portfolio.contratevent.LeaveEvent;
import com.portfolio.contratevent.Topics;
import com.portfolio.leaveservice.entity.LeaveStatus;
import com.portfolio.leaveservice.entity.LeaveType;
import com.portfolio.leaveservice.entity.SagaPhase;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class LeaveProjection {
    private final LeaveViewRepository views;
    private final JdbcTemplate db;

    @KafkaListener(groupId = "leave-view-v82", topics = {
            Topics.VALIDATED, Topics.INVALID, Topics.RESERVED,
            Topics.INSUFFICIENT, Topics.APPROVED, Topics.REJECTED
    })
    @Transactional
    public void project(LeaveEvent event, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        var snapshot = event.leave();
        // Serialize competing topics even when replay creates the first row for this id.
        db.queryForList("select pg_advisory_xact_lock(?)", snapshot.id());
        var view = views.findById(snapshot.id()).orElseGet(LeaveView::new);
        if (view.getId() != null && !event.correlationId().equals(view.getIdempotencyKey())) return;

        // Topics can arrive out of order. A late snapshot may fill missing profile data only.
        if (view.getEmployeeName() == null && snapshot.employeeName() != null) {
            view.setEmployeeName(snapshot.employeeName());
            view.setEmployeePosition(snapshot.position());
            view.setDepartmentName(snapshot.department());
            view.setEmployeeEmail(snapshot.email());
            view.setEmployeeStatus("OK");
        }
        int rank = switch (topic) {
            case Topics.VALIDATED -> 1;
            case Topics.RESERVED -> 2;
            case Topics.INVALID, Topics.INSUFFICIENT, Topics.REJECTED, Topics.APPROVED -> 3;
            default -> throw new IllegalArgumentException("Unexpected topic " + topic);
        };
        if (view.getProgress() >= rank) {
            if (Topics.INVALID.equals(topic) && view.getEmployeeName() == null) view.setEmployeeStatus("NOT_FOUND");
            return;
        }

        view.setId(snapshot.id());
        view.setEmployeeId(snapshot.employeeId());
        view.setStartDate(snapshot.startDate());
        view.setEndDate(snapshot.endDate());
        view.setIdempotencyKey(event.correlationId());
        view.setType(LeaveType.valueOf(snapshot.type()));
        if (snapshot.requestReason() != null) view.setReason(snapshot.requestReason());
        if (snapshot.email() != null) view.setEmployeeEmail(snapshot.email());
        if (view.getEmployeeName() == null) {
            view.setEmployeeStatus(snapshot.email() == null ? "NOT_FOUND" : "UNAVAILABLE");
        }
        view.setProgress(rank);
        if (rank == 3) {
            view.setStatus(Topics.APPROVED.equals(topic) ? LeaveStatus.APPROVED : LeaveStatus.REJECTED);
            view.setSagaPhase(SagaPhase.COMPLETED);
            view.setDecisionReason(event.reason());
        } else {
            view.setStatus(LeaveStatus.PENDING);
            view.setSagaPhase(Topics.RESERVED.equals(topic) ? SagaPhase.READY_FOR_DECISION : SagaPhase.VALIDATING);
        }
        views.save(view);
    }
}
