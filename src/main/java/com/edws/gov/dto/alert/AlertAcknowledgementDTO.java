package com.edws.gov.dto.alert;

import com.edws.gov.enums.Role;

import java.time.Instant;

public record AlertAcknowledgementDTO(
        String userId,
        String name,
        String email,
        Role role,
        String dsDivisionId,
        String dsDivisionName,
        boolean acknowledged,
        Instant at
) {
}
