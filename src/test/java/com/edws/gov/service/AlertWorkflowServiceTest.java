package com.edws.gov.service;

import com.edws.gov.dto.alert.AlertWorkflowDTO;
import com.edws.gov.entity.AlertAcknowledgement;
import com.edws.gov.entity.AlertApprovalRecord;
import com.edws.gov.entity.DisasterAlert;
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

import java.util.List;
import java.util.Optional;

import static com.edws.gov.workflow.WorkflowFixtures.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
    @Mock private ImpactService impactService;
    @Mock private SessionContext session;
    @Mock private ApplicationEventPublisher events;

    private AlertWorkflowService service;

    @BeforeEach
    void setUp() {
        service = new AlertWorkflowService(alertRepository, recordRepository, acknowledgementRepository,
                provinceRepository, districtRepository, officerDirectory, impactService, session, events);
        when(impactService.summaryFor(any(DisasterAlert.class))).thenReturn(new com.edws.gov.entity.ImpactSummary(
                12.5, 40, java.util.Map.of("HOUSE", 40L), 35, 140, java.time.Instant.now()));
        when(alertRepository.save(any(DisasterAlert.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(recordRepository.findByAlertIdOrderByAtAsc(anyString())).thenReturn(List.of());
        when(acknowledgementRepository.findByAlertIdOrderByAtAsc(anyString())).thenReturn(List.of());
    }

    @Test
    @DisplayName("every decision is written to the approval record with name, email, role and level")
    void decisionsAreRecorded() {
        DisasterAlert alert = stored(submittedNationalAlert());
        signIn(nationalReviewer());

        service.approve(alert.getId(), "Checked against gauge readings");

        AlertApprovalRecord record = lastRecord();
        assertEquals(AlertAction.REVIEWED, record.getAction());
        assertEquals("national-reviewer", record.getActorId());
        assertEquals("national-reviewer@gov.lk", record.getActorEmail());
        assertEquals(Role.REVIEWER, record.getActorRole());
        assertEquals(AdministrativeScope.NATIONAL, record.getActorLevel());
        assertEquals("Checked against gauge readings", record.getNote());
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("the final approval releases the alert and announces it exactly once")
    void finalApprovalReleases() {
        DisasterAlert alert = submittedNationalAlert();
        AlertWorkflow.approve(alert, nationalReviewer(), null);
        stored(alert);
        signIn(nationalAdmin());

        AlertWorkflowDTO result = service.approve(alert.getId(), null);

        assertEquals(AlertStatus.APPROVED, result.status());
        ArgumentCaptor<AlertApprovalRecord> records = ArgumentCaptor.forClass(AlertApprovalRecord.class);
        verify(recordRepository, times(2)).insert(records.capture());
        assertEquals(List.of(AlertAction.APPROVED, AlertAction.RELEASED),
                records.getAllValues().stream().map(AlertApprovalRecord::getAction).toList());
        verify(events, times(1)).publishEvent(new AlertReleasedEvent(alert.getId()));
    }

    @Test
    @DisplayName("a province alert approved only by the province admin is not released")
    void missingApprovalDoesNotRelease() {
        DisasterAlert alert = submittedProvinceAlert();
        AlertWorkflow.approve(alert, provinceReviewer(), null);
        stored(alert);
        signIn(provinceAdmin());

        AlertWorkflowDTO result = service.approve(alert.getId(), null);

        assertEquals(AlertStatus.WAITING_FOR_APPROVER, result.status());
        assertEquals(3, result.currentStepOrder());
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("a revision request records who is now responsible")
    void revisionRecordsResponsiblePerson() {
        DisasterAlert alert = submittedNationalAlert();
        AlertWorkflow.approve(alert, nationalReviewer(), null);
        stored(alert);
        signIn(nationalAdmin());

        AlertWorkflowDTO result = service.requestRevision(alert.getId(), "Add the second river basin");

        AlertApprovalRecord record = lastRecord();
        assertEquals(AlertAction.REVISION_REQUESTED, record.getAction());
        assertEquals("national-reviewer", record.getResponsibleId());
        assertEquals("Add the second river basin", record.getNote());
        assertEquals("national-reviewer", result.revisionResponsible().getId());
        assertEquals(AlertStatus.REVISION_REQUESTED, result.status());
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
        assertEquals(List.of("APPROVE", "REQUEST_REVISION", "REJECT"), forReviewer.allowedActions());

        signIn(nationalAdmin());
        AlertWorkflowDTO forAdmin = service.workflow(alert.getId());
        assertFalse(forAdmin.myTurn());
        assertTrue(forAdmin.allowedActions().isEmpty());
    }

    @Test
    @DisplayName("a DS admin acknowledges a released alert once, and it is a receipt only")
    void acknowledgeIsAReceipt() {
        DisasterAlert alert = releasedNationalAlert();
        User dsAdmin = divisionAdmin("ds-admin", WESTERN, KALUTARA, "ds-1");
        signIn(dsAdmin);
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
    @DisplayName("a DS admin cannot open or acknowledge an alert that is not released")
    void cannotAcknowledgeBeforeRelease() {
        DisasterAlert alert = submittedNationalAlert();
        stored(alert);
        User dsAdmin = divisionAdmin("ds-admin", WESTERN, KALUTARA, "ds-1");
        signIn(dsAdmin);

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
                        .at(java.time.Instant.now()).build()));
        signIn(nationalAdmin());

        AlertWorkflowDTO result = service.workflow(alert.getId());

        assertEquals(2, result.acknowledgements().size());
        assertTrue(result.acknowledgements().get(0).acknowledged());
        assertFalse(result.acknowledgements().get(1).acknowledged());
        assertEquals("ds-b@gov.lk", result.acknowledgements().get(1).email());
    }

    @Test
    @DisplayName("a district admin may ask head office to revise a released national alert without changing its status")
    void headOfficeRevisionRequest() {
        DisasterAlert alert = releasedNationalAlert();
        signIn(districtAdmin());

        service.requestHeadOfficeRevision(alert.getId(), "Coverage should include Beruwala");

        assertEquals(AlertAction.HEAD_OFFICE_REVISION_REQUESTED, lastRecord().getAction());
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
        verify(alertRepository, never()).save(any(DisasterAlert.class));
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

    @Test
    @DisplayName("submitting builds the chain and lists the officers who can act, never the creator")
    void submitBuildsChainWithCandidates() {
        DisasterAlert draft = stored(draftBy(nationalDrawer(), List.of(KALUTARA)));
        User creatorAlsoListed = nationalReviewer();
        creatorAlsoListed.setId("national-drawer");
        when(officerDirectory.activeOfficers(Role.REVIEWER, AdministrativeScope.NATIONAL, null, null))
                .thenReturn(List.of(nationalReviewer(), creatorAlsoListed));
        when(officerDirectory.activeOfficers(Role.ADMIN, AdministrativeScope.NATIONAL, null, null))
                .thenReturn(List.of(nationalAdmin()));
        signIn(nationalDrawer());

        DisasterAlert submitted = service.submit(draft.getId());

        assertEquals(AlertStatus.PENDING, submitted.getStatus());
        assertEquals(2, submitted.getChain().size());
        assertEquals(List.of("national-reviewer"),
                submitted.getChain().get(0).getCandidates().stream().map(person -> person.getId()).toList());
        assertEquals(AlertAction.SUBMITTED, lastRecord().getAction());
        assertEquals(140, submitted.getEstimatedPopulation());
        assertEquals(35, submitted.getImpact().getHouseholds());
    }

    private DisasterAlert releasedNationalAlert() {
        DisasterAlert alert = submittedNationalAlert();
        AlertWorkflow.approve(alert, nationalReviewer(), null);
        AlertWorkflow.approve(alert, nationalAdmin(), null);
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

    private AlertApprovalRecord lastRecord() {
        ArgumentCaptor<AlertApprovalRecord> records = ArgumentCaptor.forClass(AlertApprovalRecord.class);
        verify(recordRepository, org.mockito.Mockito.atLeastOnce()).insert(records.capture());
        return records.getValue();
    }
}
