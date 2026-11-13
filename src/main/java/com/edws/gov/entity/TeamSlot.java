package com.edws.gov.entity;

import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.SlotStatus;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "team_slots")
@CompoundIndex(name = "team_idx", def = "{'level': 1, 'provinceId': 1, 'districtId': 1}")
@Getter
@Setter
public class TeamSlot extends BaseDocument {

    private Role role;
    private AdministrativeScope level;
    private String provinceId;
    private String districtId;

    private SlotStatus status = SlotStatus.VACANT;
    private String email;
    private String userId;

    private boolean defaultSlot;
}
