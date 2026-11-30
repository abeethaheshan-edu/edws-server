package com.edws.gov.delivery;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

@Component
@EnableRabbit
@ConditionalOnProperty(name = "edws.delivery.queue", havingValue = "rabbit")
public class RabbitDeliveryQueue implements DeliveryQueue {

    public static final String QUEUE_NAME = "edws.alert.delivery";

    private final RabbitTemplate rabbitTemplate;
    private final DeliveryWorker worker;

    public RabbitDeliveryQueue(RabbitTemplate rabbitTemplate, @Lazy DeliveryWorker worker) {
        this.rabbitTemplate = rabbitTemplate;
        this.worker = worker;
    }

    @Bean
    public Queue alertDeliveryQueue() {
        return new Queue(QUEUE_NAME, true);
    }

    @Override
    public void enqueue(String deliveryId) {
        rabbitTemplate.convertAndSend(QUEUE_NAME, deliveryId);
    }

    @RabbitListener(queues = QUEUE_NAME)
    public void receive(String deliveryId) {
        worker.deliver(deliveryId);
    }
}
