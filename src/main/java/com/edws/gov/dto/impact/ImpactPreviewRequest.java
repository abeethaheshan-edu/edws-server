package com.edws.gov.dto.impact;

import com.edws.gov.dto.alert.AlertBoundaryPointDTO;
import jakarta.validation.Valid;

import java.util.List;

public record ImpactPreviewRequest(
        List<@Valid AlertBoundaryPointDTO> boundary,
        Boolean islandWide
) {
    public boolean coversWholeIsland() {
        return Boolean.TRUE.equals(islandWide);
    }
}
