package com.edws.gov.service;

import com.edws.gov.entity.FieldReport;
import com.edws.gov.enums.FieldReportStatus;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

@Component
public class FieldReportServiceCounts {

    private final MongoTemplate mongoTemplate;

    public FieldReportServiceCounts(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public long countByStatus(FieldReportStatus status) {
        return mongoTemplate.count(Query.query(Criteria.where("status").is(status)), FieldReport.class);
    }
}
