package com.portfolio.notificationservice.service;

import com.portfolio.notificationservice.dto.NotificationEmailDto;
import com.portfolio.contratevent.LeaveEvent;
import com.portfolio.notificationservice.messaging.journal.ApprovalNotices;
import com.portfolio.sagamessaging.journal.ProcessedEvents;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {

    private final JavaMailSender mailSender;

    private final ProcessedEvents inbox;
    private final ApprovalNotices notices;

    public NotificationService(JavaMailSender mailSender, ProcessedEvents inbox, ApprovalNotices notices) {
        this.mailSender = mailSender;
        this.inbox = inbox;
        this.notices = notices;
    }

    @Transactional
    public void notifyApproval(LeaveEvent event) {
        if (!inbox.firstDelivery(event.eventId())) return;
        var leave = event.leave();
        if (notices.register(leave.id()) == 0) return;
        envoyerEmail(new NotificationEmailDto(leave.email(),
                "Congé approuvé n° " + leave.id(),
                "Votre congé du " + leave.startDate() + " au " + leave.endDate() + " a été approuvé."));
    }

    public void envoyerEmail(NotificationEmailDto dto) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom("noreply@hr.com");
        message.setTo(dto.destinataire());
        message.setSubject(dto.objet());
        message.setText(dto.contenu());
        mailSender.send(message);
    }
}
