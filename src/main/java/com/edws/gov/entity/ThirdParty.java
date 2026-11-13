package com.edws.gov.entity;

import com.edws.gov.enums.ThirdPartyType;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexType;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexed;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "third_parties")
@Getter
@Setter
public class ThirdParty extends BaseDocument {

    private String name;
    private ThirdPartyType type;
    private String contactPerson;
    private String phone;
    private String secondaryPhone;
    private String email;
    private String address;

    @GeoSpatialIndexed(type = GeoSpatialIndexType.GEO_2DSPHERE)
    private GeoJsonPoint location;

    @Indexed
    private String districtId;
    private String provinceId;

    private boolean active = true;
    private String accountUserId;
    private String registeredById;
}
