package com.edws.gov.dto.pool;

import com.edws.gov.enums.Role;

public record PoolMemberDTO(
        String id,
        String name,
        String email,
        Role role,
        boolean available,
        long pendingAlerts
) {
}
