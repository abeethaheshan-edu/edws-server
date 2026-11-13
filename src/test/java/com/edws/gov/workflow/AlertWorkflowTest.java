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

    @Test
    @DisplayName("a national alert needs the national reviewer and the national admin only")
    void nationalChain() {
        List<ApprovalStep> chain = AlertWorkflow.buildChain(
                AdministrativeScope.NATIONAL, false, null, List.of(KALUTARA_DISTRICT, COLOMBO_DISTRICT));

        assertEquals(List.of("REVIEWER@NATIONAL", "ADMIN@NATIONAL"), rolesOf(chain));
    }

    @Test
    @DisplayName("a province alert needs the province admin and each related district admin")
    void provinceChain() {
        List<ApprovalStep> chain = AlertWorkflow.buildChain(AdministrativeScope.PROVINCE, false,
                new RelatedDistrict(null, null, WESTERN, "Western"), List.of(KALUTARA_DISTRICT, COLOMBO_DISTRICT));

        assertEquals(List.of("REVIEWER@PROVINCE", "PROVINCE_ADMIN@PROVINCE",
                "DISTRICT_ADMIN@DISTRICT", "DISTRICT_ADMIN@DISTRICT"), rolesOf(chain));
        assertEquals(KALUTARA, chain.get(2).getDistrictId());
        assertEquals(COLOMBO, chain.get(3).getDistrictId());
    }

    @Test
    @DisplayName("a district alert needs the district admin and then the province admin")
    void districtChain() {
        List<ApprovalStep> chain = AlertWorkflow.buildChain(
                AdministrativeScope.DISTRICT, false, KALUTARA_DISTRICT, List.of(KALUTARA_DISTRICT));

        assertEquals(List.of("REVIEWER@DISTRICT", "DISTRICT_ADMIN@DISTRICT", "PROVINCE_ADMIN@PROVINCE"),
                rolesOf(chain));
        assertEquals(WESTERN, chain.get(2).getProvinceId());
    }

    @Test
    @DisplayName("an island-wide emergency goes straight to the national admin")
    void islandWideChain() {
        List<ApprovalStep> chain = AlertWorkflow.buildChain(
                AdministrativeScope.DISTRICT, true, KALUTARA_DISTRICT, List.of());

        assertEquals(List.of("ADMIN@NATIONAL"), rolesOf(chain));
    }

    @Test
    @DisplayName("a national alert is released as soon as the national admin approves")
    void nationalAlertReleasesOnAdminApproval() {
        DisasterAlert alert = submittedNationalAlert();
        assertEquals(AlertStatus.PENDING, alert.getStatus());

        AlertWorkflow.approve(alert, nationalReviewer(), null);
        assertEquals(AlertStatus.PENDING, alert.getStatus());
        assertNull(alert.getReleasedAt());

        AlertWorkflow.approve(alert, nationalAdmin(), "Confirmed with the Met Department");
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
        assertNotNull(alert.getReleasedAt());
    }

    @Test
    @DisplayName("a province alert is not released until the district admin has also approved")
    void provinceAlertCannotReleaseWithMissingApproval() {
        DisasterAlert alert = submittedProvinceAlert();

        AlertWorkflow.approve(alert, provinceReviewer(), null);
        AlertWorkflow.approve(alert, provinceAdmin(), null);

        assertEquals(AlertStatus.WAITING_FOR_APPROVER, alert.getStatus());
        assertNull(alert.getReleasedAt());

        ApiException secondTry = assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, provinceAdmin(), null));
        assertEquals(ErrorCode.NOT_YOUR_TURN, secondTry.getErrorCode());
        assertEquals(AlertStatus.WAITING_FOR_APPROVER, alert.getStatus());

        AlertWorkflow.approve(alert, districtAdmin(), null);
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
        assertNotNull(alert.getReleasedAt());
    }

    @Test
    @DisplayName("a district alert is not released until the province admin has also approved")
    void districtAlertCannotReleaseWithMissingApproval() {
        DisasterAlert alert = submittedDistrictAlert();

        AlertWorkflow.approve(alert, districtReviewer(), null);
        AlertWorkflow.approve(alert, districtAdmin(), null);

        assertEquals(AlertStatus.WAITING_FOR_APPROVER, alert.getStatus());
        assertNull(alert.getReleasedAt());

        AlertWorkflow.approve(alert, provinceAdmin(), null);
        assertEquals(AlertStatus.APPROVED, alert.getStatus());
    }

    @Test
    @DisplayName("an admin cannot approve before the reviewer has passed the alert up")
    void stepsCannotBeSkipped() {
        DisasterAlert alert = submittedNationalAlert();

        ApiException thrown = assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, nationalAdmin(), null));

        assertEquals(ErrorCode.NOT_YOUR_TURN, thrown.getErrorCode());
        assertEquals(AlertStatus.PENDING, alert.getStatus());
    }

    @Test
    @DisplayName("an admin from another district or province cannot approve")
    void approverMustOwnTheArea() {
        DisasterAlert alert = submittedProvinceAlert();
        AlertWorkflow.approve(alert, provinceReviewer(), null);
        AlertWorkflow.approve(alert, provinceAdmin(), null);

        User galleAdmin = officer("galle-admin", Role.DISTRICT_ADMIN, null, SOUTHERN, GALLE);
        ApiException wrongDistrict = assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, galleAdmin, null));
        assertEquals(ErrorCode.NOT_YOUR_TURN, wrongDistrict.getErrorCode());

        DisasterAlert other = submittedProvinceAlert();
        User southernReviewer = officer("southern-reviewer", Role.REVIEWER, AdministrativeScope.PROVINCE, SOUTHERN, null);
        ApiException wrongProvince = assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(other, southernReviewer, null));
        assertEquals(ErrorCode.NOT_YOUR_TURN, wrongProvince.getErrorCode());
    }

    @Test
    @DisplayName("the creator can never review or approve their own alert")
    void creatorCannotApprove() {
        DisasterAlert alert = submittedNationalAlert();
        User creatorNowReviewer = nationalReviewer();
        creatorNowReviewer.setId(alert.getCreatedById());

        ApiException thrown = assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, creatorNowReviewer, null));

        assertEquals(ErrorCode.SELF_APPROVAL, thrown.getErrorCode());
        assertFalse(AlertWorkflow.isTurnOf(alert, creatorNowReviewer));
    }

    @Test
    @DisplayName("a revision asked by the reviewer returns the alert to the drawer")
    void reviewerRevisionGoesToDrawer() {
        DisasterAlert alert = submittedNationalAlert();

        StepPerson responsible = AlertWorkflow.requestRevision(alert, nationalReviewer(), "Polygon misses the river bank");

        assertEquals("national-drawer", responsible.getId());
        assertEquals(AlertStatus.REVISION_REQUESTED, alert.getStatus());
        assertEquals(AlertWorkflow.DRAWER_TURN, alert.getCurrentStep());
        assertEquals("Polygon misses the river bank", alert.getRevisionNote());
        assertEquals("national-reviewer", alert.getRevisionRequestedBy().getId());
    }

    @Test
    @DisplayName("a revision asked by the admin makes the reviewer who passed it responsible")
    void adminRevisionGoesToPreviousPerson() {
        DisasterAlert alert = submittedNationalAlert();
        AlertWorkflow.approve(alert, nationalReviewer(), null);

        StepPerson responsible = AlertWorkflow.requestRevision(alert, nationalAdmin(), "Severity looks too low");

        assertEquals("national-reviewer", responsible.getId());
        assertEquals(0, alert.getCurrentStep());
        assertEquals(StepStatus.REVISION_REQUESTED, alert.getChain().get(0).getStatus());
        assertTrue(AlertWorkflow.isTurnOf(alert, nationalReviewer()));
        assertFalse(AlertWorkflow.isTurnOf(alert, nationalAdmin()));
    }

    @Test
    @DisplayName("after a revision the alert must pass every step again before it is released")
    void revisionRestartsTheChain() {
        DisasterAlert alert = submittedNationalAlert();
        AlertWorkflow.approve(alert, nationalReviewer(), null);
        AlertWorkflow.requestRevision(alert, nationalAdmin(), "Severity looks too low");
        AlertWorkflow.requestRevision(alert, nationalReviewer(), "Drawer to raise severity");
        assertEquals(AlertWorkflow.DRAWER_TURN, alert.getCurrentStep());

        AlertWorkflow.submit(alert, AlertWorkflow.buildChain(
                AdministrativeScope.NATIONAL, false, null, List.of(KALUTARA_DISTRICT)));
        assertEquals(AlertStatus.PENDING, alert.getStatus());
        assertNull(alert.getRevisionNote());

        ApiException early = assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, nationalAdmin(), null));
        assertEquals(ErrorCode.NOT_YOUR_TURN, early.getErrorCode());

        AlertWorkflow.approve(alert, nationalReviewer(), null);
        AlertWorkflow.approve(alert, nationalAdmin(), null);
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

        ApiException noReason = assertThrows(ApiException.class,
                () -> AlertWorkflow.reject(alert, nationalReviewer(), null));
        assertEquals(ErrorCode.INVALID_PARAMETER, noReason.getErrorCode());

        AlertWorkflow.reject(alert, nationalReviewer(), "Duplicate of DMC/2026/FL/0007");
        assertEquals(AlertStatus.REJECTED, alert.getStatus());
        assertEquals("national-reviewer", alert.getRejectedBy().getId());

        ApiException afterReject = assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, nationalReviewer(), null));
        assertEquals(ErrorCode.INVALID_ALERT_STATE, afterReject.getErrorCode());
    }

    @Test
    @DisplayName("a released alert cannot be approved, revised or rejected again")
    void releasedAlertIsFinal() {
        DisasterAlert alert = submittedNationalAlert();
        AlertWorkflow.approve(alert, nationalReviewer(), null);
        AlertWorkflow.approve(alert, nationalAdmin(), null);

        assertEquals(ErrorCode.INVALID_ALERT_STATE, assertThrows(ApiException.class,
                () -> AlertWorkflow.approve(alert, nationalAdmin(), null)).getErrorCode());
        assertEquals(ErrorCode.INVALID_ALERT_STATE, assertThrows(ApiException.class,
                () -> AlertWorkflow.reject(alert, nationalAdmin(), "too late")).getErrorCode());
        assertEquals(ErrorCode.INVALID_ALERT_STATE, assertThrows(ApiException.class,
                () -> AlertWorkflow.requestRevision(alert, nationalAdmin(), "too late")).getErrorCode());
    }

    @Test
    @DisplayName("an alert that is already in review cannot be submitted again")
    void cannotResubmitWhileInReview() {
        DisasterAlert alert = submittedNationalAlert();

        ApiException thrown = assertThrows(ApiException.class, () -> AlertWorkflow.submit(alert,
                AlertWorkflow.buildChain(AdministrativeScope.NATIONAL, false, null, List.of(KALUTARA_DISTRICT))));

        assertEquals(ErrorCode.INVALID_ALERT_STATE, thrown.getErrorCode());
    }

    @Test
    @DisplayName("an island-wide emergency is released by the national admin alone")
    void islandWideReleasedByNationalAdmin() {
        DisasterAlert alert = draftBy(districtDrawer(), List.of());
        alert.setIslandWide(true);
        AlertWorkflow.submit(alert, AlertWorkflow.buildChain(
                AdministrativeScope.DISTRICT, true, KALUTARA_DISTRICT, List.of()));

        assertFalse(AlertWorkflow.isTurnOf(alert, districtAdmin()));
        AlertWorkflow.approve(alert, nationalAdmin(), null);

        assertEquals(AlertStatus.APPROVED, alert.getStatus());
    }
}
