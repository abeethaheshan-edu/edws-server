package com.edws.gov.dto.field;

import com.edws.gov.dto.GeoPointDto;
import com.edws.gov.enums.DisasterType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record FieldReportRequest(

        @NotBlank(message = "Title is required")
        @Size(max = 150, message = "Title must be at most 150 characters")
        String title,

        @NotBlank(message = "Description is required")
        @Size(max = 4000, message = "Description must be at most 4000 characters")
        String description,

        DisasterType type,

        @Valid
        GeoPointDto location,

        @Valid
        @Size(max = 100, message = "At most 100 observation points can be sent at once")
        List<ObservationPointDto> observationPoints
) {
    public record ObservationPointDto(

            @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
            @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
            Double lat,

            @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
            @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
            Double lng,

            @Size(max = 500, message = "Note must be at most 500 characters")
            String note
    ) {
    }
}
