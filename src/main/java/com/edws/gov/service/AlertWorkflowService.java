package com.edws.gov.service;

import com.edws.gov.dto.alert.AlertAcknowledgementDTO;
import com.edws.gov.dto.alert.AlertRecordDTO;
import com.edws.gov.dto.alert.AlertStepDTO;
import com.edws.gov.dto.alert.AlertWorkflowDTO;
import com.edws.gov.entity.AlertAcknowledgement;
import com.edws.gov.entity.AlertApprovalRecord;
import com.edws.gov.entity.ApprovalStep;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.District;
import com.edws.gov.entity.ImpactSummary;
import com.edws.gov.entity.Province;
import com.edws.gov.entity.StepPerson;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertAction;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.StepStage;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.AlertAcknowledgementRepository;
import com.edws.gov.repo.AlertApprovalRecordRepository;
import com.edws.gov.repo.DisasterAlertRepository;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.ProvinceRepository;
import com.edws.gov.security.SessionContext;
import com.edws.gov.workflow.AlertReleasedEvent;
import com.edws.gov.workflow.AlertVisibility;
import com.edws.gov.workflow.AlertWorkflow;
import com.edws.gov.workflow.AlertWorkflow.RelatedDistrict;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AlertWorkflowService {

    private static final Logger log = LoggerFactory.getLogger(AlertWorkflowService.class);

    private final DisasterAlertRepository alertRepository;
    private final AlertApprovalRecordRepository recordRepository;
    private final AlertAcknowledgementRepository acknowledgementRepository;
    private final ProvinceRepository provinceRepository;
    private final DistrictRepository districtRepository;
    private final OfficerDirectory officerDirectory;
    private final ApprovalPool approvalPool;
    private final ImpactService impactService;
    private final SessionContext session;
    private final ApplicationEventPublisher events;

    public AlertWorkflowService(DisasterAlertRepository alertRepository,
                                AlertApprovalRecordRepository recordRepository,
                                AlertAcknowledgementRepository acknowledgementRepository,
                                ProvinceRepository provinceRepository,
                                DistrictRepository districtRepository,
                                OfficerDirectory officerDirectory,
                                ApprovalPool approvalPool,
                                ImpactService impactService,
                                SessionContext session,
                                ApplicationEventPublisher events) {
        this.alertRepository = alertRepository;
        this.recordRepository = recordRepository;
        this.acknowledgementRepository = acknowledgementRepository;
        this.provinceRepository = provinceRepository;
        this.districtRepository = districtRepository;
        this.officerDirectory = officerDirectory;
        this.approvalPool = approvalPool;
        this.impactService = impactService;
        this.session = session;
        this.events = events;
    }

    public DisasterAlert submit(String alertId) {
        User drawer = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, drawer);
        return submit(alert, drawer);
    }

    public DisasterAlert submit(DisasterAlert alert, User drawer) {
        if (drawer.getRole() != Role.DRAWER || !AlertVisibility.isOnCreatingTeam(drawer, alert)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Only a Drawer of the creating team can submit this alert");
        }
        boolean resubmission = alert.getStatus() == AlertStatus.REVISION_REQUESTED;
        AlertWorkflow.submit(alert, buildChain(alert, alert.isImmediate()));
        ImpactSummary impact = impactService.summaryFor(alert);
        alert.setImpact(impact);
        alert.setEstimatedPopulation((int) Math.min(Integer.MAX_VALUE, impact.getPeople()));
        record(alert, drawer, resubmission ? AlertAction.RESUBMITTED : AlertAction.SUBMITTED, null, null, null);
        return saveAndAssign(alert);
    }

    public AlertWorkflowDTO approve(String alertId, String comment) {
        return approve(alertId, comment, false);
    }

    public AlertWorkflowDTO approve(String alertId, String comment, boolean releaseNow) {
        User actor = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, actor);
        if (releaseNow) {
            releaseAfterNationalApproval(alert, actor);
        }
        ApprovalStep step = AlertWorkflow.approve(alert, actor, trimToNull(comment));

        AlertAction action = step.getStage() == StepStage.REVIEW ? AlertAction.REVIEWED : AlertAction.APPROVED;
        record(alert, actor, action, step.getOrder(), step.getComment(), null);
        DisasterAlert saved = saveAndAssign(alert);
        if (saved.getStatus() == AlertStatus.APPROVED) {
            record(saved, actor, AlertAction.RELEASED, step.getOrder(), null, null);
            events.publishEvent(new AlertReleasedEvent(saved.getId()));
            log.info("Alert {} released", saved.getReferenceCode());
        }
        return describe(saved, actor);
    }

    public AlertWorkflowDTO requestRevision(String alertId, String note) {
        User actor = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, actor);
        ApprovalStep step = AlertWorkflow.stepFor(alert, actor);
        StepPerson responsible = AlertWorkflow.requestRevision(alert, actor, note);
        record(alert, actor, AlertAction.REVISION_REQUESTED, step.getOrder(), alert.getRevisionNote(), responsible);
        return describe(saveAndAssign(alert), actor);
    }

    public AlertWorkflowDTO reject(String alertId, String reason) {
        User actor = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, actor);
        ApprovalStep step = AlertWorkflow.reject(alert, actor, reason);
        alert.setUpdatedAt(Instant.now());
        DisasterAlert saved = alertRepository.save(alert);
        record(saved, actor, AlertAction.REJECTED, step.getOrder(), saved.getRejectReason(), null);
        return describe(saved, actor);
    }

    public AlertWorkflowDTO assignStep(String alertId, int stepOrder, String assigneeId) {
        User admin = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, admin);
        ApprovalStep step = AlertWorkflow.step(alert, stepOrder);
        if (!step.isAdministeredBy(admin)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Only the Admin of this step's level and area can assign it");
        }
        User assignee = approvalPool.membersFor(step).stream()
                .filter(member -> member.getId().equals(assigneeId))
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_PARAMETER,
                        "The chosen officer is not in the pool for this step"));
        boolean reassignment = !step.isUnassigned();
        AlertWorkflow.assign(alert, step, StepPerson.of(assignee));
        step.setWaitingForAdmin(false);
        alert.setUpdatedAt(Instant.now());
        DisasterAlert saved = alertRepository.save(alert);
        record(saved, admin, reassignment ? AlertAction.REASSIGNED : AlertAction.ASSIGNED,
                step.getOrder(), "Assigned by the Admin", StepPerson.of(assignee));
        return describe(saved, admin);
    }

    private void releaseAfterNationalApproval(DisasterAlert alert, User approver) {
        if (!mayReleaseNow(alert, approver)) {
            throw new ApiException(ErrorCode.INVALID_ALERT_STATE,
                    "Release now is possible only for the national approval of an alert whose Drawer asked for immediate release");
        }
        AlertWorkflow.changeImmediate(alert, true, buildChain(alert, true));
        record(alert, approver, AlertAction.IMMEDIATE_CHANGED, null,
                "Released after the national approval, as the Drawer asked", null);
    }

    private boolean mayReleaseNow(DisasterAlert alert, User approver) {
        ApprovalStep step = AlertWorkflow.stepFor(alert, approver);
        boolean nationalApprovalStep = step != null
                && step.getLevel() == AdministrativeScope.NATIONAL
                && step.getStage() == StepStage.APPROVAL;
        return nationalApprovalStep && alert.isImmediateRequested() && !alert.isImmediate()
                && canStillChangeImmediate(alert);
    }

    public AlertWorkflowDTO changeImmediate(String alertId, boolean immediate) {
        User admin = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, admin);
        if (admin.getRole() != Role.ADMIN) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Only the National Admin decides whether an alert is immediate");
        }
        AlertWorkflow.changeImmediate(alert, immediate, buildChain(alert, immediate));
        record(alert, admin, AlertAction.IMMEDIATE_CHANGED, null,
                immediate ? "Immediate: released after the national approval"
                        : "Normal flow: province and district approvals are required", null);
        return describe(saveAndAssign(alert), admin);
    }

    public void releaseStepsOf(User officer) {
        for (DisasterAlert alert : approvalPool.alertsAssignedTo(officer.getId())) {
            for (ApprovalStep step : AlertWorkflow.activeSteps(alert)) {
                if (step.isAssignedTo(officer)) {
                    AlertWorkflow.assign(alert, step, null);
                    record(alert, officer, AlertAction.UNASSIGNED, step.getOrder(), "The officer is not available", null);
                }
            }
            saveAndAssign(alert);
        }
    }

    public void assignWaitingSteps() {
        approvalPool.alertsWithUnassignedSteps().forEach(this::saveAndAssign);
    }

    public AlertWorkflowDTO acknowledge(String alertId) {
        User actor = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, actor);
        if (!mayAcknowledge(actor, alert)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED,
                    "A Divisional Secretariat Admin acknowledges alerts for the division, "
                            + "and head office acknowledges province and district alerts");
        }
        if (alert.getStatus() == null || !alert.getStatus().isReleased()) {
            throw new ApiException(ErrorCode.INVALID_ALERT_STATE, "Only a released alert can be acknowledged");
        }
        if (!acknowledgementRepository.existsByAlertIdAndUserId(alertId, actor.getId())) {
            StepPerson person = StepPerson.of(actor);
            acknowledgementRepository.insert(AlertAcknowledgement.builder()
                    .alertId(alertId)
                    .userId(actor.getId())
                    .name(person.getName())
                    .email(person.getEmail())
                    .role(actor.getRole())
                    .level(actor.level())
                    .dsDivisionId(actor.getDsDivision() == null ? null : actor.getDsDivision().getId())
                    .dsDivisionName(actor.getDsDivision() == null ? null : actor.getDsDivision().getName())
                    .districtId(actor.getDistrict() == null ? null : actor.getDistrict().getId())
                    .at(Instant.now())
                    .build());
            record(alert, actor, AlertAction.ACKNOWLEDGED, null, null, null);
        }
        return describe(alert, actor);
    }

    private boolean mayAcknowledge(User actor, DisasterAlert alert) {
        boolean divisionAdmin = actor.getRole() == Role.DIVISION_ADMIN;
        boolean headOffice = actor.getRole() == Role.ADMIN
                || (actor.getRole() == Role.APPROVER && actor.level() == AdministrativeScope.NATIONAL);
        boolean createdBelowHeadOffice = alert.getCreationLevel() != AdministrativeScope.NATIONAL;
        return divisionAdmin || (headOffice && createdBelowHeadOffice);
    }

    private DisasterAlert saveAndAssign(DisasterAlert alert) {
        for (ApprovalStep step : AlertWorkflow.activeSteps(alert)) {
            if (!step.isUnassigned()) {
                continue;
            }
            User picked = approvalPool.pickFor(step, alert).orElse(null);
            if (picked != null) {
                AlertWorkflow.assign(alert, step, StepPerson.of(picked));
                step.setWaitingForAdmin(false);
                recordBySystem(alert, AlertAction.ASSIGNED, step.getOrder(),
                        "Assigned by the pool: available with the fewest pending alerts", StepPerson.of(picked));
            } else if (!step.isWaitingForAdmin()) {
                step.setWaitingForAdmin(true);
                recordBySystem(alert, AlertAction.UNASSIGNED, step.getOrder(),
                        "Nobody in the pool is available. Returned to the Admin", null);
            }
        }
        alert.setUpdatedAt(Instant.now());
        return alertRepository.save(alert);
    }

    public AlertWorkflowDTO requestHeadOfficeRevision(String alertId, String note) {
        User actor = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, actor);
        boolean lowerAdmin = actor.getRole() == Role.PROVINCE_ADMIN || actor.getRole() == Role.DISTRICT_ADMIN;
        if (!lowerAdmin) {
            throw new ApiException(ErrorCode.ACCESS_DENIED,
                    "Only a Province or District Admin can ask head office for a revision");
        }
        if (alert.getCreationLevel() != AdministrativeScope.NATIONAL || alert.getStatus() != AlertStatus.APPROVED) {
            throw new ApiException(ErrorCode.INVALID_ALERT_STATE,
                    "A revision can be requested from head office only on a released national alert");
        }
        if (note == null || note.isBlank()) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "Describe the update or coverage change that is needed");
        }
        record(alert, actor, AlertAction.HEAD_OFFICE_REVISION_REQUESTED, null, note.trim(), null);
        return describe(alert, actor);
    }

    public AlertWorkflowDTO workflow(String alertId) {
        User viewer = session.getCurrentUser();
        return describe(loadVisible(alertId, viewer), viewer);
    }

    public void recordClosed(DisasterAlert alert, User actor, String note) {
        record(alert, actor, AlertAction.CLOSED, null, trimToNull(note), null);
    }

    public DisasterAlert loadVisible(String alertId, User viewer) {
        DisasterAlert alert = alertRepository.findById(alertId)
                .orElseThrow(() -> new ApiException(ErrorCode.ALERT_NOT_FOUND));
        if (!AlertVisibility.canSee(viewer, alert)) {
            throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE);
        }
        return alert;
    }

    private List<ApprovalStep> buildChain(DisasterAlert alert, boolean immediate) {
        RelatedDistrict origin = originOf(alert);
        List<RelatedDistrict> affected = relatedDistricts(alert.getAffectedDistrictIds());
        List<ApprovalStep> chain = AlertWorkflow.buildChain(
                alert.getCreationLevel(), alert.isIslandWide(), immediate, origin, affected);
        for (ApprovalStep step : chain) {
            List<StepPerson> candidates = approvalPool.membersFor(step)
                    .stream()
                    .filter(officer -> !AlertWorkflow.isCreator(alert, officer))
                    .map(StepPerson::of)
                    .toList();
            step.setCandidates(new ArrayList<>(candidates));
        }
        return chain;
    }

    private RelatedDistrict originOf(DisasterAlert alert) {
        String provinceName = alert.getOriginProvinceId() == null ? null
                : provinceRepository.findById(alert.getOriginProvinceId()).map(Province::getName).orElse(null);
        String districtName = alert.getOriginDistrictId() == null ? null
                : districtRepository.findById(alert.getOriginDistrictId()).map(District::getName).orElse(null);
        return new RelatedDistrict(alert.getOriginDistrictId(), districtName, alert.getOriginProvinceId(), provinceName);
    }

    private List<RelatedDistrict> relatedDistricts(List<String> districtIds) {
        if (districtIds == null || districtIds.isEmpty()) {
            return List.of();
        }
        return districtRepository.findAllById(districtIds).stream()
                .map(district -> new RelatedDistrict(district.getId(), district.getName(), district.getProvinceId(),
                        provinceRepository.findById(district.getProvinceId()).map(Province::getName).orElse(null)))
                .toList();
    }

    private void record(DisasterAlert alert, User actor, AlertAction action,
                        Integer stepOrder, String note, StepPerson responsible) {
        StepPerson person = StepPerson.of(actor);
        recordRepository.insert(AlertApprovalRecord.builder()
                .alertId(alert.getId())
                .action(action)
                .stepOrder(stepOrder)
                .actorId(person.getId())
                .actorName(person.getName())
                .actorEmail(person.getEmail())
                .actorRole(actor.getRole())
                .actorLevel(actor.level())
                .actorArea(areaNameOf(actor))
                .note(note)
                .responsibleId(responsible == null ? null : responsible.getId())
                .responsibleName(responsible == null ? null : responsible.getName())
                .responsibleEmail(responsible == null ? null : responsible.getEmail())
                .at(Instant.now())
                .build());
    }

    private void recordBySystem(DisasterAlert alert, AlertAction action, Integer stepOrder,
                                String note, StepPerson responsible) {
        recordRepository.insert(AlertApprovalRecord.builder()
                .alertId(alert.getId())
                .action(action)
                .stepOrder(stepOrder)
                .actorName("Approval pool")
                .note(note)
                .responsibleId(responsible == null ? null : responsible.getId())
                .responsibleName(responsible == null ? null : responsible.getName())
                .responsibleEmail(responsible == null ? null : responsible.getEmail())
                .at(Instant.now())
                .build());
    }

    private AlertWorkflowDTO describe(DisasterAlert alert, User viewer) {
        List<ApprovalStep> active = AlertWorkflow.activeSteps(alert);
        ApprovalStep mine = AlertWorkflow.stepFor(alert, viewer);
        List<AlertStepDTO> steps = alert.getChain() == null ? List.of()
                : alert.getChain().stream().map(step -> AlertStepDTO.of(step, active.contains(step))).toList();

        return new AlertWorkflowDTO(
                alert.getId(),
                alert.getReferenceCode(),
                alert.getStatus(),
                alert.getCreationLevel(),
                alert.isIslandWide(),
                alert.isImmediate(),
                new StepPerson(alert.getCreatedById(), alert.getCreatedByName(), alert.getCreatedByEmail()),
                steps,
                active.stream().map(ApprovalStep::getOrder).toList(),
                mine == null ? null : mine.getOrder(),
                mine == null ? null : mine.getStage(),
                mine != null,
                allowedActions(alert, viewer, mine != null),
                alert.getRevisionNote(),
                alert.getRevisionRequestedBy(),
                alert.getRevisionResponsible(),
                alert.getRejectReason(),
                alert.getRejectedBy(),
                alert.getSubmittedAt(),
                alert.getReleasedAt(),
                acknowledgements(alert),
                recordRepository.findByAlertIdOrderByAtAsc(alert.getId()).stream().map(AlertRecordDTO::of).toList());
    }

    private List<String> allowedActions(DisasterAlert alert, User viewer, boolean myTurn) {
        List<String> actions = new ArrayList<>();
        if (myTurn) {
            actions.addAll(List.of("APPROVE", "REQUEST_REVISION", "REJECT"));
        }
        boolean teamDrawer = viewer.getRole() == Role.DRAWER && AlertVisibility.isOnCreatingTeam(viewer, alert);
        boolean withDrawer = alert.getStatus() == AlertStatus.DRAFT
                || (alert.getStatus() == AlertStatus.REVISION_REQUESTED
                && AlertWorkflow.isReturnedToDrawer(alert));
        if (teamDrawer && withDrawer) {
            actions.addAll(List.of("EDIT", "SUBMIT"));
        }
        boolean released = alert.getStatus() != null && alert.getStatus().isReleased();
        if (released && mayAcknowledge(viewer, alert)) {
            actions.add("ACKNOWLEDGE");
        }
        boolean administersAnActiveStep = AlertWorkflow.activeSteps(alert).stream()
                .anyMatch(step -> step.isAdministeredBy(viewer));
        if (administersAnActiveStep) {
            actions.add("ASSIGN");
        }
        if (viewer.getRole() == Role.ADMIN && canStillChangeImmediate(alert)) {
            actions.add("CHANGE_IMMEDIATE");
        }
        if (myTurn && mayReleaseNow(alert, viewer)) {
            actions.add("RELEASE_NOW");
        }
        boolean lowerAdmin = viewer.getRole() == Role.PROVINCE_ADMIN || viewer.getRole() == Role.DISTRICT_ADMIN;
        if (lowerAdmin && alert.getStatus() == AlertStatus.APPROVED
                && alert.getCreationLevel() == AdministrativeScope.NATIONAL) {
            actions.add("REQUEST_HEAD_OFFICE_REVISION");
        }
        return actions;
    }

    private boolean canStillChangeImmediate(DisasterAlert alert) {
        boolean nationalAreaAlert = alert.getCreationLevel() == AdministrativeScope.NATIONAL && !alert.isIslandWide();
        boolean nationalApprovalGiven = alert.getChain() != null && alert.getChain().stream().anyMatch(step ->
                step.getLevel() == AdministrativeScope.NATIONAL && step.getStage() == StepStage.APPROVAL
                        && step.getStatus() == com.edws.gov.enums.StepStatus.APPROVED);
        boolean open = alert.getStatus() == AlertStatus.DRAFT || AlertWorkflow.isInProgress(alert);
        return nationalAreaAlert && open && !nationalApprovalGiven;
    }

    private List<AlertAcknowledgementDTO> acknowledgements(DisasterAlert alert) {
        if (alert.getStatus() == null || !alert.getStatus().isReleased()) {
            return List.of();
        }
        Map<String, AlertAcknowledgement> received = acknowledgementRepository
                .findByAlertIdOrderByAtAsc(alert.getId()).stream()
                .collect(Collectors.toMap(AlertAcknowledgement::getUserId, Function.identity(), (first, second) -> first));

        List<User> expected = new ArrayList<>(alert.isIslandWide()
                ? officerDirectory.activeOfficers(Role.DIVISION_ADMIN)
                : officerDirectory.activeOfficersInDistricts(Role.DIVISION_ADMIN, alert.getAffectedDistrictIds()));
        if (alert.getCreationLevel() != AdministrativeScope.NATIONAL) {
            expected.addAll(officerDirectory.activeOfficers(Role.ADMIN));
        }

        List<AlertAcknowledgementDTO> rows = new ArrayList<>();
        for (User admin : expected) {
            AlertAcknowledgement receipt = received.remove(admin.getId());
            StepPerson person = StepPerson.of(admin);
            rows.add(new AlertAcknowledgementDTO(
                    admin.getId(), person.getName(), person.getEmail(), admin.getRole(),
                    admin.getDsDivision() == null ? null : admin.getDsDivision().getId(),
                    admin.getDsDivision() == null ? null : admin.getDsDivision().getName(),
                    receipt != null,
                    receipt == null ? null : receipt.getAt()));
        }
        for (AlertAcknowledgement receipt : received.values()) {
            rows.add(new AlertAcknowledgementDTO(receipt.getUserId(), receipt.getName(), receipt.getEmail(), receipt.getRole(),
                    receipt.getDsDivisionId(), receipt.getDsDivisionName(), true, receipt.getAt()));
        }
        return rows;
    }

    private String areaNameOf(User user) {
        if (user.getDsDivision() != null) {
            return user.getDsDivision().getName();
        }
        if (user.getDistrict() != null) {
            return user.getDistrict().getName();
        }
        if (user.getProvince() != null) {
            return user.getProvince().getName();
        }
        return "Head office";
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
