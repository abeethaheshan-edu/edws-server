package com.edws.gov.notification;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * The durable queue: publishes the notification to RabbitMQ and lets a listener send it.
 *
 * <p>Why this fixes "the email did not go out": the send now happens off a broker message,
 * so a failed SMTP attempt is retried (see the listener retry settings in
 * {@code application.yaml}) instead of being lost. After the retries are exhausted the
 * message is dead-lettered to {@code edws.notifications.dlq} rather than dropped, so nothing
 * disappears silently and a failed batch can be inspected and replayed.</p>
 *
 * <p>Future-proof by routing key. Everything publishes to one topic exchange with the key
 * {@code notification.<channel>}. A new channel, a new message type or a second consumer
 * (say, one queue per channel, or a separate high-priority queue) is a new binding on the
 * same exchange - no producer changes. Enable with {@code edws.notification.queue=rabbit}.</p>
 */
@Slf4j
@Component
@EnableRabbit
@ConditionalOnProperty(name = "edws.notification.queue", havingValue = "rabbit")
public class RabbitNotificationQueue implements NotificationQueue {

    public static final String EXCHANGE = "edws.notifications";
    public static final String QUEUE = "edws.notifications.q";
    public static final String DEAD_LETTER_EXCHANGE = "edws.notifications.dlx";
    public static final String DEAD_LETTER_QUEUE = "edws.notifications.dlq";
    public static final String ROUTING_PREFIX = "notification.";

    private final RabbitTemplate rabbitTemplate;
    private final NotificationDeliverer deliverer;

    public RabbitNotificationQueue(RabbitTemplate rabbitTemplate, @Lazy NotificationDeliverer deliverer) {
        this.rabbitTemplate = rabbitTemplate;
        this.deliverer = deliverer;
    }

    @Bean
    public TopicExchange notificationsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public Queue notificationsQueue() {
        return QueueBuilder.durable(QUEUE)
                .withArgument("x-dead-letter-exchange", DEAD_LETTER_EXCHANGE)
                .build();
    }

    @Bean
    public Binding notificationsBinding() {
        return BindingBuilder.bind(notificationsQueue()).to(notificationsExchange()).with(ROUTING_PREFIX + "#");
    }

    @Bean
    public FanoutExchange notificationsDeadLetterExchange() {
        return new FanoutExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    public Queue notificationsDeadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    public Binding notificationsDeadLetterBinding() {
        return BindingBuilder.bind(notificationsDeadLetterQueue()).to(notificationsDeadLetterExchange());
    }

    @Async
    @Override
    public void enqueue(NotificationRequest request) {
        String channel = request.getChannel() == null ? "unknown" : request.getChannel().name().toLowerCase();
        try {
            rabbitTemplate.convertAndSend(EXCHANGE, ROUTING_PREFIX + channel, request);
        } catch (Exception ex) {
            log.warn("RabbitMQ unavailable ({}) - delivering '{}' in-process instead",
                    ex.getMessage(), request.getTemplate());
            deliverer.deliver(request);
        }
    }

    @RabbitListener(queues = QUEUE)
    public void receive(NotificationRequest request) {
        deliverer.deliver(request);
    }
}
