package com.edws.gov.dto.impact;

import com.edws.gov.dto.alert.AlertBoundaryPointDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ImpactPreviewRequest(
        @NotNull(message = "Affected area boundary is required")
        @Size(min = 3, message = "A boundary needs at least 3 points")
        List<@Valid AlertBoundaryPointDTO> boundary
) {
}
