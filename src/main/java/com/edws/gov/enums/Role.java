package com.edws.gov.enums;

import org.springframework.security.core.annotation.ExpressionTemplateValueProvider;

import java.util.EnumSet;
import java.util.Set;

public enum Role implements ExpressionTemplateValueProvider {
    SUPER_ADMIN,
    ADMIN,
    PROVINCE_ADMIN,
    DISTRICT_ADMIN,
    DIVISION_ADMIN,
    APPROVER,
    REVIEWER,
    DRAWER,
    GN_OFFICER,
    FIELD_OFFICER,
    USER;

    /**
     * The level this role always works at, or {@code null} when the level is chosen
     * per account (REVIEWER and DRAWER) or does not apply (USER).
     */
    public AdministrativeScope fixedScope() {
        return switch (this) {
            case SUPER_ADMIN, ADMIN, FIELD_OFFICER -> AdministrativeScope.NATIONAL;
            case PROVINCE_ADMIN -> AdministrativeScope.PROVINCE;
            case DISTRICT_ADMIN -> AdministrativeScope.DISTRICT;
            case DIVISION_ADMIN -> AdministrativeScope.DIVISION;
            case GN_OFFICER -> AdministrativeScope.GN_DIVISION;
            case APPROVER, REVIEWER, DRAWER, USER -> null;
        };
    }

    /** Levels an account with this role may be given. Empty for USER. */
    public Set<AdministrativeScope> allowedScopes() {
        if (isTeamRole()) {
            return EnumSet.of(AdministrativeScope.NATIONAL, AdministrativeScope.PROVINCE,
                    AdministrativeScope.DISTRICT);
        }
        AdministrativeScope fixed = fixedScope();
        return fixed == null ? EnumSet.noneOf(AdministrativeScope.class) : EnumSet.of(fixed);
    }

    /** Reviewer and Drawer: the two team roles that sit under an Admin at the same level. */
    public boolean isTeamRole() {
        return this == APPROVER || this == REVIEWER || this == DRAWER;
    }

    /** Roles that manage other accounts. */
    public boolean isAdminRole() {
        return this == SUPER_ADMIN || this == ADMIN || this == PROVINCE_ADMIN
                || this == DISTRICT_ADMIN || this == DIVISION_ADMIN;
    }

    public boolean isOfficer() {
        return this != USER;
    }

    @Override
    public String getExpressionTemplateValue() {
        return "'" + name() + "'";
    }
}
