package com.edws.gov.dto.auth;

import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;

import java.time.Instant;

public record InvitationPreviewResponse(
        String email,
        String fullName,
        Role role,
        AdministrativeScope administrativeScope,
        String provinceName,
        String districtName,
        String dsDivisionName,
        String gnDivisionName,
        String invitedBy,
        Instant expiresAt
) {
}
