package com.edws.gov.delivery;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "edws.delivery.queue", havingValue = "in-process", matchIfMissing = true)
public class InProcessDeliveryQueue implements DeliveryQueue {

    private static final int WORKER_THREADS = 4;
    private static final int WAITING_DELIVERIES = 50_000;

    private final DeliveryWorker worker;
    private final ThreadPoolTaskExecutor executor;

    public InProcessDeliveryQueue(@Lazy DeliveryWorker worker) {
        this.worker = worker;
        this.executor = new ThreadPoolTaskExecutor();
        this.executor.setCorePoolSize(WORKER_THREADS);
        this.executor.setMaxPoolSize(WORKER_THREADS);
        this.executor.setQueueCapacity(WAITING_DELIVERIES);
        this.executor.setThreadNamePrefix("alert-delivery-");
        this.executor.setWaitForTasksToCompleteOnShutdown(true);
        this.executor.initialize();
    }

    @Override
    public void enqueue(String deliveryId) {
        executor.execute(() -> worker.deliver(deliveryId));
    }
}
