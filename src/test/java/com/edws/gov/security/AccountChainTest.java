package com.edws.gov.security;

import com.edws.gov.entity.AdminProfile;
import com.edws.gov.entity.District;
import com.edws.gov.entity.DsDivision;
import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.Province;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import com.edws.gov.security.AccountChain.Area;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountChainTest {

    private static final Area HOME = new Area("p1", "d1", "ds1", "gn1");
    private static final Area ELSEWHERE = new Area("p2", "d2", "ds2", "gn2");

    @Test
    @DisplayName("each role creates exactly the roles the chain gives it, and nothing else")
    void creationMatrix() {
        Map<Role, Set<String>> expected = new EnumMap<>(Role.class);
        expected.put(Role.SUPER_ADMIN, Set.of("ADMIN", "FIELD_OFFICER", "PROVINCE_ADMIN",
                "APPROVER@NATIONAL", "REVIEWER@NATIONAL", "DRAWER@NATIONAL"));
        expected.put(Role.ADMIN, Set.of("APPROVER@NATIONAL", "REVIEWER@NATIONAL", "DRAWER@NATIONAL"));
        expected.put(Role.PROVINCE_ADMIN, Set.of("DISTRICT_ADMIN",
                "APPROVER@PROVINCE", "REVIEWER@PROVINCE", "DRAWER@PROVINCE"));
        expected.put(Role.DISTRICT_ADMIN, Set.of("DIVISION_ADMIN",
                "APPROVER@DISTRICT", "REVIEWER@DISTRICT", "DRAWER@DISTRICT"));
        expected.put(Role.DIVISION_ADMIN, Set.of("GN_OFFICER"));

        for (Role callerRole : Role.values()) {
            User caller = user(callerRole, AdministrativeScope.NATIONAL, HOME);
            Set<String> actual = new java.util.TreeSet<>();
            for (Role target : Role.values()) {
                if (target.isTeamRole()) {
                    for (AdministrativeScope level : EnumSet.of(AdministrativeScope.NATIONAL,
                            AdministrativeScope.PROVINCE, AdministrativeScope.DISTRICT)) {
                        if (AccountChain.mayCreateRole(caller, target, level)) {
                            actual.add(target + "@" + level);
                        }
                    }
                } else if (AccountChain.mayCreateRole(caller, target, target.fixedScope())) {
                    actual.add(target.name());
                }
            }
            assertEquals(new java.util.TreeSet<>(expected.getOrDefault(callerRole, Set.of())), actual,
                    "roles creatable by " + callerRole);
        }
    }

    @Test
    @DisplayName("nobody creates a super admin or a citizen through the chain")
    void neverSuperAdminOrCitizen() {
        for (Role callerRole : Role.values()) {
            User caller = user(callerRole, AdministrativeScope.NATIONAL, HOME);
            assertFalse(AccountChain.mayCreateRole(caller, Role.SUPER_ADMIN, AdministrativeScope.NATIONAL));
            assertFalse(AccountChain.mayCreateRole(caller, Role.USER, null));
        }
    }

    @Test
    @DisplayName("an admin acts only inside their own area")
    void areaIsEnforced() {
        User province = user(Role.PROVINCE_ADMIN, null, new Area("p1", null, null, null));
        assertTrue(AccountChain.mayCreate(province, Role.DISTRICT_ADMIN, AdministrativeScope.DISTRICT, HOME));
        assertFalse(AccountChain.mayCreate(province, Role.DISTRICT_ADMIN, AdministrativeScope.DISTRICT, ELSEWHERE));

        User district = user(Role.DISTRICT_ADMIN, null, new Area("p1", "d1", null, null));
        assertTrue(AccountChain.mayCreate(district, Role.DIVISION_ADMIN, AdministrativeScope.DIVISION, HOME));
        assertFalse(AccountChain.mayCreate(district, Role.DIVISION_ADMIN, AdministrativeScope.DIVISION,
                new Area("p1", "d2", "ds9", null)));

        User division = user(Role.DIVISION_ADMIN, null, new Area("p1", "d1", "ds1", null));
        assertTrue(AccountChain.mayCreate(division, Role.GN_OFFICER, AdministrativeScope.GN_DIVISION, HOME));
        assertFalse(AccountChain.mayCreate(division, Role.GN_OFFICER, AdministrativeScope.GN_DIVISION,
                new Area("p1", "d1", "ds2", "gn5")));
    }

    @Test
    @DisplayName("an admin with no area assigned can reach nothing")
    void noAreaMeansNoReach() {
        User province = user(Role.PROVINCE_ADMIN, null, Area.NONE);
        assertFalse(AccountChain.inArea(province, HOME));
        assertFalse(AccountChain.inArea(province, Area.NONE));
    }

    @Test
    @DisplayName("nobody manages an account at or above their own level")
    void manageNeverGoesUpOrSideways() {
        User provinceAdmin = user(Role.PROVINCE_ADMIN, null, new Area("p1", null, null, null));
        User otherProvinceAdmin = user(Role.PROVINCE_ADMIN, null, new Area("p1", null, null, null));
        User nationalAdmin = user(Role.ADMIN, null, Area.NONE);
        User superAdmin = user(Role.SUPER_ADMIN, null, Area.NONE);
        User districtAdmin = user(Role.DISTRICT_ADMIN, null, new Area("p1", "d1", null, null));

        assertFalse(AccountChain.mayManage(provinceAdmin, otherProvinceAdmin));
        assertFalse(AccountChain.mayManage(provinceAdmin, nationalAdmin));
        assertFalse(AccountChain.mayManage(districtAdmin, provinceAdmin));
        assertFalse(AccountChain.mayManage(nationalAdmin, superAdmin));
        assertFalse(AccountChain.mayManage(superAdmin, superAdmin));
        assertTrue(AccountChain.mayManage(provinceAdmin, districtAdmin));
        assertTrue(AccountChain.mayManage(superAdmin, districtAdmin));
    }

    private static User user(Role role, AdministrativeScope scope, Area area) {
        User user = new User();
        user.setId(role + "-" + System.identityHashCode(area));
        user.setRole(role);
        user.setAdminProfile(AdminProfile.builder().administrativeScope(scope).build());
        if (area.provinceId() != null) {
            Province province = new Province();
            province.setId(area.provinceId());
            user.setProvince(province);
        }
        if (area.districtId() != null) {
            District district = new District();
            district.setId(area.districtId());
            user.setDistrict(district);
        }
        if (area.dsDivisionId() != null) {
            DsDivision division = new DsDivision();
            division.setId(area.dsDivisionId());
            user.setDsDivision(division);
        }
        if (area.gnDivisionId() != null) {
            GnDivision division = new GnDivision();
            division.setId(area.gnDivisionId());
            user.setGnDivision(division);
        }
        return user;
    }
}
