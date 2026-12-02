package com.edws.gov.controller;

import com.edws.gov.common.ApiResponse;
import com.edws.gov.dto.PageResponseDTO;
import com.edws.gov.dto.alert.AlertAcknowledgementDTO;
import com.edws.gov.dto.alert.AlertDecisionRequest;
import com.edws.gov.dto.alert.AlertRequestDTO;
import com.edws.gov.dto.alert.AlertWorkflowDTO;
import com.edws.gov.dto.alert.DeliverySummary;
import com.edws.gov.dto.alert.ImmediateRequest;
import com.edws.gov.dto.alert.StepAssignmentRequest;
import com.edws.gov.dto.impact.ImpactPreviewRequest;
import com.edws.gov.dto.impact.ImpactReport;
import com.edws.gov.dto.alert.AlertResponseDTO;
import com.edws.gov.dto.alert.AlertStatusRequestDTO;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.DisasterType;
import com.edws.gov.enums.Role;
import com.edws.gov.security.SecurityRoutes;
import com.edws.gov.security.annotation.HasRole;
import com.edws.gov.service.AlertWorkflowService;
import com.edws.gov.service.DeliveryReportService;
import com.edws.gov.service.DisasterAlertService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping(SecurityRoutes.Alerts.BASE)
public class DisasterAlertController {

    private final DisasterAlertService alertService;
    private final AlertWorkflowService workflowService;
    private final DeliveryReportService deliveryReportService;

    public DisasterAlertController(DisasterAlertService alertService,
                                   AlertWorkflowService workflowService,
                                   DeliveryReportService deliveryReportService) {
        this.alertService = alertService;
        this.workflowService = workflowService;
        this.deliveryReportService = deliveryReportService;
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN,
            Role.DIVISION_ADMIN, Role.APPROVER, Role.REVIEWER, Role.DRAWER, Role.GN_OFFICER, Role.FIELD_OFFICER})
    @GetMapping(SecurityRoutes.Alerts.ALL)
    public ResponseEntity<ApiResponse<PageResponseDTO<AlertResponseDTO>>> findAll(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(required = false) DisasterType type,
            @RequestParam(required = false) AlertStatus status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int pageSize) {

        return ResponseEntity.ok(ApiResponse.of("Alerts retrieved successfully",
                alertService.findAll(search, type, status, page, pageSize)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN,
            Role.DIVISION_ADMIN, Role.APPROVER, Role.REVIEWER, Role.DRAWER, Role.GN_OFFICER, Role.FIELD_OFFICER})
    @GetMapping(SecurityRoutes.Alerts.DETAILS)
    public ResponseEntity<ApiResponse<AlertResponseDTO>> findById(@PathVariable String alertId) {
        return ResponseEntity.ok(ApiResponse.of("Alert retrieved successfully",
                alertService.findById(alertId)));
    }

    @HasRole({Role.DRAWER})
    @PostMapping(SecurityRoutes.Alerts.CREATE)
    public ResponseEntity<ApiResponse<AlertResponseDTO>> create(
            @Valid @RequestBody AlertRequestDTO request,
            @RequestParam(defaultValue = "PENDING") AlertStatus status) {

        AlertResponseDTO created = alertService.create(request, status);

        return ResponseEntity
                .created(URI.create(SecurityRoutes.Alerts.BASE + "/" + created.id()))
                .body(ApiResponse.of("Alert saved successfully", created));
    }

    @HasRole({Role.DRAWER})
    @PutMapping(SecurityRoutes.Alerts.BY_ID)
    public ResponseEntity<ApiResponse<AlertResponseDTO>> update(
            @PathVariable String alertId,
            @Valid @RequestBody AlertRequestDTO request,
            @RequestParam(defaultValue = "PENDING") AlertStatus status) {

        return ResponseEntity.ok(ApiResponse.of("Alert updated successfully",
                alertService.update(alertId, request, status)));
    }

    @HasRole({Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PutMapping(SecurityRoutes.Alerts.STATUS)
    public ResponseEntity<ApiResponse<AlertResponseDTO>> changeStatus(
            @PathVariable String alertId,
            @Valid @RequestBody AlertStatusRequestDTO request) {

        return ResponseEntity.ok(ApiResponse.of("Alert status updated successfully",
                alertService.changeStatus(alertId, request)));
    }

    @HasRole({Role.DRAWER})
    @DeleteMapping(SecurityRoutes.Alerts.BY_ID)
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable String alertId) {
        alertService.delete(alertId);
        return ResponseEntity.ok(ApiResponse.message("Alert deleted successfully"));
    }

    @GetMapping(SecurityRoutes.Alerts.WORKFLOW)
    public ResponseEntity<ApiResponse<AlertWorkflowDTO>> workflow(@PathVariable String alertId) {
        return ResponseEntity.ok(ApiResponse.of("Approval chain retrieved successfully",
                workflowService.workflow(alertId)));
    }

    @HasRole({Role.DRAWER})
    @PostMapping(SecurityRoutes.Alerts.SUBMIT)
    public ResponseEntity<ApiResponse<AlertResponseDTO>> submit(@PathVariable String alertId) {
        return ResponseEntity.ok(ApiResponse.of("Alert submitted for review",
                AlertResponseDTO.from(workflowService.submit(alertId))));
    }

    @HasRole({Role.REVIEWER, Role.APPROVER, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PostMapping(SecurityRoutes.Alerts.APPROVE)
    public ResponseEntity<ApiResponse<AlertWorkflowDTO>> approve(
            @PathVariable String alertId,
            @Valid @RequestBody(required = false) AlertDecisionRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Approval recorded",
                workflowService.approve(alertId, request == null ? null : request.note(),
                        request != null && request.releasesNow())));
    }

    @HasRole({Role.REVIEWER, Role.APPROVER, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PostMapping(SecurityRoutes.Alerts.REVISION)
    public ResponseEntity<ApiResponse<AlertWorkflowDTO>> requestRevision(
            @PathVariable String alertId,
            @Valid @RequestBody AlertDecisionRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Revision requested",
                workflowService.requestRevision(alertId, request.note())));
    }

    @HasRole({Role.REVIEWER, Role.APPROVER, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PostMapping(SecurityRoutes.Alerts.REJECT)
    public ResponseEntity<ApiResponse<AlertWorkflowDTO>> reject(
            @PathVariable String alertId,
            @Valid @RequestBody AlertDecisionRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Alert rejected",
                workflowService.reject(alertId, request.note())));
    }

    @HasRole({Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PutMapping(SecurityRoutes.Alerts.STEP_ASSIGNEE)
    public ResponseEntity<ApiResponse<AlertWorkflowDTO>> assignStep(
            @PathVariable String alertId,
            @PathVariable int stepOrder,
            @Valid @RequestBody StepAssignmentRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Step assigned",
                workflowService.assignStep(alertId, stepOrder, request.userId())));
    }

    @HasRole({Role.ADMIN})
    @PutMapping(SecurityRoutes.Alerts.IMMEDIATE)
    public ResponseEntity<ApiResponse<AlertWorkflowDTO>> changeImmediate(
            @PathVariable String alertId,
            @Valid @RequestBody ImmediateRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Alert route updated",
                workflowService.changeImmediate(alertId, request.immediate())));
    }

    @HasRole({Role.DIVISION_ADMIN, Role.ADMIN, Role.APPROVER})
    @PostMapping(SecurityRoutes.Alerts.ACKNOWLEDGE)
    public ResponseEntity<ApiResponse<AlertWorkflowDTO>> acknowledge(@PathVariable String alertId) {
        return ResponseEntity.ok(ApiResponse.of("Receipt recorded", workflowService.acknowledge(alertId)));
    }

    @GetMapping(SecurityRoutes.Alerts.ACKNOWLEDGEMENTS)
    public ResponseEntity<ApiResponse<List<AlertAcknowledgementDTO>>> acknowledgements(@PathVariable String alertId) {
        return ResponseEntity.ok(ApiResponse.of("Acknowledgements retrieved successfully",
                workflowService.workflow(alertId).acknowledgements()));
    }

    @HasRole({Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PostMapping(SecurityRoutes.Alerts.HEAD_OFFICE_REVISION)
    public ResponseEntity<ApiResponse<AlertWorkflowDTO>> requestHeadOfficeRevision(
            @PathVariable String alertId,
            @Valid @RequestBody AlertDecisionRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Revision request sent to head office",
                workflowService.requestHeadOfficeRevision(alertId, request.note())));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN, Role.APPROVER, Role.REVIEWER, Role.DRAWER})
    @PostMapping(SecurityRoutes.Alerts.IMPACT_PREVIEW)
    public ResponseEntity<ApiResponse<ImpactReport>> previewImpact(@Valid @RequestBody ImpactPreviewRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Affected area calculated", alertService.previewImpact(request)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN, Role.DIVISION_ADMIN,
            Role.APPROVER, Role.REVIEWER, Role.DRAWER})
    @GetMapping(SecurityRoutes.Alerts.IMPACT)
    public ResponseEntity<ApiResponse<ImpactReport>> impact(@PathVariable String alertId) {
        return ResponseEntity.ok(ApiResponse.of("Affected area calculated", alertService.impactOf(alertId)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN, Role.APPROVER, Role.REVIEWER, Role.DRAWER})
    @GetMapping(SecurityRoutes.Alerts.DELIVERIES)
    public ResponseEntity<ApiResponse<DeliverySummary>> deliveries(@PathVariable String alertId) {
        return ResponseEntity.ok(ApiResponse.of("Delivery record retrieved successfully",
                deliveryReportService.summary(alertId)));
    }

    @HasRole({Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PostMapping(SecurityRoutes.Alerts.DELIVERIES_RETRY)
    public ResponseEntity<ApiResponse<DeliverySummary>> retryDeliveries(@PathVariable String alertId) {
        return ResponseEntity.ok(ApiResponse.of("Failed deliveries queued again",
                deliveryReportService.retry(alertId)));
    }
}
