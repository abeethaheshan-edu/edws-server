package com.edws.gov.dto.user;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;


public record AddressDto(
        @Size(max = 50, message = "House name must be at most 50 characters")
        String houseName,

        @Size(max = 50, message = "House number must be at most 50 characters")
        String houseNo,

        @Size(max = 150, message = "Street address must be at most 150 characters")
        String streetAddress1,

        @Size(max = 150, message = "Street address must be at most 150 characters")
        String streetAddress2,

        @Size(max = 20, message = "Zip code must be at most 20 characters")
        String zipCode,

        @Size(max = 100, message = "City must be at most 100 characters")
        String city,

        @Size(max = 50)
        String gnDivision,

        @DecimalMin(value = "5.7", message = LATITUDE_OUTSIDE_SRI_LANKA)
        @DecimalMax(value = "10.1", message = LATITUDE_OUTSIDE_SRI_LANKA)
        Double latitude,

        @DecimalMin(value = "79.4", message = LONGITUDE_OUTSIDE_SRI_LANKA)
        @DecimalMax(value = "82.1", message = LONGITUDE_OUTSIDE_SRI_LANKA)
        Double longitude,

        @Size(max = 30, message = "Category must be at most 30 characters")
        String category,

        @Size(max = 100, message = "Category note must be at most 100 characters")
        String categoryOther,

        @Size(max = 100, message = "Province must be at most 100 characters")
        String province,

        @Size(max = 100, message = "District must be at most 100 characters")
        String district,

        Boolean primary
) {
    private static final String LATITUDE_OUTSIDE_SRI_LANKA =
            "Latitude must be inside Sri Lanka (5.7 to 10.1). Check that latitude and longitude are not swapped";
    private static final String LONGITUDE_OUTSIDE_SRI_LANKA =
            "Longitude must be inside Sri Lanka (79.4 to 82.1). Check that latitude and longitude are not swapped";

    public AddressDto(
            String houseName,
            String houseNo,
            String streetAddress1,
            String streetAddress2,
            String zipCode,
            String city,
            String gnDivision,
            Double latitude,
            Double longitude
    ) {
        this(
            houseName,
            houseNo,
            streetAddress1,
            streetAddress2,
            zipCode,
            city,
            gnDivision,
            latitude,
            longitude,
            null,  // category
            null,  // categoryOther
            null,  // province
            null,  // district
            null   // primary
        );
    }

    public boolean hasCoordinates() {
        return latitude != null && longitude != null;
    }

    public String fullAddress() {
        return city + " (" + latitude + ", " + longitude + ")";
    }

}
