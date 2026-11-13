package com.edws.gov.workflow;

import com.edws.gov.entity.ApprovalStep;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.StepPerson;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.StepStage;
import com.edws.gov.enums.StepStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class AlertWorkflow {

    public static final int DRAWER_TURN = -1;

    private AlertWorkflow() {
    }

    public record RelatedDistrict(String districtId, String districtName, String provinceId, String provinceName) {
    }

    public static List<ApprovalStep> buildChain(AdministrativeScope creationLevel,
                                                boolean islandWide,
                                                RelatedDistrict origin,
                                                List<RelatedDistrict> affectedDistricts) {
        List<ApprovalStep> chain = new ArrayList<>();
        if (islandWide) {
            chain.add(step(StepStage.APPROVAL, Role.ADMIN, AdministrativeScope.NATIONAL, null, null, "Head office"));
            return numbered(chain);
        }
        switch (creationLevel) {
            case NATIONAL -> {
                chain.add(step(StepStage.REVIEW, Role.REVIEWER, AdministrativeScope.NATIONAL, null, null, "Head office"));
                chain.add(step(StepStage.APPROVAL, Role.ADMIN, AdministrativeScope.NATIONAL, null, null, "Head office"));
            }
            case PROVINCE -> {
                chain.add(step(StepStage.REVIEW, Role.REVIEWER, AdministrativeScope.PROVINCE,
                        origin.provinceId(), null, origin.provinceName()));
                chain.add(step(StepStage.APPROVAL, Role.PROVINCE_ADMIN, AdministrativeScope.PROVINCE,
                        origin.provinceId(), null, origin.provinceName()));
                for (RelatedDistrict district : affectedDistricts) {
                    chain.add(step(StepStage.APPROVAL, Role.DISTRICT_ADMIN, AdministrativeScope.DISTRICT,
                            district.provinceId(), district.districtId(), district.districtName()));
                }
            }
            case DISTRICT -> {
                chain.add(step(StepStage.REVIEW, Role.REVIEWER, AdministrativeScope.DISTRICT,
                        origin.provinceId(), origin.districtId(), origin.districtName()));
                chain.add(step(StepStage.APPROVAL, Role.DISTRICT_ADMIN, AdministrativeScope.DISTRICT,
                        origin.provinceId(), origin.districtId(), origin.districtName()));
                chain.add(step(StepStage.APPROVAL, Role.PROVINCE_ADMIN, AdministrativeScope.PROVINCE,
                        origin.provinceId(), null, origin.provinceName()));
            }
            default -> throw new ApiException(ErrorCode.INVALID_PARAMETER,
                    "Alerts are created at national, province or district level only");
        }
        return numbered(chain);
    }

    public static void submit(DisasterAlert alert, List<ApprovalStep> chain) {
        boolean firstSubmission = alert.getStatus() == AlertStatus.DRAFT;
        boolean returnedToDrawer = alert.getStatus() == AlertStatus.REVISION_REQUESTED
                && alert.getCurrentStep() == DRAWER_TURN;
        if (!firstSubmission && !returnedToDrawer) {
            throw invalidState("Only a draft, or an alert returned to the Drawer, can be submitted");
        }
        if (chain.isEmpty()) {
            throw invalidState("An alert cannot be submitted without an approval order");
        }
        alert.setChain(chain);
        alert.setCurrentStep(0);
        alert.setStatus(AlertStatus.PENDING);
        alert.setSubmittedAt(Instant.now());
        clearRevision(alert);
    }

    public static ApprovalStep currentStep(DisasterAlert alert) {
        int index = alert.getCurrentStep();
        List<ApprovalStep> chain = alert.getChain();
        if (chain == null || index < 0 || index >= chain.size()) {
            return null;
        }
        return chain.get(index);
    }

    public static boolean isInProgress(DisasterAlert alert) {
        AlertStatus status = alert.getStatus() == null ? null : alert.getStatus().canonical();
        return status == AlertStatus.PENDING
                || status == AlertStatus.WAITING_FOR_APPROVER
                || status == AlertStatus.REVISION_REQUESTED;
    }

    public static boolean isTurnOf(DisasterAlert alert, User user) {
        ApprovalStep step = currentStep(alert);
        return isInProgress(alert) && step != null && step.isFor(user) && !isCreator(alert, user);
    }

    public static ApprovalStep approve(DisasterAlert alert, User actor, String comment) {
        ApprovalStep step = requireTurn(alert, actor);
        step.setStatus(StepStatus.APPROVED);
        step.setActedBy(StepPerson.of(actor));
        step.setActedAt(Instant.now());
        step.setComment(comment);
        clearRevision(alert);

        boolean lastStep = alert.getCurrentStep() == alert.getChain().size() - 1;
        if (lastStep) {
            assertEveryStepApproved(alert);
            alert.setStatus(AlertStatus.APPROVED);
            alert.setReleasedAt(Instant.now());
        } else {
            alert.setCurrentStep(alert.getCurrentStep() + 1);
            alert.setStatus(anApproverHasApproved(alert) ? AlertStatus.WAITING_FOR_APPROVER : AlertStatus.PENDING);
        }
        return step;
    }

    public static StepPerson requestRevision(DisasterAlert alert, User actor, String note) {
        requireText(note, "Describe what needs to be revised");
        requireTurn(alert, actor);

        int previousIndex = alert.getCurrentStep() - 1;
        StepPerson responsible;
        if (previousIndex == DRAWER_TURN) {
            responsible = new StepPerson(alert.getCreatedById(), alert.getCreatedByName(), alert.getCreatedByEmail());
        } else {
            ApprovalStep previous = alert.getChain().get(previousIndex);
            responsible = previous.getActedBy();
            previous.setStatus(StepStatus.REVISION_REQUESTED);
        }
        alert.setCurrentStep(previousIndex);
        alert.setStatus(AlertStatus.REVISION_REQUESTED);
        alert.setRevisionNote(note.trim());
        alert.setRevisionRequestedBy(StepPerson.of(actor));
        alert.setRevisionResponsible(responsible);
        return responsible;
    }

    public static void reject(DisasterAlert alert, User actor, String reason) {
        requireText(reason, "A reject reason is required");
        requireTurn(alert, actor);
        alert.setStatus(AlertStatus.REJECTED);
        alert.setRejectReason(reason.trim());
        alert.setRejectedBy(StepPerson.of(actor));
    }

    public static boolean isCreator(DisasterAlert alert, User user) {
        return user != null && user.getId() != null && user.getId().equals(alert.getCreatedById());
    }

    private static ApprovalStep requireTurn(DisasterAlert alert, User actor) {
        if (!isInProgress(alert)) {
            throw invalidState("This alert is not waiting for review or approval");
        }
        if (isCreator(alert, actor)) {
            throw new ApiException(ErrorCode.SELF_APPROVAL);
        }
        ApprovalStep step = currentStep(alert);
        if (step == null || !step.isFor(actor)) {
            throw new ApiException(ErrorCode.NOT_YOUR_TURN);
        }
        return step;
    }

    private static void assertEveryStepApproved(DisasterAlert alert) {
        boolean complete = alert.getChain().stream().allMatch(step -> step.getStatus() == StepStatus.APPROVED);
        if (!complete) {
            throw invalidState("The alert cannot be released while an approval is missing");
        }
    }

    private static boolean anApproverHasApproved(DisasterAlert alert) {
        return alert.getChain().stream()
                .anyMatch(step -> step.getStage() == StepStage.APPROVAL && step.getStatus() == StepStatus.APPROVED);
    }

    private static void clearRevision(DisasterAlert alert) {
        alert.setRevisionNote(null);
        alert.setRevisionRequestedBy(null);
        alert.setRevisionResponsible(null);
    }

    private static void requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, message);
        }
    }

    private static ApiException invalidState(String message) {
        return new ApiException(ErrorCode.INVALID_ALERT_STATE, message);
    }

    private static ApprovalStep step(StepStage stage, Role role, AdministrativeScope level,
                                     String provinceId, String districtId, String areaName) {
        ApprovalStep step = new ApprovalStep();
        step.setStage(stage);
        step.setRole(role);
        step.setLevel(level);
        step.setProvinceId(provinceId);
        step.setDistrictId(districtId);
        step.setAreaName(areaName);
        step.setStatus(StepStatus.PENDING);
        return step;
    }

    private static List<ApprovalStep> numbered(List<ApprovalStep> chain) {
        for (int index = 0; index < chain.size(); index++) {
            chain.get(index).setOrder(index + 1);
        }
        return chain;
    }
}
