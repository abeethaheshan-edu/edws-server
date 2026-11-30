package com.edws.gov.delivery;

import com.edws.gov.config.NotificationProperties;
import com.edws.gov.entity.AlertDelivery;
import com.edws.gov.entity.DeviceToken;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.DeliveryStatus;
import com.edws.gov.enums.RecipientType;
import com.edws.gov.notification.NotificationChannel;
import com.edws.gov.notification.NotificationRequest;
import com.edws.gov.notification.NotificationService;
import com.edws.gov.repo.AlertDeliveryRepository;
import com.edws.gov.repo.DeviceTokenRepository;
import com.edws.gov.repo.DisasterAlertRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AlertDeliveryTest {

    private static final String ALERT_ID = "alert-1";

    @Mock private DisasterAlertRepository alertRepository;
    @Mock private AlertDeliveryRepository deliveryRepository;
    @Mock private DeviceTokenRepository deviceTokenRepository;
    @Mock private RecipientFinder recipientFinder;
    @Mock private DeliveryQueue queue;
    @Mock private NotificationService notificationService;

    private DisasterAlert alert;

    @BeforeEach
    void setUp() {
        alert = DisasterAlert.builder().id(ALERT_ID).referenceCode("DMC/2026/FL/0001")
                .title("Flood warning").status(AlertStatus.APPROVED).description("Move to higher ground").build();
        when(alertRepository.findById(ALERT_ID)).thenReturn(Optional.of(alert));
        when(deliveryRepository.findByAlertId(ALERT_ID)).thenReturn(List.of());
        when(deliveryRepository.saveAll(anyList())).thenAnswer(invocation -> {
            List<AlertDelivery> deliveries = invocation.getArgument(0);
            for (int index = 0; index < deliveries.size(); index++) {
                deliveries.get(index).setId("delivery-" + index);
            }
            return deliveries;
        });
        when(deliveryRepository.save(any(AlertDelivery.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(deviceTokenRepository.findByUserIdIn(anyCollection())).thenReturn(List.of());
    }

    @Test
    @DisplayName("a citizen gets an SMS and a push to each registered device")
    void citizenGetsSmsAndPush() {
        DeviceToken phone = new DeviceToken();
        phone.setUserId("citizen-1");
        phone.setToken("fcm-token-1");
        when(deviceTokenRepository.findByUserIdIn(anyCollection())).thenReturn(List.of(phone));
        when(recipientFinder.recipientsOf(alert)).thenReturn(List.of(
                new Recipient(RecipientType.CITIZEN, "citizen-1", "Nimal Silva", "0771234567", null)));

        int queued = planner().planAndQueue(ALERT_ID);

        assertEquals(2, queued);
        List<AlertDelivery> planned = plannedDeliveries();
        assertEquals(List.of(NotificationChannel.SMS, NotificationChannel.PUSH),
                planned.stream().map(AlertDelivery::getChannel).toList());
        assertTrue(planned.stream().allMatch(delivery -> delivery.getStatus() == DeliveryStatus.QUEUED));
        verify(queue, times(2)).enqueue(any());
    }

    @Test
    @DisplayName("the same phone number is messaged once even when it belongs to two recipients")
    void duplicateAddressesAreSentOnce() {
        when(recipientFinder.recipientsOf(alert)).thenReturn(List.of(
                new Recipient(RecipientType.CITIZEN, "citizen-1", "Nimal Silva", "0771234567", null),
                new Recipient(RecipientType.CITIZEN, null, "Kamala Silva", "0771234567", null)));

        assertEquals(1, planner().planAndQueue(ALERT_ID));
    }

    @Test
    @DisplayName("planning again does not message people who are already planned")
    void planningIsRepeatable() {
        when(deliveryRepository.findByAlertId(ALERT_ID)).thenReturn(List.of(AlertDelivery.builder()
                .alertId(ALERT_ID).channel(NotificationChannel.SMS).address("0771234567")
                .status(DeliveryStatus.SENT).build()));
        when(recipientFinder.recipientsOf(alert)).thenReturn(List.of(
                new Recipient(RecipientType.CITIZEN, "citizen-1", "Nimal Silva", "0771234567", null)));

        assertEquals(0, planner().planAndQueue(ALERT_ID));
        verify(queue, never()).enqueue(any());
    }

    @Test
    @DisplayName("officers and third parties are emailed, and a third party without email gets an SMS")
    void officersAndThirdParties() {
        when(recipientFinder.recipientsOf(alert)).thenReturn(List.of(
                new Recipient(RecipientType.OFFICER, "gn-1", "GN Officer", "0711111111", "gn@gov.lk"),
                new Recipient(RecipientType.THIRD_PARTY, null, "Kalutara Police", "0342222222", null)));

        planner().planAndQueue(ALERT_ID);

        List<AlertDelivery> planned = plannedDeliveries();
        assertEquals(NotificationChannel.EMAIL, planned.get(0).getChannel());
        assertEquals("gn@gov.lk", planned.get(0).getAddress());
        assertEquals(NotificationChannel.SMS, planned.get(1).getChannel());
        assertEquals(RecipientType.THIRD_PARTY, planned.get(1).getRecipientType());
    }

    @Test
    @DisplayName("a successful send is recorded as SENT with the time")
    void successIsRecorded() {
        AlertDelivery delivery = queuedSms();

        worker(true).deliver(delivery.getId());

        assertEquals(DeliveryStatus.SENT, delivery.getStatus());
        assertEquals(1, delivery.getAttempts());
        assertTrue(delivery.getSentAt() != null);
        ArgumentCaptor<NotificationRequest> request = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(notificationService).sendNow(request.capture());
        assertEquals("alert", request.getValue().getTemplate());
    }

    @Test
    @DisplayName("a provider failure is recorded and the delivery stays available for retry")
    void failureIsRecordedNotLost() {
        AlertDelivery delivery = queuedSms();
        doThrow(new IllegalStateException("Twilio is unreachable")).when(notificationService).sendNow(any());

        worker(true).deliver(delivery.getId());

        assertEquals(DeliveryStatus.FAILED, delivery.getStatus());
        assertEquals(1, delivery.getAttempts());
        assertEquals("Twilio is unreachable", delivery.getLastError());
    }

    @Test
    @DisplayName("when the SMS provider is not configured the delivery is marked SKIPPED, not SENT")
    void disabledProviderIsNotReportedAsSent() {
        AlertDelivery delivery = queuedSms();

        worker(false).deliver(delivery.getId());

        assertEquals(DeliveryStatus.SKIPPED, delivery.getStatus());
        verify(notificationService, never()).sendNow(any());
    }

    @Test
    @DisplayName("a delivery that was already sent is not sent twice")
    void sentDeliveryIsNotRepeated() {
        AlertDelivery delivery = queuedSms();
        delivery.setStatus(DeliveryStatus.SENT);

        worker(true).deliver(delivery.getId());

        verify(notificationService, never()).sendNow(any());
    }

    private AlertDeliveryPlanner planner() {
        return new AlertDeliveryPlanner(alertRepository, deliveryRepository, deviceTokenRepository, recipientFinder, queue);
    }

    private DeliveryWorker worker(boolean smsEnabled) {
        NotificationProperties properties = new NotificationProperties(
                new NotificationProperties.Email(true, "no-reply@edws.gov.lk", null),
                new NotificationProperties.Sms(smsEnabled, "sid", "token", "+94110000000", "+94"),
                new NotificationProperties.Push(false, null));
        return new DeliveryWorker(deliveryRepository, alertRepository, notificationService, properties);
    }

    private AlertDelivery queuedSms() {
        AlertDelivery delivery = AlertDelivery.builder().id("delivery-1").alertId(ALERT_ID)
                .recipientType(RecipientType.CITIZEN).channel(NotificationChannel.SMS).address("0771234567")
                .status(DeliveryStatus.QUEUED).build();
        when(deliveryRepository.findById("delivery-1")).thenReturn(Optional.of(delivery));
        return delivery;
    }

    private List<AlertDelivery> plannedDeliveries() {
        ArgumentCaptor<List<AlertDelivery>> planned = ArgumentCaptor.captor();
        verify(deliveryRepository).saveAll(planned.capture());
        return planned.getValue();
    }
}
