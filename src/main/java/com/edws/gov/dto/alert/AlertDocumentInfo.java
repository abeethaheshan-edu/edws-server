package com.edws.gov.dto.alert;

import java.util.List;

public record AlertDocumentInfo(
        String alertId,
        String referenceCode,
        int pageCount,
        boolean finalDocument,
        List<String> pageImagePaths,
        String pdfPath
) {
}
