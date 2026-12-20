package com.portfolio.employeeservice.saga;

import com.portfolio.contratevent.LeaveEvent;
import com.portfolio.contratevent.Topics;
import com.portfolio.employeeservice.repository.EmployeeRepository;
import com.portfolio.sagamessaging.SagaOutbox;
import com.portfolio.sagamessaging.journal.ProcessedEvents;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LeaveBalance {
    private final EmployeeRepository employees;
    private final JdbcTemplate db;
    private final SagaOutbox outbox;
    private final ProcessedEvents inbox;
    private final int allowance;

    public LeaveBalance(EmployeeRepository employees, JdbcTemplate db, SagaOutbox outbox, ProcessedEvents inbox,
                        @Value("${saga.annual-days:25}") int allowance) {
        this.employees = employees;
        this.db = db;
        this.outbox = outbox;
        this.allowance = allowance;
        this.inbox = inbox;
        db.execute("""
            create table if not exists leave_reservation (
                leave_id bigint primary key, employee_id bigint not null, leave_year integer not null,
                days integer not null, released boolean not null default false)
            """);
    }

    @KafkaListener(topics = Topics.REQUESTED, groupId = "employee-leave-v8")
    @Transactional
    public void validate(LeaveEvent event) {
        if (!inbox.firstDelivery(event.eventId())) return;
        var employee = employees.findById(event.leave().employeeId());
        if (employee.isEmpty()) {
            outbox.enqueue(Topics.INVALID, event.next(event.leave(), "Employé inconnu"));
        } else {
            var person = employee.get();
            var department = person.getDepartment();
            var enriched = event.leave().withEmployee(person.getEmail(),
                    person.getFirstName() + " " + person.getLastName(), person.getPosition(),
                    department == null ? null : department.getName());
            outbox.enqueue(Topics.VALIDATED, event.next(enriched, null));
        }
    }

    public int remaining(long employeeId, int year) {
        return allowance - db.queryForObject("""
            select coalesce(sum(days), 0) from leave_reservation
            where employee_id = ? and leave_year = ? and released = false
            """, Integer.class, employeeId, year);
    }

    @KafkaListener(topics = Topics.VALIDATED, groupId = "employee-leave-v8")
    @Transactional
    public void reserve(LeaveEvent event) {
        if (!inbox.firstDelivery(event.eventId())) return;
        var leave = event.leave();
        int year = leave.startDate().getYear();
        boolean annual = "ANNUAL".equals(leave.type());
        long days = annual ? ChronoUnit.DAYS.between(leave.startDate(), leave.endDate()) + 1 : 0;
        // Serialize competing reservations for the same employee across partitions and instances.
        db.queryForList("select pg_advisory_xact_lock(?)", leave.employeeId());
        if (annual && year != leave.endDate().getYear()) {
            outbox.enqueue(Topics.INSUFFICIENT, event.next(leave, "Fractionner le congé annuel par année"));
        } else if (days > remaining(leave.employeeId(), year)) {
            outbox.enqueue(Topics.INSUFFICIENT, event.next(leave, "Solde annuel insuffisant"));
        } else {
            db.update("""
                insert into leave_reservation(leave_id, employee_id, leave_year, days)
                values (?, ?, ?, ?) on conflict (leave_id) do nothing
                """, leave.id(), leave.employeeId(), year, (int) days);
            outbox.enqueue(Topics.RESERVED, event.next(leave, null));
        }
    }

    @KafkaListener(topics = Topics.REJECTED, groupId = "employee-leave-v8")
    @Transactional
    public void release(LeaveEvent event) {
        if (!inbox.firstDelivery(event.eventId())) return;
        db.update("update leave_reservation set released=true where leave_id=? and not released", event.leave().id());
    }
}
