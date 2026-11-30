package com.edws.gov.dto.alert;

import jakarta.validation.constraints.NotBlank;

public record StepAssignmentRequest(
        @NotBlank(message = "Choose the officer to assign")
        String userId
) {
}
