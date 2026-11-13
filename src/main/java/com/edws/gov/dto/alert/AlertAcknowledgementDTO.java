package com.edws.gov.dto.alert;

import java.time.Instant;

public record AlertAcknowledgementDTO(
        String userId,
        String name,
        String email,
        String dsDivisionId,
        String dsDivisionName,
        boolean acknowledged,
        Instant at
) {
}
