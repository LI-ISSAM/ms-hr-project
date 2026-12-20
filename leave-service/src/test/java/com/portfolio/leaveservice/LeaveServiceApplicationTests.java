package com.portfolio.leaveservice;

import com.portfolio.leaveservice.entity.LeaveRequest;
import com.portfolio.leaveservice.entity.LeaveType;
import com.portfolio.leaveservice.service.LeaveService;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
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
    void contextLoads() {
    }

}
