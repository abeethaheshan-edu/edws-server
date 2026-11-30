package com.edws.gov.controller;

import com.edws.gov.common.ApiResponse;
import com.edws.gov.dto.impact.ThirdPartyDTO;
import com.edws.gov.dto.impact.ThirdPartyRequest;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.ThirdPartyType;
import com.edws.gov.security.SecurityRoutes;
import com.edws.gov.security.annotation.HasRole;
import com.edws.gov.service.ThirdPartyService;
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

import java.util.List;

@RestController
@RequestMapping(SecurityRoutes.ThirdParties.BASE)
public class ThirdPartyController {

    private final ThirdPartyService thirdPartyService;

    public ThirdPartyController(ThirdPartyService thirdPartyService) {
        this.thirdPartyService = thirdPartyService;
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN, Role.DIVISION_ADMIN,
            Role.APPROVER, Role.REVIEWER, Role.DRAWER, Role.GN_OFFICER, Role.FIELD_OFFICER})
    @GetMapping
    public ResponseEntity<ApiResponse<List<ThirdPartyDTO>>> find(
            @RequestParam(required = false) String districtId,
            @RequestParam(required = false) ThirdPartyType type) {
        return ResponseEntity.ok(ApiResponse.of(thirdPartyService.find(districtId, type)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PostMapping
    public ResponseEntity<ApiResponse<ThirdPartyDTO>> register(@Valid @RequestBody ThirdPartyRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Third party registered", thirdPartyService.register(request)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PutMapping(SecurityRoutes.ThirdParties.BY_ID)
    public ResponseEntity<ApiResponse<ThirdPartyDTO>> update(@PathVariable String thirdPartyId,
                                                             @Valid @RequestBody ThirdPartyRequest request) {
        return ResponseEntity.ok(ApiResponse.of("Third party updated", thirdPartyService.update(thirdPartyId, request)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @DeleteMapping(SecurityRoutes.ThirdParties.BY_ID)
    public ResponseEntity<ApiResponse<Void>> deactivate(@PathVariable String thirdPartyId) {
        thirdPartyService.deactivate(thirdPartyId);
        return ResponseEntity.ok(ApiResponse.message("Third party removed"));
    }
}
