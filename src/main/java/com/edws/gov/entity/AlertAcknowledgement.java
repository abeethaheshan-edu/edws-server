package com.edws.gov.entity;

import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "alert_acknowledgements")
@CompoundIndex(name = "alert_user_idx", def = "{'alertId': 1, 'userId': 1}", unique = true)
public class AlertAcknowledgement {

    @Id
    private String id;

    private String alertId;
    private String userId;
    private String name;
    private String email;
    private Role role;
    private AdministrativeScope level;
    private String dsDivisionId;
    private String dsDivisionName;
    private String districtId;
    private Instant at;
}
