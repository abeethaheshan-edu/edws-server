package com.edws.gov.service;

import com.edws.gov.dto.alert.AlertWorkflowDTO;
import com.edws.gov.entity.AlertAcknowledgement;
import com.edws.gov.entity.AlertApprovalRecord;
import com.edws.gov.entity.ApprovalStep;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.ImpactSummary;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertAction;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.AlertAcknowledgementRepository;
import com.edws.gov.repo.AlertApprovalRecordRepository;
import com.edws.gov.repo.DisasterAlertRepository;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.ProvinceRepository;
import com.edws.gov.security.SessionContext;
import com.edws.gov.workflow.AlertReleasedEvent;
import com.edws.gov.workflow.AlertWorkflow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.edws.gov.workflow.WorkflowFixtures.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AlertWorkflowServiceTest {

    @Mock private DisasterAlertRepository alertRepository;
    @Mock private AlertApprovalRecordRepository recordRepository;
    @Mock private AlertAcknowledgementRepository acknowledgementRepository;
    @Mock private ProvinceRepository provinceRepository;
    @Mock private DistrictRepository districtRepository;
    @Mock private OfficerDirectory officerDirectory;
    @Mock private ApprovalPool approvalPool;
    @Mock private ImpactService impactService;
    @Mock private SessionContext session;
    @Mock private ApplicationEventPublisher events;

    private AlertWorkflowService service;

    @BeforeEach
    void setUp() {
        service = new AlertWorkflowService(alertRepository, recordRepository, acknowledgementRepository,
                provinceRepository, districtRepository, officerDirectory, approvalPool, impactService, session, events);
        when(alertRepository.save(any(DisasterAlert.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(recordRepository.findByAlertIdOrderByAtAsc(anyString())).thenReturn(List.of());
        when(acknowledgementRepository.findByAlertIdOrderByAtAsc(anyString())).thenReturn(List.of());
        when(impactService.summaryFor(any(DisasterAlert.class)))
                .thenReturn(new ImpactSummary(12.5, 40, Map.of("HOUSE", 40L), 35, 140, Instant.now()));
        when(approvalPool.membersFor(any(ApprovalStep.class))).thenAnswer(invocation ->
                poolMembers().stream().filter(invocation.<ApprovalStep>getArgument(0)::isInPoolOf).toList());
        when(approvalPool.pickFor(any(ApprovalStep.class), any(DisasterAlert.class))).thenAnswer(invocation ->
                poolMembers().stream().filter(invocation.<ApprovalStep>getArgument(0)::isInPoolOf).findFirst());
    }

    @Test
    @DisplayName("submitting assigns the first step to an available reviewer chosen by the pool")
    void submitAssignsThroughThePool() {
        DisasterAlert draft = stored(draftBy(nationalDrawer(), List.of(KALUTARA)));
        signIn(nationalDrawer());

        DisasterAlert submitted = service.submit(draft.getId());

        assertEquals(AlertStatus.PENDING, submitted.getStatus());
        assertEquals("national-reviewer", submitted.getChain().get(0).getAssignee().getId());
        assertNull(submitted.getChain().get(1).getAssignee());
        assertEquals(140, submitted.getEstimatedPopulation());
        assertEquals(List.of(AlertAction.SUBMITTED, AlertAction.ASSIGNED), recordedActions());
    }

    @Test
    @DisplayName("when nobody in the pool is available the step is returned to the admin")
    void emptyPoolReturnsToAdmin() {
        when(approvalPool.pickFor(any(ApprovalStep.class), any(DisasterAlert.class))).thenReturn(Optional.empty());
        DisasterAlert draft = stored(draftBy(nationalDrawer(), List.of(KALUTARA)));
        signIn(nationalDrawer());

        DisasterAlert submitted = service.submit(draft.getId());

        ApprovalStep review = submitted.getChain().get(0);
        assertTrue(review.isUnassigned());
        assertTrue(review.isWaitingForAdmin());
        assertEquals(List.of(AlertAction.SUBMITTED, AlertAction.UNASSIGNED), recordedActions());

        signIn(nationalAdmin());
        AlertWorkflowDTO forAdmin = service.workflow(submitted.getId());
        assertTrue(forAdmin.myTurn());
        assertTrue(forAdmin.allowedActions().containsAll(List.of("APPROVE", "ASSIGN")));
    }

    @Test
    @DisplayName("the admin assigns an unassigned step to a named officer of the pool")
    void adminAssignsAStep() {
        when(approvalPool.pickFor(any(ApprovalStep.class), any(DisasterAlert.class))).thenReturn(Optional.empty());
        DisasterAlert draft = stored(draftBy(nationalDrawer(), List.of(KALUTARA)));
        signIn(nationalDrawer());
        DisasterAlert submitted = service.submit(draft.getId());

        signIn(nationalAdmin());
        AlertWorkflowDTO result = service.assignStep(submitted.getId(), 1, "national-reviewer");

        assertEquals("national-reviewer", result.steps().get(0).assignee().getId());
        assertFalse(result.steps().get(0).waitingForAdmin());
        AlertApprovalRecord record = lastRecord();
        assertEquals(AlertAction.ASSIGNED, record.getAction());
        assertEquals("national-admin", record.getActorId());
        assertEquals("national-reviewer", record.getResponsibleId());
    }

    @Test
    @DisplayName("an admin cannot assign a step of another level or an officer from outside the pool")
    void assignmentIsLimitedToOwnLevelAndPool() {
        DisasterAlert alert = stored(submittedNationalAlert());

        signIn(provinceAdmin());
        assertEquals(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE, assertThrows(ApiException.class,
                () -> service.assignStep(alert.getId(), 1, "national-reviewer")).getErrorCode());

        signIn(nationalAdmin());
        assertEquals(ErrorCode.INVALID_PARAMETER, assertThrows(ApiException.class,
                () -> service.assignStep(alert.getId(), 1, "province-reviewer")).getErrorCode());
    }

    @Test
    @DisplayName("every decision is written to the approval record with name, email, role and level")
    void decisionsAreRecorded() {
        DisasterAlert alert = stored(submittedNationalAlert());
        signIn(nationalReviewer());

        service.approve(alert.getId(), "Checked against gauge readings");

        AlertApprovalRecord review = recordedWith(AlertAction.REVIEWED);
        assertEquals("national-reviewer", review.getActorId());
        assertEquals("national-reviewer@gov.lk", review.getActorEmail());
        assertEquals(Role.REVIEWER, review.getActorRole());
        assertEquals(AdministrativeScope.NATIONAL, review.getActorLevel());
        assertEquals("Checked against gauge readings", review.getNote());
        assertEquals("national-approver", recordedWith(AlertAction.ASSIGNED).getResponsibleId());
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("the final approval releases the alert and announces it exactly once")
    void finalApprovalReleases() {
        DisasterAlert alert = submittedImmediateNationalAlert();
        approveAs(alert, nationalReviewer());
        stored(alert);
        signIn(nationalApprover());

        AlertWorkflowDTO result = service.approve(alert.getId(), null);

        assertEquals(AlertStatus.APPROVED, result.status());
        assertEquals(List.of(AlertAction.APPROVED, AlertAction.RELEASED), recordedActions());
        verify(events, times(1)).publishEvent(new AlertReleasedEvent(alert.getId()));
    }

    @Test
    @DisplayName("a normal national alert moves on to the province pool and is not released")
    void nationalApprovalHandsOverToTheProvince() {
        DisasterAlert alert = submittedNationalAlert();
        approveAs(alert, nationalReviewer());
        stored(alert);
        signIn(nationalApprover());

        AlertWorkflowDTO result = service.approve(alert.getId(), null);

        assertEquals(AlertStatus.WAITING_FOR_APPROVER, result.status());
        assertEquals(List.of(3), result.activeStepOrders());
        assertEquals("province-approver", result.steps().get(2).assignee().getId());
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("the national approver can release at once when the Drawer asked for immediate release")
    void nationalApproverReleasesNowWhenTheDrawerAsked() {
        DisasterAlert alert = submittedNationalAlert();
        alert.setImmediateRequested(true);
        approveAs(alert, nationalReviewer());
        stored(alert);
        signIn(nationalApprover());

        assertTrue(service.workflow(alert.getId()).allowedActions().contains("RELEASE_NOW"));
        AlertWorkflowDTO result = service.approve(alert.getId(), null, true);

        assertEquals(AlertStatus.APPROVED, result.status());
        assertTrue(alert.isImmediate());
        assertTrue(alert.getChain().stream().allMatch(step -> step.getLevel() == AdministrativeScope.NATIONAL));
        assertEquals(List.of(AlertAction.IMMEDIATE_CHANGED, AlertAction.APPROVED, AlertAction.RELEASED), recordedActions());
        verify(events, times(1)).publishEvent(new AlertReleasedEvent(alert.getId()));
    }

    @Test
    @DisplayName("choosing the normal route keeps the province and district approvals")
    void nationalApproverKeepsTheNormalRoute() {
        DisasterAlert alert = submittedNationalAlert();
        alert.setImmediateRequested(true);
        approveAs(alert, nationalReviewer());
        stored(alert);
        signIn(nationalApprover());

        AlertWorkflowDTO result = service.approve(alert.getId(), null, false);

        assertEquals(AlertStatus.WAITING_FOR_APPROVER, result.status());
        assertEquals(List.of(3), result.activeStepOrders());
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("release now is refused when the Drawer did not ask for it")
    void releaseNowNeedsTheDrawersRequest() {
        DisasterAlert alert = submittedNationalAlert();
        approveAs(alert, nationalReviewer());
        stored(alert);
        signIn(nationalApprover());

        assertFalse(service.workflow(alert.getId()).allowedActions().contains("RELEASE_NOW"));
        assertEquals(ErrorCode.INVALID_ALERT_STATE, assertThrows(ApiException.class,
                () -> service.approve(alert.getId(), null, true)).getErrorCode());
    }

    @Test
    @DisplayName("the reviewer is not offered release now")
    void reviewerIsNotOfferedReleaseNow() {
        DisasterAlert alert = submittedNationalAlert();
        alert.setImmediateRequested(true);
        stored(alert);
        signIn(nationalReviewer());

        assertFalse(service.workflow(alert.getId()).allowedActions().contains("RELEASE_NOW"));
    }

    @Test
    @DisplayName("a revision request records who is now responsible")
    void revisionRecordsResponsiblePerson() {
        DisasterAlert alert = submittedNationalAlert();
        approveAs(alert, nationalReviewer());
        stored(alert);
        signIn(nationalApprover());

        AlertWorkflowDTO result = service.requestRevision(alert.getId(), "Add the second river basin");

        AlertApprovalRecord record = recordedWith(AlertAction.REVISION_REQUESTED);
        assertEquals("national-reviewer", record.getResponsibleId());
        assertEquals("Add the second river basin", record.getNote());
        assertEquals("national-reviewer", result.revisionResponsible().getId());
        assertEquals(AlertStatus.REVISION_REQUESTED, result.status());
    }

    @Test
    @DisplayName("when an officer switches to away their pending steps go back to the pool")
    void awayOfficerReleasesTheirSteps() {
        DisasterAlert alert = submittedNationalAlert();
        User reviewer = nationalReviewer();
        User colleague = officer("second-reviewer", Role.REVIEWER, AdministrativeScope.NATIONAL, null, null);
        when(approvalPool.alertsAssignedTo("national-reviewer")).thenReturn(List.of(alert));
        when(approvalPool.pickFor(any(ApprovalStep.class), any(DisasterAlert.class))).thenReturn(Optional.of(colleague));

        service.releaseStepsOf(reviewer);

        assertEquals("second-reviewer", alert.getChain().get(0).getAssignee().getId());
        assertEquals(List.of(AlertAction.UNASSIGNED, AlertAction.ASSIGNED), recordedActions());
        assertFalse(AlertWorkflow.isTurnOf(alert, reviewer));
    }

    @Test
    @DisplayName("only the national admin decides that an alert is immediate")
    void onlyNationalAdminSetsImmediate() {
        DisasterAlert alert = stored(submittedNationalAlert());

        signIn(provinceAdmin());
        assertThrows(ApiException.class, () -> service.changeImmediate(alert.getId(), true));
        signIn(nationalApprover());
        assertEquals(ErrorCode.ACCESS_DENIED, assertThrows(ApiException.class,
                () -> service.changeImmediate(alert.getId(), true)).getErrorCode());

        signIn(nationalAdmin());
        AlertWorkflowDTO result = service.changeImmediate(alert.getId(), true);

        assertTrue(result.immediate());
        assertEquals(2, result.steps().size());
        assertEquals(AlertAction.IMMEDIATE_CHANGED, lastRecord().getAction());
    }

    @Test
    @DisplayName("an officer outside the alert's area cannot open it")
    void alertOutsideAreaIsHidden() {
        DisasterAlert alert = stored(submittedProvinceAlert());
        signIn(officer("galle-admin", Role.DISTRICT_ADMIN, null, SOUTHERN, GALLE));

        ApiException thrown = assertThrows(ApiException.class, () -> service.workflow(alert.getId()));

        assertEquals(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE, thrown.getErrorCode());
    }

    @Test
    @DisplayName("the viewer is told whether it is their turn and what they may do")
    void workflowShowsTurnAndActions() {
        DisasterAlert alert = stored(submittedNationalAlert());

        signIn(nationalReviewer());
        AlertWorkflowDTO forReviewer = service.workflow(alert.getId());
        assertTrue(forReviewer.myTurn());
        assertEquals(1, forReviewer.myStepOrder());
        assertEquals(List.of("APPROVE", "REQUEST_REVISION", "REJECT"), forReviewer.allowedActions());

        signIn(nationalApprover());
        AlertWorkflowDTO forApprover = service.workflow(alert.getId());
        assertFalse(forApprover.myTurn());
        assertTrue(forApprover.allowedActions().isEmpty());

        signIn(nationalAdmin());
        AlertWorkflowDTO forAdmin = service.workflow(alert.getId());
        assertFalse(forAdmin.myTurn());
        assertEquals(List.of("ASSIGN", "CHANGE_IMMEDIATE"), forAdmin.allowedActions());
    }

    @Test
    @DisplayName("a DS admin acknowledges a released alert once, and it is a receipt only")
    void acknowledgeIsAReceipt() {
        DisasterAlert alert = releasedNationalAlert();
        signIn(divisionAdmin("ds-admin", WESTERN, KALUTARA, "ds-1"));
        when(acknowledgementRepository.existsByAlertIdAndUserId(alert.getId(), "ds-admin")).thenReturn(false);

        service.acknowledge(alert.getId());

        ArgumentCaptor<AlertAcknowledgement> receipt = ArgumentCaptor.forClass(AlertAcknowledgement.class);
        verify(acknowledgementRepository).insert(receipt.capture());
        assertEquals("ds-admin@gov.lk", receipt.getValue().getEmail());
        assertEquals("ds-1", receipt.getValue().getDsDivisionId());
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
        assertEquals(AlertAction.ACKNOWLEDGED, lastRecord().getAction());
    }

    @Test
    @DisplayName("head office acknowledges a released province alert but does not approve it")
    void headOfficeAcknowledgesProvinceAlert() {
        DisasterAlert alert = submittedProvinceAlert();
        approveAs(alert, provinceReviewer());
        approveAs(alert, provinceApprover());
        approveAs(alert, districtApprover());
        stored(alert);
        signIn(nationalAdmin());

        AlertWorkflowDTO before = service.workflow(alert.getId());
        assertEquals(List.of("ACKNOWLEDGE"), before.allowedActions());
        service.acknowledge(alert.getId());

        ArgumentCaptor<AlertAcknowledgement> receipt = ArgumentCaptor.forClass(AlertAcknowledgement.class);
        verify(acknowledgementRepository).insert(receipt.capture());
        assertEquals(Role.ADMIN, receipt.getValue().getRole());
        assertTrue(alert.getChain().stream().noneMatch(step -> step.getLevel() == AdministrativeScope.NATIONAL));
    }

    @Test
    @DisplayName("head office does not acknowledge its own national alerts")
    void headOfficeDoesNotAcknowledgeNationalAlert() {
        DisasterAlert alert = releasedNationalAlert();
        signIn(nationalAdmin());

        assertEquals(ErrorCode.ACCESS_DENIED, assertThrows(ApiException.class,
                () -> service.acknowledge(alert.getId())).getErrorCode());
    }

    @Test
    @DisplayName("a DS admin cannot open or acknowledge an alert that is not released")
    void cannotAcknowledgeBeforeRelease() {
        DisasterAlert alert = stored(submittedNationalAlert());
        signIn(divisionAdmin("ds-admin", WESTERN, KALUTARA, "ds-1"));

        ApiException thrown = assertThrows(ApiException.class, () -> service.acknowledge(alert.getId()));

        assertEquals(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE, thrown.getErrorCode());
        verify(acknowledgementRepository, never()).insert(any());
    }

    @Test
    @DisplayName("head office sees which DS admins have and have not acknowledged")
    void acknowledgementListShowsPending() {
        DisasterAlert alert = releasedNationalAlert();
        User acknowledged = divisionAdmin("ds-a", WESTERN, KALUTARA, "ds-1");
        User waiting = divisionAdmin("ds-b", WESTERN, KALUTARA, "ds-2");
        when(officerDirectory.activeOfficersInDistricts(Role.DIVISION_ADMIN, alert.getAffectedDistrictIds()))
                .thenReturn(List.of(acknowledged, waiting));
        when(acknowledgementRepository.findByAlertIdOrderByAtAsc(alert.getId())).thenReturn(List.of(
                AlertAcknowledgement.builder().alertId(alert.getId()).userId("ds-a").email("ds-a@gov.lk")
                        .at(Instant.now()).build()));
        signIn(nationalAdmin());

        AlertWorkflowDTO result = service.workflow(alert.getId());

        assertEquals(2, result.acknowledgements().size());
        assertTrue(result.acknowledgements().get(0).acknowledged());
        assertFalse(result.acknowledgements().get(1).acknowledged());
        assertEquals("ds-b@gov.lk", result.acknowledgements().get(1).email());
    }

    @Test
    @DisplayName("only a drawer of the creating team can submit")
    void onlyTeamDrawerSubmits() {
        DisasterAlert draft = stored(draftBy(provinceDrawer(), List.of(KALUTARA)));
        signIn(nationalDrawer());

        ApiException thrown = assertThrows(ApiException.class, () -> service.submit(draft.getId()));

        assertEquals(ErrorCode.ACCESS_DENIED, thrown.getErrorCode());
        assertEquals(AlertStatus.DRAFT, draft.getStatus());
    }

    private List<User> poolMembers() {
        return List.of(nationalReviewer(), nationalApprover(), provinceReviewer(), provinceApprover(),
                districtReviewer(), districtApprover());
    }

    private DisasterAlert releasedNationalAlert() {
        DisasterAlert alert = submittedImmediateNationalAlert();
        approveAs(alert, nationalReviewer());
        approveAs(alert, nationalApprover());
        return stored(alert);
    }

    private DisasterAlert stored(DisasterAlert alert) {
        when(alertRepository.findById(alert.getId())).thenReturn(Optional.of(alert));
        return alert;
    }

    private void signIn(User user) {
        when(session.getCurrentUser()).thenReturn(user);
        when(session.getCurrentUserId()).thenReturn(user.getId());
    }

    private List<AlertAction> recordedActions() {
        return allRecords().stream().map(AlertApprovalRecord::getAction).toList();
    }

    private AlertApprovalRecord recordedWith(AlertAction action) {
        return allRecords().stream().filter(record -> record.getAction() == action).findFirst().orElseThrow();
    }

    private AlertApprovalRecord lastRecord() {
        List<AlertApprovalRecord> records = allRecords();
        return records.get(records.size() - 1);
    }

    private List<AlertApprovalRecord> allRecords() {
        ArgumentCaptor<AlertApprovalRecord> records = ArgumentCaptor.forClass(AlertApprovalRecord.class);
        verify(recordRepository, atLeastOnce()).insert(records.capture());
        return records.getAllValues();
    }
}
