package com.edws.gov.dto.area;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GnDivisionRequest(

        @Size(max = 90, message = "Code must be at most 90 characters")
        String code,

        @NotBlank(message = "Name is required")
        @Size(max = 120, message = "Name must be at most 120 characters")
        String name,

        String dsDivisionId,

        String dsDivisionCode,

        String dsDivision,

        String district
) {
}
