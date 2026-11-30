package com.edws.gov.dto.pool;

import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.StepStage;

public record UnassignedStepDTO(
        String alertId,
        String referenceCode,
        String title,
        int stepOrder,
        StepStage stage,
        AdministrativeScope level,
        String areaName
) {
}
