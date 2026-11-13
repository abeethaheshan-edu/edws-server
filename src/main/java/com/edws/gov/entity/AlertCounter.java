package com.edws.gov.entity;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@Document(collection = "alert_counters")
public class AlertCounter {

    @Id
    private String id;

    private long seq;
}
