package com.edws.gov.dto.impact;

import com.edws.gov.entity.ThirdParty;
import com.edws.gov.enums.ThirdPartyType;

public record ThirdPartyDTO(
        String id,
        String name,
        ThirdPartyType type,
        String contactPerson,
        String phone,
        String secondaryPhone,
        String email,
        String address,
        Double latitude,
        Double longitude,
        String districtId,
        String provinceId,
        boolean active,
        boolean insideAffectedArea
) {
    public static ThirdPartyDTO of(ThirdParty party, boolean insideAffectedArea) {
        return new ThirdPartyDTO(party.getId(), party.getName(), party.getType(), party.getContactPerson(),
                party.getPhone(), party.getSecondaryPhone(), party.getEmail(), party.getAddress(),
                party.getLocation() == null ? null : party.getLocation().getY(),
                party.getLocation() == null ? null : party.getLocation().getX(),
                party.getDistrictId(), party.getProvinceId(), party.isActive(), insideAffectedArea);
    }
}
