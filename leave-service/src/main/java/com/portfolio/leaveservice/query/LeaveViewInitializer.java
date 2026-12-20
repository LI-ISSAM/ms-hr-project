package com.portfolio.leaveservice.query;

import com.portfolio.leaveservice.entity.LeaveRequest;
import com.portfolio.leaveservice.entity.LeaveStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class LeaveViewInitializer implements InitializingBean {
    private final LeaveViewRepository views;
    private final JdbcTemplate db;

    @Override
    public void afterPropertiesSet() {
        // Bootstrap pre-CQRS requests only. Never overwrite a projection on restart.
        db.execute("""
            insert into leave_view (id, employee_id, start_date, end_date, idempotency_key, reason,
                decision_reason, type, status, saga_phase, employee_email, employee_status, progress)
            select id, employee_id, start_date, end_date, idempotency_key, reason,
                decision_reason, type, status, saga_phase, employee_email, 'UNAVAILABLE',
                case when status <> 'PENDING' then 3 when saga_phase='READY_FOR_DECISION' then 2 else 0 end
            from leave_requests r where not exists (select 1 from leave_view v where v.id=r.id)
            on conflict (id) do nothing
            """);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void initialize(LeaveRequest row) {
        LeaveView view = new LeaveView();
        view.setId(row.getId());
        view.setEmployeeId(row.getEmployeeId());
        view.setStartDate(row.getStartDate());
        view.setEndDate(row.getEndDate());
        view.setIdempotencyKey(row.getIdempotencyKey());
        view.setReason(row.getReason());
        view.setDecisionReason(row.getDecisionReason());
        view.setType(row.getType());
        view.setStatus(row.getStatus());
        view.setSagaPhase(row.getSagaPhase());
        view.setEmployeeStatus(row.getSagaPhase() == null ? "UNAVAILABLE" : "PENDING");
        view.setProgress(row.getStatus() == LeaveStatus.PENDING ? 0 : 3);
        views.saveAndFlush(view);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteLegacy(Long id) {
        views.deleteById(id);
    }
}
