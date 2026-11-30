package com.edws.gov.controller;

import com.edws.gov.common.ApiResponse;
import com.edws.gov.dto.alert.AlertDocumentInfo;
import com.edws.gov.enums.Role;
import com.edws.gov.security.SecurityRoutes;
import com.edws.gov.security.annotation.HasRole;
import com.edws.gov.service.AlertDocumentService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping(SecurityRoutes.Alerts.BASE)
@HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN, Role.DIVISION_ADMIN,
        Role.APPROVER, Role.REVIEWER, Role.DRAWER, Role.GN_OFFICER, Role.FIELD_OFFICER})
public class AlertDocumentController {

    private final AlertDocumentService documentService;

    public AlertDocumentController(AlertDocumentService documentService) {
        this.documentService = documentService;
    }

    @GetMapping(SecurityRoutes.Alerts.DOCUMENT)
    public ResponseEntity<ApiResponse<AlertDocumentInfo>> info(@PathVariable String alertId) {
        return ResponseEntity.ok(ApiResponse.of("Alert document found", documentService.info(alertId)));
    }

    @GetMapping(SecurityRoutes.Alerts.DOCUMENT_PAGE)
    public ResponseEntity<byte[]> page(@PathVariable String alertId, @PathVariable int pageNumber) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.IMAGE_PNG)
                .body(documentService.pageImage(alertId, pageNumber));
    }

    @GetMapping(SecurityRoutes.Alerts.DOCUMENT_PDF)
    public ResponseEntity<byte[]> pdf(@PathVariable String alertId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"alert-" + alertId + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(documentService.pdf(alertId));
    }

    @HasRole({Role.DRAWER})
    @PutMapping(value = SecurityRoutes.Alerts.DOCUMENT_MAP_SNAPSHOT, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Void>> saveMapSnapshot(@PathVariable String alertId,
                                                             @RequestParam("file") MultipartFile file) {
        documentService.saveMapSnapshot(alertId, file);
        return ResponseEntity.ok(ApiResponse.message("Map saved for the alert document"));
    }
}
