package com.edws.gov.repo;

import com.edws.gov.entity.AlertAcknowledgement;
import org.springframework.data.repository.Repository;

import java.util.List;

public interface AlertAcknowledgementRepository extends Repository<AlertAcknowledgement, String> {

    AlertAcknowledgement insert(AlertAcknowledgement acknowledgement);

    boolean existsByAlertIdAndUserId(String alertId, String userId);

    List<AlertAcknowledgement> findByAlertIdOrderByAtAsc(String alertId);
}
