package com.edws.gov.service;

import com.edws.gov.delivery.AlertDeliveryPlanner;
import com.edws.gov.delivery.DeliveryQueue;
import com.edws.gov.dto.alert.DeliverySummary;
import com.edws.gov.entity.AlertDelivery;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.enums.DeliveryStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.AlertDeliveryRepository;
import com.edws.gov.security.SessionContext;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Service
public class DeliveryReportService {

    private final AlertDeliveryRepository deliveryRepository;
    private final AlertWorkflowService workflowService;
    private final AlertDeliveryPlanner planner;
    private final DeliveryQueue queue;
    private final SessionContext session;

    public DeliveryReportService(AlertDeliveryRepository deliveryRepository,
                                 AlertWorkflowService workflowService,
                                 AlertDeliveryPlanner planner,
                                 DeliveryQueue queue,
                                 SessionContext session) {
        this.deliveryRepository = deliveryRepository;
        this.workflowService = workflowService;
        this.planner = planner;
        this.queue = queue;
        this.session = session;
    }

    public DeliverySummary summary(String alertId) {
        workflowService.loadVisible(alertId, session.getCurrentUser());
        return summarise(alertId, deliveryRepository.findByAlertId(alertId));
    }

    public DeliverySummary retry(String alertId) {
        DisasterAlert alert = workflowService.loadVisible(alertId, session.getCurrentUser());
        if (alert.getStatus() == null || !alert.getStatus().isReleased()) {
            throw new ApiException(ErrorCode.INVALID_ALERT_STATE, "Only a released alert is delivered");
        }
        planner.planAndQueue(alertId);
        for (AlertDelivery failed : deliveryRepository.findByAlertIdAndStatus(alertId, DeliveryStatus.FAILED)) {
            failed.setStatus(DeliveryStatus.QUEUED);
            failed.setAttempts(0);
            failed.setQueuedAt(Instant.now());
            deliveryRepository.save(failed);
            queue.enqueue(failed.getId());
        }
        return summarise(alertId, deliveryRepository.findByAlertId(alertId));
    }

    private DeliverySummary summarise(String alertId, List<AlertDelivery> deliveries) {
        Map<String, Long> byStatus = deliveries.stream().collect(Collectors.groupingBy(
                delivery -> delivery.getStatus().name(), TreeMap::new, Collectors.counting()));
        Map<String, Map<String, Long>> byChannelAndStatus = deliveries.stream().collect(Collectors.groupingBy(
                delivery -> delivery.getChannel().name(), TreeMap::new, Collectors.groupingBy(
                        delivery -> delivery.getStatus().name(), TreeMap::new, Collectors.counting())));
        Map<String, Long> byRecipientType = deliveries.stream().collect(Collectors.groupingBy(
                delivery -> delivery.getRecipientType().name(), TreeMap::new, Collectors.counting()));
        return new DeliverySummary(alertId, deliveries.size(), byStatus, byChannelAndStatus, byRecipientType);
    }
}
