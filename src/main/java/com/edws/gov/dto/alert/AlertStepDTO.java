package com.edws.gov.dto.alert;

import com.edws.gov.entity.ApprovalStep;
import com.edws.gov.entity.StepPerson;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.StepStage;
import com.edws.gov.enums.StepStatus;

import java.time.Instant;
import java.util.List;

public record AlertStepDTO(
        int order,
        StepStage stage,
        Role role,
        AdministrativeScope level,
        String areaName,
        StepStatus status,
        boolean current,
        Integer dependsOn,
        StepPerson assignee,
        Instant assignedAt,
        boolean waitingForAdmin,
        List<StepPerson> candidates,
        StepPerson actedBy,
        Instant actedAt,
        String comment
) {
    public static AlertStepDTO of(ApprovalStep step, boolean current) {
        return new AlertStepDTO(step.getOrder(), step.getStage(), step.getRole(), step.getLevel(),
                step.getAreaName(), step.getStatus(), current, step.getDependsOn(), step.getAssignee(),
                step.getAssignedAt(), step.isWaitingForAdmin(), step.getCandidates(), step.getActedBy(),
                step.getActedAt(), step.getComment());
    }
}
