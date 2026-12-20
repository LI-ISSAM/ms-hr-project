package com.portfolio.notificationservice.messaging.journal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "approval_notice")
public class ApprovalNotice {
    @Id
    private Long leaveId;
}
