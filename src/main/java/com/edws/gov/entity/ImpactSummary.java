package com.edws.gov.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ImpactSummary {

    private double areaSquareKm;
    private long properties;
    private Map<String, Long> propertiesByCategory = new LinkedHashMap<>();
    private long households;
    private long people;
    private Instant calculatedAt;
}
