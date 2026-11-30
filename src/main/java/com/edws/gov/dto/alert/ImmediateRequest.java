package com.edws.gov.dto.alert;

import jakarta.validation.constraints.NotNull;

public record ImmediateRequest(
        @NotNull(message = "Say whether the alert is immediate")
        Boolean immediate
) {
}
