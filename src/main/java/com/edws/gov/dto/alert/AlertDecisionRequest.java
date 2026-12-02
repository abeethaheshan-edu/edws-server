package com.edws.gov.dto.alert;

import jakarta.validation.constraints.Size;

public record AlertDecisionRequest(
        @Size(max = 1000, message = "The note must be at most 1000 characters")
        String note,

        Boolean releaseNow
) {
    public boolean releasesNow() {
        return Boolean.TRUE.equals(releaseNow);
    }
}
