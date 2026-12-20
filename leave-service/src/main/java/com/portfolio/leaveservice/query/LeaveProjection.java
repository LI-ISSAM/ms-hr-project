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
        view.setId(snapshot.id());
        view.setEmployeeId(snapshot.employeeId());
        view.setStartDate(snapshot.startDate());
        view.setEndDate(snapshot.endDate());
        view.setIdempotencyKey(event.correlationId());
        view.setType(LeaveType.valueOf(snapshot.type()));
        if (snapshot.requestReason() != null) view.setReason(snapshot.requestReason());
        if (snapshot.email() != null) view.setEmployeeEmail(snapshot.email());
        if (snapshot.employeeName() != null) {
            view.setEmployeeName(snapshot.employeeName());
            view.setEmployeePosition(snapshot.position());
            view.setDepartmentName(snapshot.department());
            view.setEmployeeStatus("OK");
        } else if (view.getEmployeeName() == null) {
            view.setEmployeeStatus(snapshot.email() == null ? "NOT_FOUND" : "UNAVAILABLE");
        }
        switch (topic) {
            case Topics.VALIDATED -> {
                view.setStatus(LeaveStatus.PENDING);
                view.setSagaPhase(SagaPhase.VALIDATING);
                view.setProgress(1);
            }
            case Topics.RESERVED -> {
                view.setStatus(LeaveStatus.PENDING);
                view.setSagaPhase(SagaPhase.READY_FOR_DECISION);
                view.setProgress(2);
            }
            case Topics.INVALID, Topics.INSUFFICIENT, Topics.REJECTED, Topics.APPROVED -> {
                view.setStatus(Topics.APPROVED.equals(topic) ? LeaveStatus.APPROVED : LeaveStatus.REJECTED);
                view.setSagaPhase(SagaPhase.COMPLETED);
                view.setDecisionReason(event.reason());
                view.setProgress(3);
            }
            default -> throw new IllegalArgumentException("Unexpected topic " + topic);
        }
        if (Topics.INVALID.equals(topic)) view.setEmployeeStatus("NOT_FOUND");
        views.save(view);
    }
}
