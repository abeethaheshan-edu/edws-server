package com.edws.gov.dto.impact;

import com.edws.gov.enums.ThirdPartyType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ThirdPartyRequest(

        @NotBlank(message = "Name is required")
        @Size(max = 150, message = "Name must be at most 150 characters")
        String name,

        @NotNull(message = "Type is required")
        ThirdPartyType type,

        @Size(max = 150, message = "Contact person must be at most 150 characters")
        String contactPerson,

        @NotBlank(message = "Phone number is required")
        @Pattern(regexp = "^(?:\\+94|0)[0-9]{9}$|^[0-9]{3,4}$",
                message = "Phone must be a Sri Lankan number or a short emergency number")
        String phone,

        @Pattern(regexp = "^$|^(?:\\+94|0)[0-9]{9}$", message = "Secondary phone must be a valid Sri Lankan number")
        String secondaryPhone,

        @Email(message = "Email must be a valid address")
        String email,

        @Size(max = 250, message = "Address must be at most 250 characters")
        String address,

        @NotNull(message = "Latitude is required")
        @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
        @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
        Double latitude,

        @NotNull(message = "Longitude is required")
        @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
        @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
        Double longitude,

        @NotBlank(message = "District is required")
        String districtId
) {
}
