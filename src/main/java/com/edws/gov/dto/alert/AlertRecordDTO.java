package com.edws.gov.dto.alert;

import com.edws.gov.entity.AlertApprovalRecord;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertAction;
import com.edws.gov.enums.Role;

import java.time.Instant;

public record AlertRecordDTO(
        AlertAction action,
        Integer stepOrder,
        String actorName,
        String actorEmail,
        Role actorRole,
        AdministrativeScope actorLevel,
        String actorArea,
        String note,
        String responsibleName,
        String responsibleEmail,
        Instant at
) {
    public static AlertRecordDTO of(AlertApprovalRecord record) {
        return new AlertRecordDTO(record.getAction(), record.getStepOrder(), record.getActorName(),
                record.getActorEmail(), record.getActorRole(), record.getActorLevel(), record.getActorArea(),
                record.getNote(), record.getResponsibleName(), record.getResponsibleEmail(), record.getAt());
    }
}
