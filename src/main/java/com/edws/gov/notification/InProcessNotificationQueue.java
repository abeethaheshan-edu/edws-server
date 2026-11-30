package com.edws.gov.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * The default queue: hands the message to a background thread and returns. No broker, no
 * persistence, no retry - if the send fails the message is gone. Fine for development and
 * for deployments that have not stood up RabbitMQ yet.
 *
 * <p>Switch to the durable queue by setting {@code edws.notification.queue=rabbit}.</p>
 */
@Component
@ConditionalOnProperty(name = "edws.notification.queue", havingValue = "memory", matchIfMissing = true)
@RequiredArgsConstructor
public class InProcessNotificationQueue implements NotificationQueue {

    private final NotificationDeliverer deliverer;

    @Async
    @Override
    public void enqueue(NotificationRequest request) {
        deliverer.deliver(request);
    }
}
