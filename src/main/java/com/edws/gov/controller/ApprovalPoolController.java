package com.edws.gov.controller;

import com.edws.gov.common.ApiResponse;
import com.edws.gov.dto.pool.AvailabilityChangeDTO;
import com.edws.gov.dto.pool.AvailabilityRequest;
import com.edws.gov.dto.pool.PoolTeamDTO;
import com.edws.gov.dto.pool.UnassignedStepDTO;
import com.edws.gov.enums.Role;
import com.edws.gov.security.SecurityRoutes;
import com.edws.gov.security.annotation.HasRole;
import com.edws.gov.service.ApprovalPoolService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(SecurityRoutes.ApprovalPool.BASE)
public class ApprovalPoolController {

    private final ApprovalPoolService poolService;

    public ApprovalPoolController(ApprovalPoolService poolService) {
        this.poolService = poolService;
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @GetMapping
    public ResponseEntity<ApiResponse<PoolTeamDTO>> pool() {
        return ResponseEntity.ok(ApiResponse.of("Approver pool retrieved successfully", poolService.poolOfMyArea()));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @GetMapping(SecurityRoutes.ApprovalPool.UNASSIGNED)
    public ResponseEntity<ApiResponse<List<UnassignedStepDTO>>> unassigned() {
        return ResponseEntity.ok(ApiResponse.of("Steps waiting for an Admin", poolService.stepsWaitingForMe()));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @GetMapping(SecurityRoutes.ApprovalPool.AVAILABILITY_LOG)
    public ResponseEntity<ApiResponse<List<AvailabilityChangeDTO>>> availabilityLog(@PathVariable String userId) {
        return ResponseEntity.ok(ApiResponse.of("Availability record retrieved successfully",
                poolService.availabilityLogOf(userId)));
    }

    @HasRole({Role.APPROVER, Role.REVIEWER, Role.DRAWER, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PutMapping(SecurityRoutes.ApprovalPool.MY_AVAILABILITY)
    public ResponseEntity<ApiResponse<Boolean>> changeMyAvailability(@Valid @RequestBody AvailabilityRequest request) {
        boolean available = poolService.changeMyAvailability(request.available());
        return ResponseEntity.ok(ApiResponse.of(available ? "You are available" : "You are away", available));
    }
}
