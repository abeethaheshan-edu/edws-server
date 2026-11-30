package com.edws.gov.workflow;

import com.edws.gov.entity.AdminProfile;
import com.edws.gov.entity.ApprovalStep;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.District;
import com.edws.gov.entity.DsDivision;
import com.edws.gov.entity.Province;
import com.edws.gov.entity.User;
import com.edws.gov.entity.UserProfile;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.workflow.AlertWorkflow.RelatedDistrict;

import java.util.List;

public final class WorkflowFixtures {

    public static final String WESTERN = "province-western";
    public static final String SOUTHERN = "province-southern";
    public static final String KALUTARA = "district-kalutara";
    public static final String COLOMBO = "district-colombo";
    public static final String GALLE = "district-galle";

    public static final RelatedDistrict KALUTARA_DISTRICT =
            new RelatedDistrict(KALUTARA, "Kalutara", WESTERN, "Western");
    public static final RelatedDistrict COLOMBO_DISTRICT =
            new RelatedDistrict(COLOMBO, "Colombo", WESTERN, "Western");

    private WorkflowFixtures() {
    }

    public static User officer(String id, Role role, AdministrativeScope teamLevel, String provinceId, String districtId) {
        User user = new User();
        user.setId(id);
        user.setEmail(id + "@gov.lk");
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        UserProfile profile = new UserProfile();
        profile.setFullName("Officer " + id);
        user.setProfile(profile);
        user.setAdminProfile(AdminProfile.builder().administrativeScope(teamLevel).build());
        if (provinceId != null) {
            Province province = new Province();
            province.setId(provinceId);
            province.setName(provinceId);
            user.setProvince(province);
        }
        if (districtId != null) {
            District district = new District();
            district.setId(districtId);
            district.setName(districtId);
            user.setDistrict(district);
        }
        return user;
    }

    public static User divisionAdmin(String id, String provinceId, String districtId, String dsDivisionId) {
        User user = officer(id, Role.DIVISION_ADMIN, null, provinceId, districtId);
        DsDivision division = new DsDivision();
        division.setId(dsDivisionId);
        division.setName(dsDivisionId);
        user.setDsDivision(division);
        return user;
    }

    public static User nationalDrawer() {
        return officer("national-drawer", Role.DRAWER, AdministrativeScope.NATIONAL, null, null);
    }

    public static User nationalReviewer() {
        return officer("national-reviewer", Role.REVIEWER, AdministrativeScope.NATIONAL, null, null);
    }

    public static User nationalApprover() {
        return officer("national-approver", Role.APPROVER, AdministrativeScope.NATIONAL, null, null);
    }

    public static User provinceApprover() {
        return officer("province-approver", Role.APPROVER, AdministrativeScope.PROVINCE, WESTERN, null);
    }

    public static User districtApprover() {
        return officer("district-approver", Role.APPROVER, AdministrativeScope.DISTRICT, WESTERN, KALUTARA);
    }

    public static User nationalAdmin() {
        return officer("national-admin", Role.ADMIN, null, null, null);
    }

    public static User provinceDrawer() {
        return officer("province-drawer", Role.DRAWER, AdministrativeScope.PROVINCE, WESTERN, null);
    }

    public static User provinceReviewer() {
        return officer("province-reviewer", Role.REVIEWER, AdministrativeScope.PROVINCE, WESTERN, null);
    }

    public static User provinceAdmin() {
        return officer("province-admin", Role.PROVINCE_ADMIN, null, WESTERN, null);
    }

    public static User districtDrawer() {
        return officer("district-drawer", Role.DRAWER, AdministrativeScope.DISTRICT, WESTERN, KALUTARA);
    }

    public static User districtReviewer() {
        return officer("district-reviewer", Role.REVIEWER, AdministrativeScope.DISTRICT, WESTERN, KALUTARA);
    }

    public static User districtAdmin() {
        return officer("district-admin", Role.DISTRICT_ADMIN, null, WESTERN, KALUTARA);
    }

    public static DisasterAlert draftBy(User drawer, List<String> affectedDistrictIds) {
        DisasterAlert alert = DisasterAlert.builder()
                .id("alert-1")
                .referenceCode("DMC/2026/FL/0001")
                .status(AlertStatus.DRAFT)
                .creationLevel(drawer.level())
                .originProvinceId(drawer.getProvince() == null ? null : drawer.getProvince().getId())
                .originDistrictId(drawer.getDistrict() == null ? null : drawer.getDistrict().getId())
                .createdById(drawer.getId())
                .createdByName(drawer.getProfile().getFullName())
                .createdByEmail(drawer.getEmail())
                .build();
        alert.setAffectedDistrictIds(affectedDistrictIds);
        alert.setAffectedProvinceIds(affectedDistrictIds.isEmpty() ? List.of() : List.of(WESTERN));
        return alert;
    }

    public static DisasterAlert submittedNationalAlert() {
        return submittedNationalAlert(false);
    }

    public static DisasterAlert submittedImmediateNationalAlert() {
        return submittedNationalAlert(true);
    }

    private static DisasterAlert submittedNationalAlert(boolean immediate) {
        DisasterAlert alert = draftBy(nationalDrawer(), List.of(KALUTARA));
        alert.setImmediate(immediate);
        AlertWorkflow.submit(alert, AlertWorkflow.buildChain(
                AdministrativeScope.NATIONAL, false, immediate, null, List.of(KALUTARA_DISTRICT)));
        assignPool(alert);
        return alert;
    }

    public static DisasterAlert submittedProvinceAlert() {
        DisasterAlert alert = draftBy(provinceDrawer(), List.of(KALUTARA));
        AlertWorkflow.submit(alert, AlertWorkflow.buildChain(AdministrativeScope.PROVINCE, false, false,
                new RelatedDistrict(null, null, WESTERN, "Western"), List.of(KALUTARA_DISTRICT)));
        assignPool(alert);
        return alert;
    }

    public static DisasterAlert submittedDistrictAlert() {
        DisasterAlert alert = draftBy(districtDrawer(), List.of(KALUTARA));
        AlertWorkflow.submit(alert, AlertWorkflow.buildChain(AdministrativeScope.DISTRICT, false, false,
                KALUTARA_DISTRICT, List.of(KALUTARA_DISTRICT)));
        assignPool(alert);
        return alert;
    }

    public static void approveAs(DisasterAlert alert, User officer) {
        AlertWorkflow.approve(alert, officer, null);
        assignPool(alert);
    }

    public static void assignPool(DisasterAlert alert) {
        List<User> pool = List.of(nationalReviewer(), nationalApprover(), provinceReviewer(), provinceApprover(),
                districtReviewer(), districtApprover());
        for (ApprovalStep step : AlertWorkflow.activeSteps(alert)) {
            if (step.isUnassigned()) {
                pool.stream().filter(step::isInPoolOf).findFirst()
                        .ifPresent(member -> AlertWorkflow.assign(alert, step, com.edws.gov.entity.StepPerson.of(member)));
            }
        }
    }

    public static List<String> rolesOf(List<ApprovalStep> chain) {
        return chain.stream().map(step -> step.getRole() + "@" + step.getLevel()).toList();
    }

    public static ApprovalStep activeStepAt(DisasterAlert alert, AdministrativeScope level) {
        return AlertWorkflow.activeSteps(alert).stream()
                .filter(step -> step.getLevel() == level)
                .findFirst()
                .orElse(null);
    }
}
