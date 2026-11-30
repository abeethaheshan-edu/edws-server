package com.edws.gov.dto.pool;

import jakarta.validation.constraints.NotNull;

public record AvailabilityRequest(
        @NotNull(message = "Say whether you are available")
        Boolean available
) {
}
