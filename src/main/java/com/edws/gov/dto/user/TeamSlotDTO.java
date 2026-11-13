package com.edws.gov.dto.user;

import com.edws.gov.entity.TeamSlot;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.SlotStatus;

public record TeamSlotDTO(
        String id,
        Role role,
        AdministrativeScope level,
        String provinceId,
        String districtId,
        SlotStatus status,
        String email,
        String userId,
        boolean defaultSlot
) {
    public static TeamSlotDTO of(TeamSlot slot) {
        return new TeamSlotDTO(slot.getId(), slot.getRole(), slot.getLevel(), slot.getProvinceId(),
                slot.getDistrictId(), slot.getStatus(), slot.getEmail(), slot.getUserId(), slot.isDefaultSlot());
    }
}
