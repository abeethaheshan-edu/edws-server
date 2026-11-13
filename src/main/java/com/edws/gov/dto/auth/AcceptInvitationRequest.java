package com.edws.gov.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AcceptInvitationRequest(

        @Size(max = 120, message = "Full name must be at most 120 characters")
        String fullName,

        @Size(max = 20, message = "Telephone must be at most 20 characters")
        String telephone,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password,

        @NotBlank(message = "Password confirmation is required")
        String confirmPassword
) {
    @Override
    public String toString() {
        return "AcceptInvitationRequest[fullName=" + fullName + "]";
    }
}
