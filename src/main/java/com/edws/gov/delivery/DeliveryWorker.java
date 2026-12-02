package com.edws.gov.delivery;

import com.edws.gov.config.NotificationProperties;
import com.edws.gov.entity.AlertDelivery;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.enums.DeliveryStatus;
import com.edws.gov.enums.RecipientType;
import com.edws.gov.notification.NotificationChannel;
import com.edws.gov.notification.NotificationRecipient;
import com.edws.gov.notification.NotificationRequest;
import com.edws.gov.notification.NotificationService;
import com.edws.gov.repo.AlertDeliveryRepository;
import com.edws.gov.repo.DisasterAlertRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class DeliveryWorker {

    public static final int MAX_ATTEMPTS = 3;

    private static final Logger log = LoggerFactory.getLogger(DeliveryWorker.class);
    private static final int MAX_ERROR_LENGTH = 300;

    private final AlertDeliveryRepository deliveryRepository;
    private final DisasterAlertRepository alertRepository;
    private final NotificationService notificationService;
    private final NotificationProperties notificationProperties;

    public DeliveryWorker(AlertDeliveryRepository deliveryRepository,
                          DisasterAlertRepository alertRepository,
                          NotificationService notificationService,
                          NotificationProperties notificationProperties) {
        this.deliveryRepository = deliveryRepository;
        this.alertRepository = alertRepository;
        this.notificationService = notificationService;
        this.notificationProperties = notificationProperties;
    }

    public void deliver(String deliveryId) {
        AlertDelivery delivery = deliveryRepository.findById(deliveryId).orElse(null);
        if (delivery == null || delivery.getStatus() == DeliveryStatus.SENT
                || delivery.getStatus() == DeliveryStatus.SKIPPED) {
            return;
        }
        DisasterAlert alert = alertRepository.findById(delivery.getAlertId()).orElse(null);
        if (alert == null) {
            finish(delivery, DeliveryStatus.FAILED, "The alert no longer exists");
            return;
        }
        if (!isProviderEnabled(delivery.getChannel())) {
            finish(delivery, DeliveryStatus.SKIPPED, delivery.getChannel() + " provider is not configured");
            return;
        }

        delivery.setAttempts(delivery.getAttempts() + 1);
        delivery.setLastAttemptAt(Instant.now());
        try {
            notificationService.sendNow(requestFor(delivery, alert));
            delivery.setSentAt(Instant.now());
            finish(delivery, DeliveryStatus.SENT, null);
        } catch (RuntimeException failure) {
            log.warn("Delivery {} failed on attempt {}: {}", deliveryId, delivery.getAttempts(), failure.getMessage());
            finish(delivery, DeliveryStatus.FAILED, failure.getMessage());
        }
    }

    private NotificationRequest requestFor(AlertDelivery delivery, DisasterAlert alert) {
        NotificationChannel channel = delivery.getChannel();
        NotificationRecipient recipient = NotificationRecipient.builder()
                .userId(delivery.getUserId())
                .name(delivery.getRecipientName())
                .email(channel == NotificationChannel.EMAIL ? delivery.getAddress() : null)
                .phone(channel == NotificationChannel.SMS ? delivery.getAddress() : null)
                .deviceToken(channel == NotificationChannel.PUSH ? delivery.getAddress() : null)
                .build();
        return NotificationRequest.builder()
                .template(templateFor(delivery.getRecipientType()))
                .channel(channel)
                .subject("DMC alert: " + alert.getTitle())
                .recipient(recipient)
                .content(AlertMessage.of(alert))
                .data(channel == NotificationChannel.PUSH ? pushDataOf(alert) : null)
                .build();
    }

    private Map<String, String> pushDataOf(DisasterAlert alert) {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("alertId", alert.getId());
        data.put("type", alert.getType() == null ? "" : alert.getType().name());
        data.put("severity", alert.getSeverity() == null ? "" : alert.getSeverity().name());
        data.put("islandWide", String.valueOf(alert.isIslandWide()));
        data.put("route", "/alerts/" + alert.getId());
        return data;
    }

    private String templateFor(RecipientType recipientType) {
        return recipientType == RecipientType.THIRD_PARTY ? "alert-third-party" : "alert";
    }

    private boolean isProviderEnabled(NotificationChannel channel) {
        return switch (channel) {
            case EMAIL -> notificationProperties.email().enabled();
            case SMS -> notificationProperties.sms().enabled();
            case PUSH -> notificationProperties.push().enabled();
        };
    }

    private void finish(AlertDelivery delivery, DeliveryStatus status, String error) {
        delivery.setStatus(status);
        delivery.setLastError(error == null ? null
                : error.substring(0, Math.min(error.length(), MAX_ERROR_LENGTH)));
        deliveryRepository.save(delivery);
    }
}
