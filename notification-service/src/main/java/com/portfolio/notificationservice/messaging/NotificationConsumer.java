package com.portfolio.notificationservice.messaging;

import com.portfolio.contratevent.LeaveEvent;
import com.portfolio.contratevent.Topics;
import com.portfolio.notificationservice.dto.NotificationEmailDto;
import com.portfolio.notificationservice.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NotificationConsumer {
    private final NotificationService notifications;

    @KafkaListener(topics = Topics.APPROVED, groupId = "leave-mail-v8", properties = {
        "spring.json.value.default.type=com.portfolio.contratevent.LeaveEvent",
        "spring.json.use.type.headers=false",
        "spring.json.trusted.packages=com.portfolio.contratevent"
    })
    public void approved(LeaveEvent event) {
        var leave = event.leave();
        notifications.envoyerEmail(new NotificationEmailDto(leave.email(),
                "Congé approuvé n° " + leave.id(),
                "Votre congé du " + leave.startDate() + " au " + leave.endDate() + " a été approuvé."));
    }
}
