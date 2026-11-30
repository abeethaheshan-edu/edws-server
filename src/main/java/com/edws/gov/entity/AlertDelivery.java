package com.edws.gov.entity;

import com.edws.gov.enums.DeliveryStatus;
import com.edws.gov.enums.RecipientType;
import com.edws.gov.notification.NotificationChannel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "alert_deliveries")
@CompoundIndex(name = "alert_channel_address_idx", def = "{'alertId': 1, 'channel': 1, 'address': 1}")
public class AlertDelivery {

    @Id
    private String id;

    @Indexed
    private String alertId;

    private RecipientType recipientType;

    @Indexed
    private String userId;

    private String recipientName;
    private NotificationChannel channel;
    private String address;

    @Indexed
    private DeliveryStatus status;

    private int attempts;
    private String lastError;
    private Instant queuedAt;
    private Instant lastAttemptAt;
    private Instant sentAt;
}
