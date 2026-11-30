package com.edws.gov.repo;

import com.edws.gov.entity.AlertDelivery;
import com.edws.gov.enums.DeliveryStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;

public interface AlertDeliveryRepository extends MongoRepository<AlertDelivery, String> {

    List<AlertDelivery> findByAlertId(String alertId);

    boolean existsByAlertIdAndUserId(String alertId, String userId);

    List<AlertDelivery> findByUserIdOrderByQueuedAtDesc(String userId);

    List<AlertDelivery> findByAlertIdAndStatus(String alertId, DeliveryStatus status);

    List<AlertDelivery> findByStatusAndAttemptsLessThan(DeliveryStatus status, int attempts);

    List<AlertDelivery> findByStatusAndQueuedAtBefore(DeliveryStatus status, Instant queuedBefore);
}
