package com.edws.gov.dto.auth;

public record CitizenWelcomeContent(
        String fullName,
        String email,
        String temporaryPassword
) {
    @Override
    public String toString() {
        return "CitizenWelcomeContent[email=" + email + ", temporaryPassword=***]";
    }
}
