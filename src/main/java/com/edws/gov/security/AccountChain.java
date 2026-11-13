package com.edws.gov.security;

import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;

import java.util.Objects;

public final class AccountChain {

    private AccountChain() {
    }

    public record Area(String provinceId, String districtId, String dsDivisionId, String gnDivisionId) {

        public static final Area NONE = new Area(null, null, null, null);

        public static Area of(User user) {
            if (user == null) {
                return NONE;
            }
            return new Area(
                    user.getProvince() == null ? null : user.getProvince().getId(),
                    user.getDistrict() == null ? null : user.getDistrict().getId(),
                    user.getDsDivision() == null ? null : user.getDsDivision().getId(),
                    user.getGnDivision() == null ? null : user.getGnDivision().getId());
        }
    }

    public static boolean mayCreateRole(User caller, Role targetRole, AdministrativeScope targetLevel) {
        if (caller == null || caller.getRole() == null || targetRole == null) {
            return false;
        }
        AdministrativeScope level = targetLevel == null ? null : targetLevel.canonical();
        return switch (caller.getRole()) {
            case SUPER_ADMIN -> targetRole == Role.ADMIN
                    || targetRole == Role.FIELD_OFFICER
                    || targetRole == Role.PROVINCE_ADMIN
                    || (targetRole.isTeamRole() && level == AdministrativeScope.NATIONAL);
            case ADMIN -> targetRole.isTeamRole() && level == AdministrativeScope.NATIONAL;
            case PROVINCE_ADMIN -> targetRole == Role.DISTRICT_ADMIN
                    || (targetRole.isTeamRole() && level == AdministrativeScope.PROVINCE);
            case DISTRICT_ADMIN -> targetRole == Role.DIVISION_ADMIN
                    || (targetRole.isTeamRole() && level == AdministrativeScope.DISTRICT);
            case DIVISION_ADMIN -> targetRole == Role.GN_OFFICER;
            default -> false;
        };
    }

    public static boolean inArea(User caller, Area target) {
        if (caller == null || caller.getRole() == null || target == null) {
            return false;
        }
        AdministrativeScope level = caller.level();
        if (level == null) {
            return false;
        }
        Area own = Area.of(caller);
        return switch (level) {
            case NATIONAL -> true;
            case PROVINCE -> own.provinceId() != null && Objects.equals(own.provinceId(), target.provinceId());
            case DISTRICT -> own.districtId() != null && Objects.equals(own.districtId(), target.districtId());
            case DIVISION -> own.dsDivisionId() != null && Objects.equals(own.dsDivisionId(), target.dsDivisionId());
            case GN_DIVISION -> own.gnDivisionId() != null && Objects.equals(own.gnDivisionId(), target.gnDivisionId());
            default -> false;
        };
    }

    public static boolean mayCreate(User caller, Role targetRole, AdministrativeScope targetLevel, Area target) {
        return mayCreateRole(caller, targetRole, targetLevel) && inArea(caller, target);
    }

    public static boolean mayManage(User caller, User target) {
        if (caller == null || target == null || target.getRole() == null
                || target.getRole() == Role.SUPER_ADMIN || target.getRole() == Role.USER) {
            return false;
        }
        if (caller.getRole() == Role.SUPER_ADMIN) {
            return true;
        }
        return mayCreate(caller, target.getRole(), target.level(), Area.of(target));
    }

    public static boolean maySee(User caller, User target) {
        if (caller == null || target == null || caller.getRole() == null || !caller.getRole().isAdminRole()) {
            return false;
        }
        if (Objects.equals(caller.getId(), target.getId()) && caller.getId() != null) {
            return true;
        }
        return inArea(caller, Area.of(target));
    }
}
