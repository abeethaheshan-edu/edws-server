package com.edws.gov.repo;

import com.edws.gov.entity.AlertApprovalRecord;
import org.springframework.data.repository.Repository;

import java.util.List;

public interface AlertApprovalRecordRepository extends Repository<AlertApprovalRecord, String> {

    AlertApprovalRecord insert(AlertApprovalRecord record);

    List<AlertApprovalRecord> findByAlertIdOrderByAtAsc(String alertId);
}
