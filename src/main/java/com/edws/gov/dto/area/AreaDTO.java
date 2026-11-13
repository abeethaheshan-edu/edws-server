package com.edws.gov.dto.area;

import com.edws.gov.entity.District;
import com.edws.gov.entity.DsDivision;
import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.Province;

public record AreaDTO(
        String id,
        String code,
        String name,
        String provinceId,
        String districtId,
        String dsDivisionId
) {
    public static AreaDTO of(Province province) {
        return new AreaDTO(province.getId(), null, province.getName(), null, null, null);
    }

    public static AreaDTO of(District district) {
        return new AreaDTO(district.getId(), null, district.getName(), district.getProvinceId(), null, null);
    }

    public static AreaDTO of(DsDivision division) {
        return new AreaDTO(division.getId(), division.getCode(), division.getName(),
                division.getProvinceId(), division.getDistrictId(), null);
    }

    public static AreaDTO of(GnDivision division) {
        return new AreaDTO(division.getId(), division.getCode(), division.getName(),
                division.getProvinceId(), division.getDistrictId(), division.getDsDivisionId());
    }
}
