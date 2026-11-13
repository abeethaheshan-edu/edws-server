package com.edws.gov.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleAndScopeTest {

    @Test
    @DisplayName("every role except REVIEWER, DRAWER and USER has a fixed level")
    void fixedLevels() {
        assertEquals(AdministrativeScope.NATIONAL, Role.SUPER_ADMIN.fixedScope());
        assertEquals(AdministrativeScope.NATIONAL, Role.ADMIN.fixedScope());
        assertEquals(AdministrativeScope.NATIONAL, Role.FIELD_OFFICER.fixedScope());
        assertEquals(AdministrativeScope.PROVINCE, Role.PROVINCE_ADMIN.fixedScope());
        assertEquals(AdministrativeScope.DISTRICT, Role.DISTRICT_ADMIN.fixedScope());
        assertEquals(AdministrativeScope.DIVISION, Role.DIVISION_ADMIN.fixedScope());
        assertEquals(AdministrativeScope.GN_DIVISION, Role.GN_OFFICER.fixedScope());
        assertNull(Role.REVIEWER.fixedScope());
        assertNull(Role.DRAWER.fixedScope());
        assertNull(Role.USER.fixedScope());
    }

    @Test
    @DisplayName("reviewers and drawers exist at national, province and district level only")
    void teamRoleLevels() {
        EnumSet<AdministrativeScope> expected = EnumSet.of(
                AdministrativeScope.NATIONAL, AdministrativeScope.PROVINCE, AdministrativeScope.DISTRICT);

        assertEquals(expected, Role.REVIEWER.allowedScopes());
        assertEquals(expected, Role.DRAWER.allowedScopes());
        assertTrue(Role.REVIEWER.isTeamRole());
        assertTrue(Role.DRAWER.isTeamRole());
        assertFalse(Role.ADMIN.isTeamRole());
        assertTrue(Role.USER.allowedScopes().isEmpty());
    }

    @Test
    @DisplayName("reviewers, drawers, GN and field officers are not admin roles")
    void adminRoles() {
        assertTrue(Role.SUPER_ADMIN.isAdminRole());
        assertTrue(Role.DIVISION_ADMIN.isAdminRole());
        assertFalse(Role.REVIEWER.isAdminRole());
        assertFalse(Role.DRAWER.isAdminRole());
        assertFalse(Role.GN_OFFICER.isAdminRole());
        assertFalse(Role.FIELD_OFFICER.isAdminRole());
        assertFalse(Role.USER.isAdminRole());
    }

    @Test
    @DisplayName("older scope names read from requests map onto the single vocabulary")
    void scopeAliases() {
        assertEquals(AdministrativeScope.PROVINCE, AdministrativeScope.fromJson("PROVINCIAL_HEAD"));
        assertEquals(AdministrativeScope.DISTRICT, AdministrativeScope.fromJson("district_head"));
        assertEquals(AdministrativeScope.DIVISION, AdministrativeScope.fromJson("CITY_ADMIN"));
        assertEquals(AdministrativeScope.GN_DIVISION, AdministrativeScope.fromJson("GRAMA_NILADHARI"));
        assertEquals(AdministrativeScope.NATIONAL, AdministrativeScope.fromJson(" national "));
        assertNull(AdministrativeScope.fromJson(""));
        assertThrows(IllegalArgumentException.class, () -> AdministrativeScope.fromJson("PLANET"));
    }

    @Test
    @DisplayName("stored legacy scopes resolve to the canonical level and depth")
    void canonicalScopes() {
        assertEquals(AdministrativeScope.PROVINCE, AdministrativeScope.PROVINCIAL_HEAD.canonical());
        assertEquals(AdministrativeScope.GN_DIVISION, AdministrativeScope.GRAMA_NILADHARI.canonical());
        assertEquals(0, AdministrativeScope.NATIONAL.depth());
        assertEquals(1, AdministrativeScope.PROVINCIAL_HEAD.depth());
        assertEquals(4, AdministrativeScope.GRAMA_NILADHARI.depth());
    }
}
