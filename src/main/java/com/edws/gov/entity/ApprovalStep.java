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

    private StepStatus status = StepStatus.PENDING;

    private List<StepPerson> candidates = new ArrayList<>();

    private StepPerson actedBy;
    private Instant actedAt;
    private String comment;

    public boolean isFor(User user) {
        if (user == null || user.getRole() != role || user.level() != level) {
            return false;
        }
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
