package com.edws.gov.workflow;

import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.StepStatus;
import org.springframework.data.mongodb.core.query.Criteria;

import java.util.List;
import java.util.Optional;

public final class AlertVisibility {

    private static final List<AlertStatus> RELEASED =
            List.of(AlertStatus.APPROVED, AlertStatus.CLOSED, AlertStatus.PUBLISHED);

    private AlertVisibility() {
    }

    public static boolean seesEverything(User user) {
        return user.getRole() != Role.FIELD_OFFICER && user.level() == AdministrativeScope.NATIONAL;
    }

    public static Optional<Criteria> criteriaFor(User user) {
        if (seesEverything(user)) {
            return Optional.empty();
        }
        String provinceId = user.getProvince() == null ? null : user.getProvince().getId();
        String districtId = user.getDistrict() == null ? null : user.getDistrict().getId();
        AdministrativeScope level = user.level();

        if (level == AdministrativeScope.PROVINCE && provinceId != null && user.getRole() != Role.FIELD_OFFICER) {
            return Optional.of(new Criteria().orOperator(
                    new Criteria().andOperator(
                            Criteria.where("creationLevel").is(AdministrativeScope.PROVINCE),
                            Criteria.where("originProvinceId").is(provinceId)),
                    releasedAndAffecting("affectedProvinceIds", provinceId),
                    Criteria.where("chain").elemMatch(
                            Criteria.where("level").is(AdministrativeScope.PROVINCE).and("provinceId").is(provinceId)
                                    .and("status").ne(StepStatus.WAITING))));
        }
        if (level == AdministrativeScope.DISTRICT && districtId != null) {
            return Optional.of(new Criteria().orOperator(
                    new Criteria().andOperator(
                            Criteria.where("creationLevel").is(AdministrativeScope.DISTRICT),
                            Criteria.where("originDistrictId").is(districtId)),
                    releasedAndAffecting("affectedDistrictIds", districtId),
                    Criteria.where("chain").elemMatch(
                            Criteria.where("level").is(AdministrativeScope.DISTRICT).and("districtId").is(districtId)
                                    .and("status").ne(StepStatus.WAITING))));
        }
        return Optional.of(releasedAndAffecting("affectedDistrictIds", districtId));
    }

    public static boolean canSee(User user, DisasterAlert alert) {
        if (seesEverything(user)) {
            return true;
        }
        String provinceId = user.getProvince() == null ? null : user.getProvince().getId();
        String districtId = user.getDistrict() == null ? null : user.getDistrict().getId();
        AdministrativeScope level = user.level();
        boolean released = alert.getStatus() != null && alert.getStatus().isReleased();

        if (level == AdministrativeScope.PROVINCE && provinceId != null && user.getRole() != Role.FIELD_OFFICER) {
            boolean ownTeam = alert.getCreationLevel() == AdministrativeScope.PROVINCE
                    && provinceId.equals(alert.getOriginProvinceId());
            boolean affected = released && (alert.isIslandWide() || contains(alert.getAffectedProvinceIds(), provinceId));
            boolean inChain = alert.getChain() != null && alert.getChain().stream().anyMatch(step ->
                    step.getLevel() == AdministrativeScope.PROVINCE && provinceId.equals(step.getProvinceId())
                            && step.getStatus() != StepStatus.WAITING);
            return ownTeam || affected || inChain;
        }
        if (level == AdministrativeScope.DISTRICT && districtId != null) {
            boolean ownTeam = alert.getCreationLevel() == AdministrativeScope.DISTRICT
                    && districtId.equals(alert.getOriginDistrictId());
            boolean affected = released && (alert.isIslandWide() || contains(alert.getAffectedDistrictIds(), districtId));
            boolean inChain = alert.getChain() != null && alert.getChain().stream().anyMatch(step ->
                    step.getLevel() == AdministrativeScope.DISTRICT && districtId.equals(step.getDistrictId())
                            && step.getStatus() != StepStatus.WAITING);
            return ownTeam || affected || inChain;
        }
        return released && (alert.isIslandWide() || contains(alert.getAffectedDistrictIds(), districtId));
    }

    public static boolean isOnCreatingTeam(User user, DisasterAlert alert) {
        AdministrativeScope level = user.level();
        if (level == null || level != alert.getCreationLevel()) {
            return false;
        }
        return switch (level) {
            case NATIONAL -> true;
            case PROVINCE -> user.getProvince() != null
                    && user.getProvince().getId().equals(alert.getOriginProvinceId());
            case DISTRICT -> user.getDistrict() != null
                    && user.getDistrict().getId().equals(alert.getOriginDistrictId());
            default -> false;
        };
    }

    private static Criteria releasedAndAffecting(String field, String areaId) {
        Criteria affecting = areaId == null
                ? Criteria.where("islandWide").is(true)
                : new Criteria().orOperator(Criteria.where("islandWide").is(true), Criteria.where(field).is(areaId));
        return new Criteria().andOperator(Criteria.where("status").in(RELEASED), affecting);
    }

    private static boolean contains(List<String> ids, String id) {
        return ids != null && id != null && ids.contains(id);
    }
}
