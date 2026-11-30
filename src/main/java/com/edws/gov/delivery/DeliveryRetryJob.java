package com.edws.gov.delivery;

import com.edws.gov.entity.AlertDelivery;
import com.edws.gov.enums.DeliveryStatus;
import com.edws.gov.repo.AlertDeliveryRepository;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Configuration
@EnableScheduling
public class DeliveryRetryJob {

    private static final Duration STUCK_IN_QUEUE_AFTER = Duration.ofMinutes(5);

    private final AlertDeliveryRepository deliveryRepository;
    private final DeliveryQueue queue;

    public DeliveryRetryJob(AlertDeliveryRepository deliveryRepository, DeliveryQueue queue) {
        this.deliveryRepository = deliveryRepository;
        this.queue = queue;
    }

    @Scheduled(fixedDelayString = "${edws.delivery.retry-delay-ms:60000}",
            initialDelayString = "${edws.delivery.retry-delay-ms:60000}")
    public void retryUnfinishedDeliveries() {
        List<AlertDelivery> unfinished = new ArrayList<>();
        unfinished.addAll(deliveryRepository.findByStatusAndAttemptsLessThan(
                DeliveryStatus.FAILED, DeliveryWorker.MAX_ATTEMPTS));
        unfinished.addAll(deliveryRepository.findByStatusAndQueuedAtBefore(
                DeliveryStatus.QUEUED, Instant.now().minus(STUCK_IN_QUEUE_AFTER)));
        unfinished.forEach(delivery -> queue.enqueue(delivery.getId()));
    }
}
