package com.edws.gov.dto.area;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DsDivisionRequest(

        @Size(max = 60, message = "Code must be at most 60 characters")
        String code,

        @NotBlank(message = "Name is required")
        @Size(max = 120, message = "Name must be at most 120 characters")
        String name,

        String districtId,

        String district
) {
}
