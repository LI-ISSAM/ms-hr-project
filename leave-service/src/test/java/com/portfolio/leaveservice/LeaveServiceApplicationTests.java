package com.portfolio.leaveservice;

import com.portfolio.leaveservice.entity.LeaveRequest;
import com.portfolio.leaveservice.entity.LeaveType;
import com.portfolio.leaveservice.service.LeaveService;
import java.time.LocalDate;
import java.util.UUID;
import com.portfolio.contratevent.LeaveEvent;
import com.portfolio.contratevent.Topics;
import com.portfolio.leaveservice.entity.LeaveStatus;
import com.portfolio.leaveservice.query.LeaveProjection;
import com.portfolio.leaveservice.query.LeaveQueries;
import com.portfolio.leaveservice.query.LeaveViewRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class LeaveServiceApplicationTests {

    @Test
    void rollbackRemovesBothLeaveAndEvent(@Autowired LeaveService service, @Autowired JdbcTemplate db,
                                         @Autowired TransactionTemplate transactions) {
        String key = UUID.randomUUID().toString();
        var request = new LeaveRequest();
        request.setEmployeeId(1L);
        request.setType(LeaveType.ANNUAL);
        request.setStartDate(LocalDate.of(2027, 3, 1));
        request.setEndDate(request.getStartDate());
        String outboxCount = "select count(*) from outbox_event where payload::jsonb->>'correlationId' = ?";
        transactions.executeWithoutResult(tx -> {
            service.create(request, key);
            assertEquals(1, db.queryForObject(outboxCount, Integer.class, key));
            assertEquals(1, db.queryForObject("select count(*) from leave_view where idempotency_key=?",
                    Integer.class, key));
            tx.setRollbackOnly();
        });
        assertEquals(0, db.queryForObject(outboxCount, Integer.class, key));
        assertEquals(0, db.queryForObject("select count(*) from leave_view where idempotency_key=?",
                Integer.class, key));
        assertEquals(0, db.queryForObject("select count(*) from leave_requests where idempotency_key=?",
                Integer.class, key));
    }

    @Test
    @Transactional
    void rebuildsFromEventsAndIgnoresLateValidation(@Autowired LeaveProjection projection,
                                                   @Autowired LeaveQueries queries,
                                                   @Autowired LeaveViewRepository views) {
        var start = LocalDate.of(2027, 3, 1);
        var data = new LeaveEvent.Snapshot(8123L, 9L, start, start.plusDays(1), "ANNUAL",
                "sara@example.org", "Vacances", "Sara Test", "Dev", "IT");
        var validated = LeaveEvent.create("cqrs-order", null, data, null);
        var reserved = validated.next(data, null);
        var approved = reserved.next(data, null);
        projection.project(validated, Topics.VALIDATED);
        projection.project(reserved, Topics.RESERVED);
        projection.project(approved, Topics.APPROVED);
        var expected = queries.getDetails(data.id());
        assertEquals(LeaveStatus.APPROVED, expected.status());
        assertEquals("IT", expected.employee().department());
        views.deleteById(data.id());
        views.flush();
        projection.project(approved, Topics.APPROVED);
        projection.project(reserved, Topics.RESERVED);
        projection.project(LeaveEvent.create("cqrs-order", null, data, null), Topics.VALIDATED);
        assertEquals(expected, queries.getDetails(data.id()));
    }

    @Test
    void contextLoads() {
    }

}
