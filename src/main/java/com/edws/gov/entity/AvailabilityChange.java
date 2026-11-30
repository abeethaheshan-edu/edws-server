package com.edws.gov.entity;

import com.edws.gov.enums.AdministrativeScope;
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
@Document(collection = "availability_log")
public class AvailabilityChange {

    @Id
    private String id;

    @Indexed
    private String userId;

    private String name;
    private String email;
    private Role role;
    private AdministrativeScope level;
    private String provinceId;
    private String districtId;
    private boolean available;
    private String changedById;
    private Instant at;
}
