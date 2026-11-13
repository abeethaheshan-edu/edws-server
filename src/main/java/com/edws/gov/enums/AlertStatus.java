package com.edws.gov.enums;

public enum AlertStatus {
    DRAFT,
    PENDING,
    WAITING_FOR_APPROVER,
    REVISION_REQUESTED,
    APPROVED,
    REJECTED,
    CLOSED,
    @Deprecated PENDING_REVIEW,
    @Deprecated PUBLISHED;

    public AlertStatus canonical() {
        return switch (this) {
            case PENDING_REVIEW -> PENDING;
            case PUBLISHED -> APPROVED;
            default -> this;
        };
    }

    public boolean isReleased() {
        AlertStatus status = canonical();
        return status == APPROVED || status == CLOSED;
    }
}
