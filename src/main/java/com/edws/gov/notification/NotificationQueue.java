package com.edws.gov.notification;

/**
 * Where a notification waits between being asked for and being sent.
 *
 * <p>Two implementations: an in-process queue that hands the message straight to a
 * background thread, and a RabbitMQ queue that persists it and retries on failure. The
 * caller never knows which one is wired in, so a message type is added by rendering and
 * enqueueing - never by touching the transport.</p>
 */
public interface NotificationQueue {

    void enqueue(NotificationRequest request);
}
