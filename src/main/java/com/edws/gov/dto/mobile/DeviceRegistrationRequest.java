package com.edws.gov.dto.mobile;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DeviceRegistrationRequest(

        @NotBlank(message = "Device token is required")
        @Size(max = 4096, message = "Device token is too long")
        String token,

        @Size(max = 20, message = "Platform must be at most 20 characters")
        String platform
) {
}
