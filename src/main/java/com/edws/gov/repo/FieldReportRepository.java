package com.edws.gov.repo;

import com.edws.gov.entity.FieldReport;
import com.edws.gov.enums.FieldReportStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface FieldReportRepository extends MongoRepository<FieldReport, String> {

    Page<FieldReport> findByStatus(FieldReportStatus status, Pageable pageable);

    Page<FieldReport> findBySubmittedById(String submittedById, Pageable pageable);
}
