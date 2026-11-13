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
    private final ImpactService impactService;
    private final SessionContext session;
    private final ApplicationEventPublisher events;

    public AlertWorkflowService(DisasterAlertRepository alertRepository,
                                AlertApprovalRecordRepository recordRepository,
                                AlertAcknowledgementRepository acknowledgementRepository,
                                ProvinceRepository provinceRepository,
                                DistrictRepository districtRepository,
                                OfficerDirectory officerDirectory,
                                ImpactService impactService,
                                SessionContext session,
                                ApplicationEventPublisher events) {
        this.alertRepository = alertRepository;
        this.recordRepository = recordRepository;
        this.acknowledgementRepository = acknowledgementRepository;
        this.provinceRepository = provinceRepository;
        this.districtRepository = districtRepository;
        this.officerDirectory = officerDirectory;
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
        AlertWorkflow.submit(alert, buildChain(alert));
        ImpactSummary impact = impactService.summaryFor(alert);
        alert.setImpact(impact);
        alert.setEstimatedPopulation((int) Math.min(Integer.MAX_VALUE, impact.getPeople()));
        alert.setUpdatedAt(Instant.now());
        DisasterAlert saved = alertRepository.save(alert);
        record(saved, drawer, resubmission ? AlertAction.RESUBMITTED : AlertAction.SUBMITTED, null, null, null);
        return saved;
    }

    public AlertWorkflowDTO approve(String alertId, String comment) {
        User actor = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, actor);
        ApprovalStep step = AlertWorkflow.approve(alert, actor, trimToNull(comment));
        alert.setUpdatedAt(Instant.now());
        DisasterAlert saved = alertRepository.save(alert);

        AlertAction action = step.getStage() == StepStage.REVIEW ? AlertAction.REVIEWED : AlertAction.APPROVED;
        record(saved, actor, action, step.getOrder(), step.getComment(), null);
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
        ApprovalStep step = AlertWorkflow.currentStep(alert);
        StepPerson responsible = AlertWorkflow.requestRevision(alert, actor, note);
        alert.setUpdatedAt(Instant.now());
        DisasterAlert saved = alertRepository.save(alert);
        record(saved, actor, AlertAction.REVISION_REQUESTED, step.getOrder(), saved.getRevisionNote(), responsible);
        return describe(saved, actor);
    }

    public AlertWorkflowDTO reject(String alertId, String reason) {
        User actor = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, actor);
        ApprovalStep step = AlertWorkflow.currentStep(alert);
        AlertWorkflow.reject(alert, actor, reason);
        alert.setUpdatedAt(Instant.now());
        DisasterAlert saved = alertRepository.save(alert);
        record(saved, actor, AlertAction.REJECTED, step.getOrder(), saved.getRejectReason(), null);
        return describe(saved, actor);
    }

    public AlertWorkflowDTO acknowledge(String alertId) {
        User actor = session.getCurrentUser();
        DisasterAlert alert = loadVisible(alertId, actor);
        if (actor.getRole() != Role.DIVISION_ADMIN) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Only a Divisional Secretariat Admin acknowledges alerts");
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
                    .dsDivisionId(actor.getDsDivision() == null ? null : actor.getDsDivision().getId())
                    .dsDivisionName(actor.getDsDivision() == null ? null : actor.getDsDivision().getName())
                    .districtId(actor.getDistrict() == null ? null : actor.getDistrict().getId())
                    .at(Instant.now())
                    .build());
            record(alert, actor, AlertAction.ACKNOWLEDGED, null, null, null);
        }
        return describe(alert, actor);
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

    private List<ApprovalStep> buildChain(DisasterAlert alert) {
        RelatedDistrict origin = originOf(alert);
        List<RelatedDistrict> affected = relatedDistricts(alert.getAffectedDistrictIds());
        List<ApprovalStep> chain = AlertWorkflow.buildChain(
                alert.getCreationLevel(), alert.isIslandWide(), origin, affected);
        for (ApprovalStep step : chain) {
            List<StepPerson> candidates = officerDirectory
                    .activeOfficers(step.getRole(), step.getLevel(), step.getProvinceId(), step.getDistrictId())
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
                .map(district -> new RelatedDistrict(district.getId(), district.getName(), district.getProvinceId(), null))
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

    private AlertWorkflowDTO describe(DisasterAlert alert, User viewer) {
        ApprovalStep current = AlertWorkflow.isInProgress(alert) ? AlertWorkflow.currentStep(alert) : null;
        List<AlertStepDTO> steps = alert.getChain() == null ? List.of()
                : alert.getChain().stream().map(step -> AlertStepDTO.of(step, step == current)).toList();
        boolean myTurn = AlertWorkflow.isTurnOf(alert, viewer);

        return new AlertWorkflowDTO(
                alert.getId(),
                alert.getReferenceCode(),
                alert.getStatus(),
                alert.getCreationLevel(),
                alert.isIslandWide(),
                new StepPerson(alert.getCreatedById(), alert.getCreatedByName(), alert.getCreatedByEmail()),
                steps,
                current == null ? null : current.getOrder(),
                current == null ? null : current.getStage(),
                myTurn,
                allowedActions(alert, viewer, myTurn),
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
                && alert.getCurrentStep() == AlertWorkflow.DRAWER_TURN);
        if (teamDrawer && withDrawer) {
            actions.addAll(List.of("EDIT", "SUBMIT"));
        }
        boolean released = alert.getStatus() != null && alert.getStatus().isReleased();
        if (released && viewer.getRole() == Role.DIVISION_ADMIN) {
            actions.add("ACKNOWLEDGE");
        }
        boolean lowerAdmin = viewer.getRole() == Role.PROVINCE_ADMIN || viewer.getRole() == Role.DISTRICT_ADMIN;
        if (lowerAdmin && alert.getStatus() == AlertStatus.APPROVED
                && alert.getCreationLevel() == AdministrativeScope.NATIONAL) {
            actions.add("REQUEST_HEAD_OFFICE_REVISION");
        }
        return actions;
    }

    private List<AlertAcknowledgementDTO> acknowledgements(DisasterAlert alert) {
        if (alert.getStatus() == null || !alert.getStatus().isReleased()) {
            return List.of();
        }
        Map<String, AlertAcknowledgement> received = acknowledgementRepository
                .findByAlertIdOrderByAtAsc(alert.getId()).stream()
                .collect(Collectors.toMap(AlertAcknowledgement::getUserId, Function.identity(), (first, second) -> first));

        List<User> expected = alert.isIslandWide()
                ? officerDirectory.activeOfficers(Role.DIVISION_ADMIN)
                : officerDirectory.activeOfficersInDistricts(Role.DIVISION_ADMIN, alert.getAffectedDistrictIds());

        List<AlertAcknowledgementDTO> rows = new ArrayList<>();
        for (User admin : expected) {
            AlertAcknowledgement receipt = received.remove(admin.getId());
            StepPerson person = StepPerson.of(admin);
            rows.add(new AlertAcknowledgementDTO(
                    admin.getId(), person.getName(), person.getEmail(),
                    admin.getDsDivision() == null ? null : admin.getDsDivision().getId(),
                    admin.getDsDivision() == null ? null : admin.getDsDivision().getName(),
                    receipt != null,
                    receipt == null ? null : receipt.getAt()));
        }
        for (AlertAcknowledgement receipt : received.values()) {
            rows.add(new AlertAcknowledgementDTO(receipt.getUserId(), receipt.getName(), receipt.getEmail(),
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
