package com.edws.gov.workflow;

import com.edws.gov.entity.ApprovalStep;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.StepPerson;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.StepStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.workflow.AlertWorkflow.RelatedDistrict;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.edws.gov.workflow.WorkflowFixtures.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertWorkflowTest {

    private static final RelatedDistrict GALLE_DISTRICT = new RelatedDistrict(GALLE, "Galle", SOUTHERN, "Southern");

    @Test
    @DisplayName("a national alert in the normal flow goes on to each affected province and then its districts")
    void nationalNormalChain() {
        List<ApprovalStep> chain = AlertWorkflow.buildChain(AdministrativeScope.NATIONAL, false, false, null,
                List.of(KALUTARA_DISTRICT, COLOMBO_DISTRICT, GALLE_DISTRICT));

        assertEquals(List.of("REVIEWER@NATIONAL", "APPROVER@NATIONAL",
                "APPROVER@PROVINCE", "APPROVER@DISTRICT", "APPROVER@DISTRICT",
                "APPROVER@PROVINCE", "APPROVER@DISTRICT"), rolesOf(chain));
        assertEquals(WESTERN, chain.get(2).getProvinceId());
        assertEquals(2, chain.get(2).getDependsOn());
        assertEquals(3, chain.get(3).getDependsOn());
        assertEquals(3, chain.get(4).getDependsOn());
        assertEquals(SOUTHERN, chain.get(5).getProvinceId());
        assertEquals(2, chain.get(5).getDependsOn());
        assertEquals(GALLE, chain.get(6).getDistrictId());
        assertEquals(6, chain.get(6).getDependsOn());
    }

    @Test
    @DisplayName("an immediate national alert needs only the national reviewer and approver")
    void nationalImmediateChain() {
        List<ApprovalStep> chain = AlertWorkflow.buildChain(
                AdministrativeScope.NATIONAL, false, true, null, List.of(KALUTARA_DISTRICT));

        assertEquals(List.of("REVIEWER@NATIONAL", "APPROVER@NATIONAL"), rolesOf(chain));
    }

    @Test
    @DisplayName("a province alert needs the province approver and each related district approver")
    void provinceChain() {
        List<ApprovalStep> chain = AlertWorkflow.buildChain(AdministrativeScope.PROVINCE, false, false,
                new RelatedDistrict(null, null, WESTERN, "Western"), List.of(KALUTARA_DISTRICT, COLOMBO_DISTRICT));

        assertEquals(List.of("REVIEWER@PROVINCE", "APPROVER@PROVINCE",
                "APPROVER@DISTRICT", "APPROVER@DISTRICT"), rolesOf(chain));
        assertEquals(KALUTARA, chain.get(2).getDistrictId());
        assertEquals(COLOMBO, chain.get(3).getDistrictId());
    }

    @Test
    @DisplayName("a district alert needs the district approver and then the province approver")
    void districtChain() {
        List<ApprovalStep> chain = AlertWorkflow.buildChain(
                AdministrativeScope.DISTRICT, false, false, KALUTARA_DISTRICT, List.of(KALUTARA_DISTRICT));

        assertEquals(List.of("REVIEWER@DISTRICT", "APPROVER@DISTRICT", "APPROVER@PROVINCE"), rolesOf(chain));
        assertEquals(WESTERN, chain.get(2).getProvinceId());
    }

    @Test
    @DisplayName("an island-wide emergency goes straight to the national approver")
    void islandWideChain() {
        List<ApprovalStep> chain = AlertWorkflow.buildChain(
                AdministrativeScope.DISTRICT, true, false, KALUTARA_DISTRICT, List.of());

        assertEquals(List.of("APPROVER@NATIONAL"), rolesOf(chain));
    }

    @Test
    @DisplayName("an immediate national alert is released as soon as the national approver approves")
    void immediateAlertReleasesOnNationalApproval() {
        DisasterAlert alert = submittedImmediateNationalAlert();
        assertEquals(AlertStatus.PENDING, alert.getStatus());

        approveAs(alert, nationalReviewer());
        assertEquals(AlertStatus.PENDING, alert.getStatus());
        assertNull(alert.getReleasedAt());

        approveAs(alert, nationalApprover());
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
        assertNotNull(alert.getReleasedAt());
    }

    @Test
    @DisplayName("a normal national alert is not released until the province and the district have approved")
    void normalNationalAlertNeedsEveryLevel() {
        DisasterAlert alert = submittedNationalAlert();
        approveAs(alert, nationalReviewer());
        approveAs(alert, nationalApprover());

        assertEquals(AlertStatus.WAITING_FOR_APPROVER, alert.getStatus());
        assertNull(alert.getReleasedAt());
        assertFalse(AlertWorkflow.isTurnOf(alert, districtApprover()));

        approveAs(alert, provinceApprover());
        assertEquals(AlertStatus.WAITING_FOR_APPROVER, alert.getStatus());
        assertNull(alert.getReleasedAt());

        approveAs(alert, districtApprover());
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
        assertNotNull(alert.getReleasedAt());
    }

    @Test
    @DisplayName("provinces work in parallel and a district waits only for its own province")
    void provincesAreIndependent() {
        DisasterAlert alert = draftBy(nationalDrawer(), List.of(KALUTARA, GALLE));
        AlertWorkflow.submit(alert, AlertWorkflow.buildChain(AdministrativeScope.NATIONAL, false, false, null,
                List.of(KALUTARA_DISTRICT, GALLE_DISTRICT)));
        assignPool(alert);
        approveAs(alert, nationalReviewer());
        approveAs(alert, nationalApprover());

        assertEquals(2, AlertWorkflow.activeSteps(alert).size());
        approveAs(alert, provinceApprover());

        assertTrue(AlertWorkflow.isTurnOf(alert, districtApprover()));
        ApprovalStep galle = alert.getChain().stream()
                .filter(step -> GALLE.equals(step.getDistrictId())).findFirst().orElseThrow();
        assertEquals(StepStatus.WAITING, galle.getStatus());
        assertNull(alert.getReleasedAt());
    }

    @Test
    @DisplayName("a province alert is not released until the district approver has also approved")
    void provinceAlertCannotReleaseWithMissingApproval() {
        DisasterAlert alert = submittedProvinceAlert();
        approveAs(alert, provinceReviewer());
        approveAs(alert, provinceApprover());

        assertEquals(AlertStatus.WAITING_FOR_APPROVER, alert.getStatus());
        assertNull(alert.getReleasedAt());

        ApiException secondTry = assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, provinceApprover(), null));
        assertEquals(ErrorCode.NOT_YOUR_TURN, secondTry.getErrorCode());

        approveAs(alert, districtApprover());
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
    }

    @Test
    @DisplayName("a district alert is not released until the province approver has also approved")
    void districtAlertCannotReleaseWithMissingApproval() {
        DisasterAlert alert = submittedDistrictAlert();
        approveAs(alert, districtReviewer());
        approveAs(alert, districtApprover());

        assertEquals(AlertStatus.WAITING_FOR_APPROVER, alert.getStatus());
        assertNull(alert.getReleasedAt());

        approveAs(alert, provinceApprover());
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
    }

    @Test
    @DisplayName("an approver cannot approve before the reviewer has passed the alert up")
    void stepsCannotBeSkipped() {
        DisasterAlert alert = submittedNationalAlert();

        ApiException thrown = assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, nationalApprover(), null));

        assertEquals(ErrorCode.NOT_YOUR_TURN, thrown.getErrorCode());
        assertEquals(AlertStatus.PENDING, alert.getStatus());
    }

    @Test
    @DisplayName("only the approver the pool assigned can act, not another member of the pool")
    void onlyTheAssigneeActs() {
        DisasterAlert alert = submittedNationalAlert();
        User otherReviewer = officer("second-reviewer", Role.REVIEWER, AdministrativeScope.NATIONAL, null, null);

        ApiException thrown = assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, otherReviewer, null));

        assertEquals(ErrorCode.NOT_YOUR_TURN, thrown.getErrorCode());
    }

    @Test
    @DisplayName("an admin does not approve while an approver is assigned")
    void adminDoesNotApproveAnAssignedStep() {
        DisasterAlert alert = submittedNationalAlert();

        assertFalse(AlertWorkflow.isTurnOf(alert, nationalAdmin()));
        assertEquals(ErrorCode.NOT_YOUR_TURN, assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, nationalAdmin(), null)).getErrorCode());
    }

    @Test
    @DisplayName("when nobody in the pool is assigned, the admin of that level may approve")
    void adminApprovesAnUnassignedStep() {
        DisasterAlert alert = submittedImmediateNationalAlert();
        approveAs(alert, nationalReviewer());
        ApprovalStep approval = activeStepAt(alert, AdministrativeScope.NATIONAL);
        AlertWorkflow.assign(alert, approval, null);

        assertTrue(AlertWorkflow.isTurnOf(alert, nationalAdmin()));
        assertFalse(AlertWorkflow.isTurnOf(alert, provinceAdmin()));
        AlertWorkflow.approve(alert, nationalAdmin(), "No approver was available");

        assertEquals(AlertStatus.APPROVED, alert.getStatus());
        assertEquals("national-admin", approval.getActedBy().getId());
    }

    @Test
    @DisplayName("the creator can never be assigned to, review or approve their own alert")
    void creatorCannotApprove() {
        DisasterAlert alert = submittedNationalAlert();
        User creator = nationalReviewer();
        creator.setId(alert.getCreatedById());
        ApprovalStep review = activeStepAt(alert, AdministrativeScope.NATIONAL);

        assertEquals(ErrorCode.SELF_APPROVAL, assertThrows(ApiException.class,
                () -> AlertWorkflow.assign(alert, review, StepPerson.of(creator))).getErrorCode());
        assertEquals(ErrorCode.SELF_APPROVAL, assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, creator, null)).getErrorCode());
        assertFalse(AlertWorkflow.isTurnOf(alert, creator));
    }

    @Test
    @DisplayName("a revision asked by the reviewer returns the alert to the drawer")
    void reviewerRevisionGoesToDrawer() {
        DisasterAlert alert = submittedNationalAlert();

        StepPerson responsible = AlertWorkflow.requestRevision(alert, nationalReviewer(), "Polygon misses the river bank");

        assertEquals("national-drawer", responsible.getId());
        assertEquals(AlertStatus.REVISION_REQUESTED, alert.getStatus());
        assertTrue(AlertWorkflow.isReturnedToDrawer(alert));
        assertEquals("Polygon misses the river bank", alert.getRevisionNote());
        assertEquals("national-reviewer", alert.getRevisionRequestedBy().getId());
        assertFalse(AlertWorkflow.isTurnOf(alert, nationalReviewer()));
    }

    @Test
    @DisplayName("a revision asked by the approver makes the reviewer who passed it responsible")
    void approverRevisionGoesToPreviousPerson() {
        DisasterAlert alert = submittedNationalAlert();
        approveAs(alert, nationalReviewer());

        StepPerson responsible = AlertWorkflow.requestRevision(alert, nationalApprover(), "Severity looks too low");

        assertEquals("national-reviewer", responsible.getId());
        assertEquals(AlertStatus.REVISION_REQUESTED, alert.getStatus());
        assertEquals(StepStatus.REVISION_REQUESTED, alert.getChain().get(0).getStatus());
        assertEquals(StepStatus.WAITING, alert.getChain().get(1).getStatus());
        assertTrue(AlertWorkflow.isTurnOf(alert, nationalReviewer()));
        assertFalse(AlertWorkflow.isTurnOf(alert, nationalApprover()));
    }

    @Test
    @DisplayName("a revision asked by a province approver goes back to the national approver who approved")
    void provinceRevisionGoesToNationalApprover() {
        DisasterAlert alert = submittedNationalAlert();
        approveAs(alert, nationalReviewer());
        approveAs(alert, nationalApprover());

        StepPerson responsible = AlertWorkflow.requestRevision(alert, provinceApprover(), "Add Agalawatta");

        assertEquals("national-approver", responsible.getId());
        assertTrue(AlertWorkflow.isTurnOf(alert, nationalApprover()));
        approveAs(alert, nationalApprover());
        assertTrue(AlertWorkflow.isTurnOf(alert, provinceApprover()));
    }

    @Test
    @DisplayName("after it returns to the drawer the alert must pass every step again before it is released")
    void revisionRestartsTheChain() {
        DisasterAlert alert = submittedImmediateNationalAlert();
        approveAs(alert, nationalReviewer());
        AlertWorkflow.requestRevision(alert, nationalApprover(), "Severity looks too low");
        AlertWorkflow.requestRevision(alert, nationalReviewer(), "Drawer to raise severity");
        assertTrue(AlertWorkflow.isReturnedToDrawer(alert));

        AlertWorkflow.submit(alert, AlertWorkflow.buildChain(
                AdministrativeScope.NATIONAL, false, true, null, List.of(KALUTARA_DISTRICT)));
        assignPool(alert);
        assertEquals(AlertStatus.PENDING, alert.getStatus());
        assertNull(alert.getRevisionNote());

        assertEquals(ErrorCode.NOT_YOUR_TURN, assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, nationalApprover(), null)).getErrorCode());

        approveAs(alert, nationalReviewer());
        approveAs(alert, nationalApprover());
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
    }

    @Test
    @DisplayName("a revision request must say what is needed")
    void revisionNeedsNote() {
        DisasterAlert alert = submittedNationalAlert();

        ApiException thrown = assertThrows(ApiException.class,
                () -> AlertWorkflow.requestRevision(alert, nationalReviewer(), "  "));

        assertEquals(ErrorCode.INVALID_PARAMETER, thrown.getErrorCode());
        assertEquals(AlertStatus.PENDING, alert.getStatus());
    }

    @Test
    @DisplayName("rejecting needs a reason and ends the alert")
    void rejectEndsTheAlert() {
        DisasterAlert alert = submittedNationalAlert();

        assertEquals(ErrorCode.INVALID_PARAMETER, assertThrows(ApiException.class,
                () -> AlertWorkflow.reject(alert, nationalReviewer(), null)).getErrorCode());

        AlertWorkflow.reject(alert, nationalReviewer(), "Duplicate of DMC/2026/FL/0007");
        assertEquals(AlertStatus.REJECTED, alert.getStatus());
        assertEquals("national-reviewer", alert.getRejectedBy().getId());

        assertEquals(ErrorCode.INVALID_ALERT_STATE, assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, nationalReviewer(), null)).getErrorCode());
    }

    @Test
    @DisplayName("a released alert cannot be approved, revised or rejected again")
    void releasedAlertIsFinal() {
        DisasterAlert alert = submittedImmediateNationalAlert();
        approveAs(alert, nationalReviewer());
        approveAs(alert, nationalApprover());

        assertEquals(ErrorCode.INVALID_ALERT_STATE, assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, nationalApprover(), null)).getErrorCode());
        assertEquals(ErrorCode.INVALID_ALERT_STATE, assertThrows(ApiException.class,
                () -> AlertWorkflow.reject(alert, nationalApprover(), "too late")).getErrorCode());
        assertEquals(ErrorCode.INVALID_ALERT_STATE, assertThrows(ApiException.class,
                () -> AlertWorkflow.requestRevision(alert, nationalApprover(), "too late")).getErrorCode());
    }

    @Test
    @DisplayName("an alert that is already in review cannot be submitted again")
    void cannotResubmitWhileInReview() {
        DisasterAlert alert = submittedNationalAlert();

        ApiException thrown = assertThrows(ApiException.class, () -> AlertWorkflow.submit(alert,
                AlertWorkflow.buildChain(AdministrativeScope.NATIONAL, false, false, null, List.of(KALUTARA_DISTRICT))));

        assertEquals(ErrorCode.INVALID_ALERT_STATE, thrown.getErrorCode());
    }

    @Test
    @DisplayName("an island-wide emergency is released by the national approver alone")
    void islandWideReleasedByNationalApprover() {
        DisasterAlert alert = draftBy(districtDrawer(), List.of());
        alert.setIslandWide(true);
        AlertWorkflow.submit(alert, AlertWorkflow.buildChain(
                AdministrativeScope.DISTRICT, true, false, KALUTARA_DISTRICT, List.of()));
        assignPool(alert);

        assertFalse(AlertWorkflow.isTurnOf(alert, districtApprover()));
        approveAs(alert, nationalApprover());

        assertEquals(AlertStatus.APPROVED, alert.getStatus());
    }

    @Test
    @DisplayName("the national admin can make an alert immediate before the national approval, removing the lower steps")
    void switchToImmediateBeforeNationalApproval() {
        DisasterAlert alert = submittedNationalAlert();
        approveAs(alert, nationalReviewer());

        AlertWorkflow.changeImmediate(alert, true, AlertWorkflow.buildChain(
                AdministrativeScope.NATIONAL, false, true, null, List.of(KALUTARA_DISTRICT)));

        assertTrue(alert.isImmediate());
        assertEquals(List.of("REVIEWER@NATIONAL", "APPROVER@NATIONAL"), rolesOf(alert.getChain()));
        approveAs(alert, nationalApprover());
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
    }

    @Test
    @DisplayName("once the national approval is given the alert cannot be switched to immediate to skip a district")
    void cannotSwitchToImmediateAfterNationalApproval() {
        DisasterAlert alert = submittedNationalAlert();
        approveAs(alert, nationalReviewer());
        approveAs(alert, nationalApprover());

        ApiException thrown = assertThrows(ApiException.class, () -> AlertWorkflow.changeImmediate(alert, true,
                AlertWorkflow.buildChain(AdministrativeScope.NATIONAL, false, true, null, List.of(KALUTARA_DISTRICT))));

        assertEquals(ErrorCode.INVALID_ALERT_STATE, thrown.getErrorCode());
        assertFalse(alert.isImmediate());
        assertNull(alert.getReleasedAt());
    }

    @Test
    @DisplayName("only a national area alert has an immediate switch")
    void provinceAlertHasNoImmediateSwitch() {
        DisasterAlert alert = submittedProvinceAlert();

        assertEquals(ErrorCode.INVALID_ALERT_STATE, assertThrows(ApiException.class,
                () -> AlertWorkflow.changeImmediate(alert, true, List.of())).getErrorCode());
    }
}
