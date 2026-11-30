package com.edws.gov.delivery;

import com.edws.gov.entity.AlertDelivery;
import com.edws.gov.entity.DeviceToken;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.enums.DeliveryStatus;
import com.edws.gov.enums.RecipientType;
import com.edws.gov.notification.NotificationChannel;
import com.edws.gov.repo.AlertDeliveryRepository;
import com.edws.gov.repo.DeviceTokenRepository;
import com.edws.gov.repo.DisasterAlertRepository;
import com.edws.gov.workflow.AlertReleasedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class AlertDeliveryPlanner {

    private static final Logger log = LoggerFactory.getLogger(AlertDeliveryPlanner.class);

    private final DisasterAlertRepository alertRepository;
    private final AlertDeliveryRepository deliveryRepository;
    private final DeviceTokenRepository deviceTokenRepository;
    private final RecipientFinder recipientFinder;
    private final DeliveryQueue queue;

    public AlertDeliveryPlanner(DisasterAlertRepository alertRepository,
                                AlertDeliveryRepository deliveryRepository,
                                DeviceTokenRepository deviceTokenRepository,
                                RecipientFinder recipientFinder,
                                DeliveryQueue queue) {
        this.alertRepository = alertRepository;
        this.deliveryRepository = deliveryRepository;
        this.deviceTokenRepository = deviceTokenRepository;
        this.recipientFinder = recipientFinder;
        this.queue = queue;
    }

    @Async
    @EventListener
    public void onAlertReleased(AlertReleasedEvent event) {
        try {
            int queued = planAndQueue(event.alertId());
            log.info("Queued {} deliveries for alert {}", queued, event.alertId());
        } catch (RuntimeException failure) {
            log.error("Could not plan deliveries for alert {}: {}", event.alertId(), failure.getMessage());
        }
    }

    public int planAndQueue(String alertId) {
        DisasterAlert alert = alertRepository.findById(alertId).orElseThrow();
        List<Recipient> recipients = recipientFinder.recipientsOf(alert);
        Map<String, List<DeviceToken>> devicesByUser = devicesOf(recipients);

        Set<String> alreadyPlanned = deliveryRepository.findByAlertId(alertId).stream()
                .map(this::keyOf)
                .collect(Collectors.toCollection(HashSet::new));

        List<AlertDelivery> planned = new ArrayList<>();
        for (Recipient recipient : recipients) {
            for (AlertDelivery delivery : deliveriesFor(alertId, recipient, devicesByUser)) {
                if (alreadyPlanned.add(keyOf(delivery))) {
                    planned.add(delivery);
                }
            }
        }
        List<AlertDelivery> saved = deliveryRepository.saveAll(planned);
        saved.forEach(delivery -> queue.enqueue(delivery.getId()));
        return saved.size();
    }

    private List<AlertDelivery> deliveriesFor(String alertId, Recipient recipient,
                                              Map<String, List<DeviceToken>> devicesByUser) {
        List<AlertDelivery> deliveries = new ArrayList<>();
        boolean citizen = recipient.type() == RecipientType.CITIZEN;
        if (hasText(recipient.email()) && !citizen) {
            deliveries.add(delivery(alertId, recipient, NotificationChannel.EMAIL, recipient.email()));
        }
        boolean smsIsTheMainChannel = citizen || !hasText(recipient.email());
        if (hasText(recipient.phone()) && smsIsTheMainChannel) {
            deliveries.add(delivery(alertId, recipient, NotificationChannel.SMS, recipient.phone()));
        }
        for (DeviceToken device : devicesByUser.getOrDefault(recipient.userId(), List.of())) {
            deliveries.add(delivery(alertId, recipient, NotificationChannel.PUSH, device.getToken()));
        }
        return deliveries;
    }

    private AlertDelivery delivery(String alertId, Recipient recipient, NotificationChannel channel, String address) {
        return AlertDelivery.builder()
                .alertId(alertId)
                .recipientType(recipient.type())
                .userId(recipient.userId())
                .recipientName(recipient.name())
                .channel(channel)
                .address(address.trim())
                .status(DeliveryStatus.QUEUED)
                .queuedAt(Instant.now())
                .build();
    }

    private Map<String, List<DeviceToken>> devicesOf(List<Recipient> recipients) {
        Set<String> userIds = recipients.stream()
                .map(Recipient::userId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return deviceTokenRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.groupingBy(DeviceToken::getUserId));
    }

    private String keyOf(AlertDelivery delivery) {
        return delivery.getChannel() + "|" + delivery.getAddress();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
