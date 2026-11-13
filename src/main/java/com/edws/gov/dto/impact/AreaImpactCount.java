package com.edws.gov.dto.impact;

public record AreaImpactCount(
        String areaId,
        String areaName,
        long properties,
        long households,
        long people
) {
}
