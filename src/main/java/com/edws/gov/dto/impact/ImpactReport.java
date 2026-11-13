package com.edws.gov.dto.impact;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ImpactReport(
        boolean islandWide,
        double areaSquareKm,
        long properties,
        Map<String, Long> propertiesByCategory,
        long households,
        long people,
        List<AreaImpactCount> byDistrict,
        List<AreaImpactCount> byGnDivision,
        List<ThirdPartyDTO> thirdParties,
        Instant calculatedAt
) {
}
