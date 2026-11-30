package com.edws.gov.entity;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "device_tokens")
@Getter
@Setter
public class DeviceToken extends BaseDocument {

    @Indexed
    private String userId;

    @Indexed(unique = true)
    private String token;

    private String platform;
}
