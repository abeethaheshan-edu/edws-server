package com.edws.gov.delivery;

import com.edws.gov.enums.RecipientType;

public record Recipient(
        RecipientType type,
        String userId,
        String name,
        String phone,
        String email
) {
}
