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
import java.util.Objects;

public final class AlertWorkflow {

    public static final int DRAWER_TURN = -1;

    private static final String HEAD_OFFICE = "Head office";

    private AlertWorkflow() {
    }

    public record RelatedDistrict(String districtId, String districtName, String provinceId, String provinceName) {
    }

    public static List<ApprovalStep> buildChain(AdministrativeScope creationLevel,
                                                boolean islandWide,
                                                boolean immediate,
                                                RelatedDistrict origin,
                                                List<RelatedDistrict> affectedDistricts) {
        List<ApprovalStep> chain = new ArrayList<>();
        if (islandWide) {
            add(chain, StepStage.APPROVAL, AdministrativeScope.NATIONAL, null, null, HEAD_OFFICE, null);
            return chain;
        }
        switch (creationLevel) {
            case NATIONAL -> {
                ApprovalStep review = add(chain, StepStage.REVIEW, AdministrativeScope.NATIONAL, null, null, HEAD_OFFICE, null);
                ApprovalStep national = add(chain, StepStage.APPROVAL, AdministrativeScope.NATIONAL, null, null, HEAD_OFFICE, review);
                if (!immediate) {
                    addProvincesThenDistricts(chain, national, affectedDistricts);
                }
            }
            case PROVINCE -> {
                ApprovalStep review = add(chain, StepStage.REVIEW, AdministrativeScope.PROVINCE,
                        origin.provinceId(), null, origin.provinceName(), null);
                ApprovalStep province = add(chain, StepStage.APPROVAL, AdministrativeScope.PROVINCE,
                        origin.provinceId(), null, origin.provinceName(), review);
                for (RelatedDistrict district : affectedDistricts) {
                    add(chain, StepStage.APPROVAL, AdministrativeScope.DISTRICT,
                            district.provinceId(), district.districtId(), district.districtName(), province);
                }
            }
            case DISTRICT -> {
                ApprovalStep review = add(chain, StepStage.REVIEW, AdministrativeScope.DISTRICT,
                        origin.provinceId(), origin.districtId(), origin.districtName(), null);
                ApprovalStep district = add(chain, StepStage.APPROVAL, AdministrativeScope.DISTRICT,
                        origin.provinceId(), origin.districtId(), origin.districtName(), review);
                add(chain, StepStage.APPROVAL, AdministrativeScope.PROVINCE,
                        origin.provinceId(), null, origin.provinceName(), district);
            }
            default -> throw new ApiException(ErrorCode.INVALID_PARAMETER,
                    "Alerts are created at national, province or district level only");
        }
        return chain;
    }

    public static void submit(DisasterAlert alert, List<ApprovalStep> chain) {
        boolean firstSubmission = alert.getStatus() == AlertStatus.DRAFT;
        if (!firstSubmission && !isReturnedToDrawer(alert)) {
            throw invalidState("Only a draft, or an alert returned to the Drawer, can be submitted");
        }
        if (chain.isEmpty()) {
            throw invalidState("An alert cannot be submitted without an approval order");
        }
        chain.get(0).setStatus(StepStatus.PENDING);
        alert.setChain(chain);
        alert.setSubmittedAt(Instant.now());
        clearRevision(alert);
        refresh(alert);
    }

    public static boolean isInProgress(DisasterAlert alert) {
        AlertStatus status = alert.getStatus() == null ? null : alert.getStatus().canonical();
        return status == AlertStatus.PENDING
                || status == AlertStatus.WAITING_FOR_APPROVER
                || status == AlertStatus.REVISION_REQUESTED;
    }

    public static boolean isReturnedToDrawer(DisasterAlert alert) {
        return alert.getStatus() == AlertStatus.REVISION_REQUESTED && alert.getCurrentStep() == DRAWER_TURN;
    }

    public static List<ApprovalStep> activeSteps(DisasterAlert alert) {
        if (!isInProgress(alert) || isReturnedToDrawer(alert) || alert.getChain() == null) {
            return List.of();
        }
        return alert.getChain().stream().filter(ApprovalStep::isActive).toList();
    }

    public static ApprovalStep stepFor(DisasterAlert alert, User actor) {
        if (isCreator(alert, actor)) {
            return null;
        }
        return activeSteps(alert).stream()
                .filter(step -> step.canBeActedOnBy(actor))
                .findFirst()
                .orElse(null);
    }

    public static boolean isTurnOf(DisasterAlert alert, User user) {
        return stepFor(alert, user) != null;
    }

    public static ApprovalStep step(DisasterAlert alert, int order) {
        return alert.getChain().stream()
                .filter(step -> step.getOrder() == order)
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_PARAMETER, "The alert has no step " + order));
    }

    public static void assign(DisasterAlert alert, ApprovalStep step, StepPerson assignee) {
        if (!activeSteps(alert).contains(step)) {
            throw invalidState("Only a step that is waiting for a decision can be assigned");
        }
        if (assignee != null && Objects.equals(assignee.getId(), alert.getCreatedById())) {
            throw new ApiException(ErrorCode.SELF_APPROVAL);
        }
        step.setAssignee(assignee);
        step.setAssignedAt(assignee == null ? null : Instant.now());
    }

    public static ApprovalStep approve(DisasterAlert alert, User actor, String comment) {
        ApprovalStep step = requireTurn(alert, actor);
        step.setStatus(StepStatus.APPROVED);
        step.setActedBy(StepPerson.of(actor));
        step.setActedAt(Instant.now());
        step.setComment(comment);
        clearRevision(alert);

        alert.getChain().stream()
                .filter(next -> next.getStatus() == StepStatus.WAITING
                        && Objects.equals(next.getDependsOn(), step.getOrder()))
                .forEach(next -> next.setStatus(StepStatus.PENDING));

        refresh(alert);
        return step;
    }

    public static StepPerson requestRevision(DisasterAlert alert, User actor, String note) {
        requireText(note, "Describe what needs to be revised");
        ApprovalStep step = requireTurn(alert, actor);

        StepPerson responsible;
        if (step.getDependsOn() == null) {
            responsible = new StepPerson(alert.getCreatedById(), alert.getCreatedByName(), alert.getCreatedByEmail());
            alert.setCurrentStep(DRAWER_TURN);
            alert.setStatus(AlertStatus.REVISION_REQUESTED);
        } else {
            ApprovalStep previous = step(alert, step.getDependsOn());
            responsible = previous.getActedBy();
            previous.setStatus(StepStatus.REVISION_REQUESTED);
            previous.setAssignee(responsible);
            step.setStatus(StepStatus.WAITING);
            step.setAssignee(null);
            refresh(alert);
        }
        alert.setRevisionNote(note.trim());
        alert.setRevisionRequestedBy(StepPerson.of(actor));
        alert.setRevisionResponsible(responsible);
        return responsible;
    }

    public static ApprovalStep reject(DisasterAlert alert, User actor, String reason) {
        requireText(reason, "A reject reason is required");
        ApprovalStep step = requireTurn(alert, actor);
        alert.setStatus(AlertStatus.REJECTED);
        alert.setRejectReason(reason.trim());
        alert.setRejectedBy(StepPerson.of(actor));
        return step;
    }

    public static void changeImmediate(DisasterAlert alert, boolean immediate, List<ApprovalStep> rebuiltChain) {
        if (alert.getCreationLevel() != AdministrativeScope.NATIONAL || alert.isIslandWide()) {
            throw invalidState("Only a national alert for a specific area can be switched between immediate and normal");
        }
        if (alert.getStatus() != AlertStatus.DRAFT && !isInProgress(alert)) {
            throw invalidState("This alert can no longer be changed");
        }
        if (nationalApprovalIsGiven(alert)) {
            throw invalidState("The national approval is already given, so the route can no longer change");
        }
        alert.setImmediate(immediate);
        if (alert.getChain() == null || alert.getChain().isEmpty()) {
            return;
        }
        List<ApprovalStep> chain = new ArrayList<>(alert.getChain().stream()
                .filter(step -> step.getLevel() == AdministrativeScope.NATIONAL)
                .toList());
        rebuiltChain.stream()
                .filter(step -> step.getLevel() != AdministrativeScope.NATIONAL)
                .forEach(chain::add);
        alert.setChain(chain);
    }

    public static boolean isCreator(DisasterAlert alert, User user) {
        return user != null && user.getId() != null && user.getId().equals(alert.getCreatedById());
    }

    private static boolean nationalApprovalIsGiven(DisasterAlert alert) {
        return alert.getChain() != null && alert.getChain().stream().anyMatch(step ->
                step.getLevel() == AdministrativeScope.NATIONAL
                        && step.getStage() == StepStage.APPROVAL
                        && step.getStatus() == StepStatus.APPROVED);
    }

    private static void refresh(DisasterAlert alert) {
        List<ApprovalStep> chain = alert.getChain();
        boolean everyStepApproved = chain.stream().allMatch(step -> step.getStatus() == StepStatus.APPROVED);
        if (everyStepApproved) {
            alert.setStatus(AlertStatus.APPROVED);
            alert.setReleasedAt(Instant.now());
            alert.setCurrentStep(chain.size() - 1);
            return;
        }
        ApprovalStep firstActive = chain.stream().filter(ApprovalStep::isActive).findFirst().orElse(null);
        alert.setCurrentStep(firstActive == null ? DRAWER_TURN : chain.indexOf(firstActive));

        boolean revisionOpen = chain.stream().anyMatch(step -> step.getStatus() == StepStatus.REVISION_REQUESTED);
        boolean anApproverHasApproved = chain.stream().anyMatch(step ->
                step.getStage() == StepStage.APPROVAL && step.getStatus() == StepStatus.APPROVED);
        if (revisionOpen) {
            alert.setStatus(AlertStatus.REVISION_REQUESTED);
        } else if (anApproverHasApproved) {
            alert.setStatus(AlertStatus.WAITING_FOR_APPROVER);
        } else {
            alert.setStatus(AlertStatus.PENDING);
        }
    }

    private static ApprovalStep requireTurn(DisasterAlert alert, User actor) {
        if (!isInProgress(alert)) {
            throw invalidState("This alert is not waiting for review or approval");
        }
        if (isCreator(alert, actor)) {
            throw new ApiException(ErrorCode.SELF_APPROVAL);
        }
        ApprovalStep step = stepFor(alert, actor);
        if (step == null) {
            throw new ApiException(ErrorCode.NOT_YOUR_TURN);
        }
        return step;
    }

    private static void addProvincesThenDistricts(List<ApprovalStep> chain, ApprovalStep national,
                                                  List<RelatedDistrict> affectedDistricts) {
        List<String> provinceIds = affectedDistricts.stream().map(RelatedDistrict::provinceId).distinct().toList();
        for (String provinceId : provinceIds) {
            List<RelatedDistrict> districtsOfProvince = affectedDistricts.stream()
                    .filter(district -> Objects.equals(district.provinceId(), provinceId))
                    .toList();
            String provinceName = districtsOfProvince.get(0).provinceName();
            ApprovalStep province = add(chain, StepStage.APPROVAL, AdministrativeScope.PROVINCE,
                    provinceId, null, provinceName, national);
            for (RelatedDistrict district : districtsOfProvince) {
                add(chain, StepStage.APPROVAL, AdministrativeScope.DISTRICT,
                        district.provinceId(), district.districtId(), district.districtName(), province);
            }
        }
    }

    private static ApprovalStep add(List<ApprovalStep> chain, StepStage stage, AdministrativeScope level,
                                    String provinceId, String districtId, String areaName, ApprovalStep after) {
        ApprovalStep step = new ApprovalStep();
        step.setOrder(chain.size() + 1);
        step.setStage(stage);
        step.setRole(stage == StepStage.REVIEW ? Role.REVIEWER : Role.APPROVER);
        step.setLevel(level);
        step.setProvinceId(provinceId);
        step.setDistrictId(districtId);
        step.setAreaName(areaName);
        step.setDependsOn(after == null ? null : after.getOrder());
        step.setStatus(StepStatus.WAITING);
        chain.add(step);
        return step;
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
}
