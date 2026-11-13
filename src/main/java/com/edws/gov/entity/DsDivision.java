package com.edws.gov.entity;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** Divisional Secretariat (Pradeshiya Lekam) division: the level between district and GN division. */
@Document(collection = "dsDivisions")
@Getter
@Setter
public class DsDivision extends BaseDocument {

    @Indexed(unique = true)
    private String code;
    private String name;

    @Indexed
    private String districtId;
    private String provinceId;
}
