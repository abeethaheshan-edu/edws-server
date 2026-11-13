package com.edws.gov.dto.auth;

public record JoinRequestContent(
        String fullName,
        String email,
        String role,
        String level,
        String area,
        String invitedBy,
        String joinLink,
        long expiryHours
) {
    @Override
    public String toString() {
        return "JoinRequestContent[email=" + email + ", role=" + role + ", joinLink=***]";
    }
}
