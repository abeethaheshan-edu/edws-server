package com.edws.gov.entity;

import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.StepStage;
import com.edws.gov.enums.StepStatus;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class ApprovalStep {

    private int order;
    private StepStage stage;
    private Role role;
    private AdministrativeScope level;
    private String provinceId;
    private String districtId;
    private String areaName;

    private Integer dependsOn;

    private StepStatus status = StepStatus.WAITING;

    private List<StepPerson> candidates = new ArrayList<>();

    private StepPerson assignee;
    private Instant assignedAt;
    private boolean waitingForAdmin;

    private StepPerson actedBy;
    private Instant actedAt;
    private String comment;

    public boolean isAssignedTo(User user) {
        return assignee != null && user != null && assignee.getId() != null
                && assignee.getId().equals(user.getId());
    }

    public boolean isUnassigned() {
        return assignee == null;
    }

    public boolean isActive() {
        return status == StepStatus.PENDING || status == StepStatus.REVISION_REQUESTED;
    }

    public boolean canBeActedOnBy(User user) {
        return isActive() && (isAssignedTo(user) || (isUnassigned() && isAdministeredBy(user)));
    }

    public boolean isInPoolOf(User user) {
        return user != null && user.getRole() == role && user.level() == level && coversAreaOf(user);
    }

    public boolean isAdministeredBy(User user) {
        return user != null && user.getRole() == adminRoleOf(level) && coversAreaOf(user);
    }

    public static Role adminRoleOf(AdministrativeScope level) {
        return switch (level) {
            case NATIONAL -> Role.ADMIN;
            case PROVINCE -> Role.PROVINCE_ADMIN;
            case DISTRICT -> Role.DISTRICT_ADMIN;
            default -> null;
        };
    }

    private boolean coversAreaOf(User user) {
        return switch (level) {
            case NATIONAL -> true;
            case PROVINCE -> provinceId != null && user.getProvince() != null
                    && provinceId.equals(user.getProvince().getId());
            case DISTRICT -> districtId != null && user.getDistrict() != null
                    && districtId.equals(user.getDistrict().getId());
            default -> false;
        };
    }
}
