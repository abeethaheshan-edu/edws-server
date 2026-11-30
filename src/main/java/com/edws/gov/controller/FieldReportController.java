package com.edws.gov.controller;

import com.edws.gov.common.ApiResponse;
import com.edws.gov.dto.PageResponseDTO;
import com.edws.gov.dto.field.FieldReportDTO;
import com.edws.gov.dto.field.FieldReportRequest;
import com.edws.gov.dto.field.FieldReportReviewRequest;
import com.edws.gov.enums.FieldReportStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.security.SecurityRoutes;
import com.edws.gov.security.annotation.HasRole;
import com.edws.gov.service.FieldReportService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping(SecurityRoutes.FieldReports.BASE)
public class FieldReportController {

    private final FieldReportService fieldReportService;

    public FieldReportController(FieldReportService fieldReportService) {
        this.fieldReportService = fieldReportService;
    }

    @HasRole({Role.FIELD_OFFICER})
    @PostMapping
    public ResponseEntity<ApiResponse<FieldReportDTO>> submit(@Valid @RequestBody FieldReportRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Field report sent to head office", fieldReportService.submit(request)));
    }

    @HasRole({Role.FIELD_OFFICER})
    @PostMapping(value = SecurityRoutes.FieldReports.IMAGES, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<FieldReportDTO>> addImage(@PathVariable String reportId,
                                                               @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(ApiResponse.of("Image added", fieldReportService.addImage(reportId, file)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.DRAWER, Role.FIELD_OFFICER})
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponseDTO<FieldReportDTO>>> list(
            @RequestParam(required = false) FieldReportStatus status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int pageSize) {
        return ResponseEntity.ok(ApiResponse.of("Field reports retrieved successfully",
                fieldReportService.listForCurrentUser(status, page, pageSize)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.DRAWER, Role.FIELD_OFFICER})
    @GetMapping(SecurityRoutes.FieldReports.BY_ID)
    public ResponseEntity<ApiResponse<FieldReportDTO>> findById(@PathVariable String reportId) {
        return ResponseEntity.ok(ApiResponse.of("Field report retrieved successfully",
                fieldReportService.findById(reportId)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.DRAWER, Role.FIELD_OFFICER})
    @GetMapping(SecurityRoutes.FieldReports.IMAGE)
    public ResponseEntity<byte[]> image(@PathVariable String reportId, @PathVariable String fileName) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.IMAGE_PNG)
                .body(fieldReportService.image(reportId, fileName));
    }

    @HasRole({Role.ADMIN})
    @PostMapping(SecurityRoutes.FieldReports.APPROVE)
    public ResponseEntity<ApiResponse<FieldReportDTO>> approve(
            @PathVariable String reportId,
            @Valid @RequestBody(required = false) FieldReportReviewRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Field report approved",
                fieldReportService.approve(reportId, request == null ? null : request.note())));
    }

    @HasRole({Role.ADMIN})
    @PostMapping(SecurityRoutes.FieldReports.REJECT)
    public ResponseEntity<ApiResponse<FieldReportDTO>> reject(
            @PathVariable String reportId,
            @Valid @RequestBody FieldReportReviewRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Field report rejected",
                fieldReportService.reject(reportId, request.note())));
    }
}
