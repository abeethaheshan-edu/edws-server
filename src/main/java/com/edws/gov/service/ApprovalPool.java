package com.edws.gov.service;

import com.edws.gov.entity.ApprovalStep;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.StepStatus;
import com.edws.gov.workflow.AlertWorkflow;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Component
public class ApprovalPool {

    private static final List<AlertStatus> IN_PROGRESS = List.of(
            AlertStatus.PENDING, AlertStatus.WAITING_FOR_APPROVER, AlertStatus.REVISION_REQUESTED);
    private static final List<StepStatus> ACTIVE = List.of(StepStatus.PENDING, StepStatus.REVISION_REQUESTED);

    private final OfficerDirectory officerDirectory;
    private final MongoTemplate mongoTemplate;

    public ApprovalPool(OfficerDirectory officerDirectory, MongoTemplate mongoTemplate) {
        this.officerDirectory = officerDirectory;
        this.mongoTemplate = mongoTemplate;
    }

    public List<User> membersFor(ApprovalStep step) {
        return officerDirectory.activeOfficers(step.getRole(), step.getLevel(), step.getProvinceId(), step.getDistrictId());
    }

    public Optional<User> pickFor(ApprovalStep step, DisasterAlert alert) {
        return membersFor(step).stream()
                .filter(User::isAvailableForWork)
                .filter(member -> !AlertWorkflow.isCreator(alert, member))
                .min(Comparator.comparingLong(member -> pendingCount(member.getId())));
    }

    public long pendingCount(String userId) {
        return mongoTemplate.count(alertsWaitingFor(userId), DisasterAlert.class);
    }

    public List<DisasterAlert> alertsAssignedTo(String userId) {
        return mongoTemplate.find(alertsWaitingFor(userId), DisasterAlert.class);
    }

    public List<DisasterAlert> alertsWithUnassignedSteps() {
        Query query = Query.query(Criteria.where("status").in(IN_PROGRESS)
                .and("chain").elemMatch(Criteria.where("status").in(ACTIVE).and("assignee").is(null)));
        return mongoTemplate.find(query, DisasterAlert.class);
    }

    private Query alertsWaitingFor(String userId) {
        return Query.query(Criteria.where("status").in(IN_PROGRESS)
                .and("chain").elemMatch(Criteria.where("status").in(ACTIVE).and("assignee.userId").is(userId)));
    }
}
