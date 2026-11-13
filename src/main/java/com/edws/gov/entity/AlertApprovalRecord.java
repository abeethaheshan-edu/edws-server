package com.edws.gov.entity;

import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertAction;
import com.edws.gov.enums.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "alert_approval_records")
public class AlertApprovalRecord {

    @Id
    private String id;

    @Indexed
    private String alertId;

    private AlertAction action;
    private Integer stepOrder;

    private String actorId;
    private String actorName;
    private String actorEmail;
    private Role actorRole;
    private AdministrativeScope actorLevel;
    private String actorArea;

    private String note;

    private String responsibleId;
    private String responsibleName;
    private String responsibleEmail;

    private Instant at;
}
