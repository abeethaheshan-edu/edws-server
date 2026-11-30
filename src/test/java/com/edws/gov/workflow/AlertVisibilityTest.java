package com.edws.gov.workflow;

import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.edws.gov.workflow.WorkflowFixtures.*;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertVisibilityTest {

    @Test
    @DisplayName("head office sees every alert")
    void headOfficeSeesAll() {
        DisasterAlert alert = submittedDistrictAlert();

        assertTrue(AlertVisibility.canSee(nationalAdmin(), alert));
        assertTrue(AlertVisibility.canSee(nationalDrawer(), alert));
        assertTrue(AlertVisibility.criteriaFor(nationalAdmin()).isEmpty());
    }

    @Test
    @DisplayName("an unreleased national alert is hidden from province and district officers")
    void unreleasedNationalAlertIsHiddenBelow() {
        DisasterAlert alert = submittedNationalAlert();

        assertFalse(AlertVisibility.canSee(provinceAdmin(), alert));
        assertFalse(AlertVisibility.canSee(districtAdmin(), alert));
        assertFalse(AlertVisibility.canSee(divisionAdmin("ds", WESTERN, KALUTARA, "ds-1"), alert));
    }

    @Test
    @DisplayName("a released national alert reaches the admins of the affected district and province only")
    void releasedNationalAlertReachesAffectedAreas() {
        DisasterAlert alert = submittedImmediateNationalAlert();
        approveAs(alert, nationalReviewer());
        approveAs(alert, nationalApprover());

        assertTrue(AlertVisibility.canSee(provinceAdmin(), alert));
        assertTrue(AlertVisibility.canSee(districtAdmin(), alert));
        assertTrue(AlertVisibility.canSee(divisionAdmin("ds", WESTERN, KALUTARA, "ds-1"), alert));
        assertFalse(AlertVisibility.canSee(officer("galle-admin", Role.DISTRICT_ADMIN, null, SOUTHERN, GALLE), alert));
        assertFalse(AlertVisibility.canSee(officer("southern-admin", Role.PROVINCE_ADMIN, null, SOUTHERN, null), alert));
    }

    @Test
    @DisplayName("a district sees a province alert only once it is waiting for the district's approval")
    void approverSeesAlertInTheirChain() {
        DisasterAlert alert = submittedProvinceAlert();
        assertFalse(AlertVisibility.canSee(districtApprover(), alert));

        approveAs(alert, provinceReviewer());
        approveAs(alert, provinceApprover());

        assertTrue(AlertVisibility.canSee(districtApprover(), alert));
        assertTrue(AlertVisibility.canSee(districtAdmin(), alert));
        assertFalse(AlertVisibility.canSee(officer("colombo-admin", Role.DISTRICT_ADMIN, null, WESTERN, COLOMBO), alert));
    }

    @Test
    @DisplayName("an island-wide alert reaches everyone once released")
    void islandWideReachesEveryone() {
        DisasterAlert alert = draftBy(nationalDrawer(), java.util.List.of());
        alert.setIslandWide(true);
        AlertWorkflow.submit(alert, AlertWorkflow.buildChain(AdministrativeScope.NATIONAL, true, false, null, java.util.List.of()));
        assignPool(alert);
        User galleAdmin = officer("galle-admin", Role.DISTRICT_ADMIN, null, SOUTHERN, GALLE);

        assertFalse(AlertVisibility.canSee(galleAdmin, alert));
        approveAs(alert, nationalApprover());
        assertTrue(AlertVisibility.canSee(galleAdmin, alert));
    }

    @Test
    @DisplayName("only the team that created an alert counts as its creating team")
    void creatingTeam() {
        DisasterAlert alert = submittedProvinceAlert();

        assertTrue(AlertVisibility.isOnCreatingTeam(provinceDrawer(), alert));
        assertFalse(AlertVisibility.isOnCreatingTeam(nationalDrawer(), alert));
        assertFalse(AlertVisibility.isOnCreatingTeam(
                officer("southern-drawer", Role.DRAWER, AdministrativeScope.PROVINCE, SOUTHERN, null), alert));
    }
}
