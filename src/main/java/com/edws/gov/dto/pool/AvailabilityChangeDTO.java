package com.edws.gov.dto.pool;

import com.edws.gov.entity.AvailabilityChange;
import com.edws.gov.enums.Role;

import java.time.Instant;

public record AvailabilityChangeDTO(
        String userId,
        String name,
        String email,
        Role role,
        boolean available,
        Instant at
) {
    public static AvailabilityChangeDTO of(AvailabilityChange change) {
        return new AvailabilityChangeDTO(change.getUserId(), change.getName(), change.getEmail(),
                change.getRole(), change.isAvailable(), change.getAt());
    }
}
