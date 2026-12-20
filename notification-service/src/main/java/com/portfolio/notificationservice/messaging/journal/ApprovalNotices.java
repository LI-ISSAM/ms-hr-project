package com.portfolio.notificationservice.messaging.journal;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface ApprovalNotices extends Repository<ApprovalNotice, Long> {
    @Modifying
    @Query(value = "insert into approval_notice(leave_id) values (:leaveId) on conflict do nothing", nativeQuery = true)
    int register(long leaveId);
}
