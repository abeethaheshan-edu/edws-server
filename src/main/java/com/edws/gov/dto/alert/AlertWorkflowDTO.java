package com.edws.gov.dto.alert;

import com.edws.gov.entity.StepPerson;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.StepStage;

import java.time.Instant;
import java.util.List;

public record AlertWorkflowDTO(
        String alertId,
        String referenceCode,
        AlertStatus status,
        AdministrativeScope creationLevel,
        boolean islandWide,
        boolean immediate,
        StepPerson createdBy,
        List<AlertStepDTO> steps,
        List<Integer> activeStepOrders,
        Integer myStepOrder,
        StepStage myStage,
        boolean myTurn,
        List<String> allowedActions,
        String revisionNote,
        StepPerson revisionRequestedBy,
        StepPerson revisionResponsible,
        String rejectReason,
        StepPerson rejectedBy,
        Instant submittedAt,
        Instant releasedAt,
        List<AlertAcknowledgementDTO> acknowledgements,
        List<AlertRecordDTO> records
) {
}
