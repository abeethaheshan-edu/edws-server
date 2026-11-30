package com.edws.gov.dto.field;

import jakarta.validation.constraints.Size;

public record FieldReportReviewRequest(
        @Size(max = 1000, message = "The note must be at most 1000 characters")
        String note
) {
}
