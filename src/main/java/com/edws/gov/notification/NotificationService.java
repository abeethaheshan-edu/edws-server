package com.edws.gov.notification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * The entry point callers use. Hands the message to the configured queue, which decides how
 * it travels (a background thread by default, RabbitMQ when enabled).
 *
 * <p><b>Call {@link #send} after your transaction commits.</b> Sending is not transactional
 * and no rollback recalls an email - publish a domain event and consume it with
 * {@code @TransactionalEventListener(phase = AFTER_COMMIT)} rather than calling this from
 * inside a {@code @Transactional} method.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationQueue queue;
    private final NotificationDeliverer deliverer;

    /** Queue and return. Delivery, retry and failure handling belong to the queue. */
    public void send(NotificationRequest request) {
        queue.enqueue(request);
    }

    /** Send on the calling thread and surface any failure. Rare; prefer {@link #send}. */
    public void sendNow(NotificationRequest request) {
        deliverer.deliverNow(request);
    }
}
