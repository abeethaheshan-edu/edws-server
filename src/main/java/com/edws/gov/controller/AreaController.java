package com.edws.gov.controller;

import com.edws.gov.common.ApiResponse;
import com.edws.gov.dto.area.AreaDTO;
import com.edws.gov.dto.area.AreaImportResult;
import com.edws.gov.dto.area.DsDivisionRequest;
import com.edws.gov.dto.area.GnDivisionRequest;
import com.edws.gov.enums.Role;
import com.edws.gov.security.SecurityRoutes;
import com.edws.gov.security.annotation.HasRole;
import com.edws.gov.service.AreaService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequestMapping(SecurityRoutes.Areas.BASE)
public class AreaController {

    private final AreaService areaService;

    public AreaController(AreaService areaService) {
        this.areaService = areaService;
    }

    @GetMapping(SecurityRoutes.Areas.PROVINCES)
    public ResponseEntity<ApiResponse<List<AreaDTO>>> provinces() {
        return ResponseEntity.ok(ApiResponse.of(areaService.provinces()));
    }

    @GetMapping(SecurityRoutes.Areas.DISTRICTS)
    public ResponseEntity<ApiResponse<List<AreaDTO>>> districts(@RequestParam(required = false) String provinceId) {
        return ResponseEntity.ok(ApiResponse.of(areaService.districts(provinceId)));
    }

    @GetMapping(SecurityRoutes.Areas.DS_DIVISIONS)
    public ResponseEntity<ApiResponse<List<AreaDTO>>> dsDivisions(
            @RequestParam(required = false) String districtId,
            @RequestParam(required = false) String district) {
        return ResponseEntity.ok(ApiResponse.of(areaService.dsDivisions(districtId, district)));
    }

    @GetMapping(SecurityRoutes.Areas.GN_DIVISIONS)
    public ResponseEntity<ApiResponse<List<AreaDTO>>> gnDivisions(
            @RequestParam(required = false) String dsDivisionId,
            @RequestParam(required = false) String districtId,
            @RequestParam(required = false) String dsDivision,
            @RequestParam(required = false) String district) {
        return ResponseEntity.ok(ApiResponse.of(
                areaService.gnDivisions(dsDivisionId, districtId, dsDivision, district)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PostMapping(SecurityRoutes.Areas.DS_DIVISIONS)
    public ResponseEntity<ApiResponse<AreaDTO>> saveDsDivision(@Valid @RequestBody DsDivisionRequest request) {
        return ResponseEntity.ok(ApiResponse.of("DS division saved", areaService.saveDsDivision(request)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN})
    @PostMapping(SecurityRoutes.Areas.DS_DIVISIONS_IMPORT)
    public ResponseEntity<ApiResponse<AreaImportResult>> importDsDivisions(
            @RequestBody @NotEmpty(message = "At least one DS division is required")
            List<@Valid DsDivisionRequest> requests) {
        return ResponseEntity.ok(ApiResponse.of("DS divisions imported", areaService.importDsDivisions(requests)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN, Role.DIVISION_ADMIN})
    @PostMapping(SecurityRoutes.Areas.GN_DIVISIONS)
    public ResponseEntity<ApiResponse<AreaDTO>> saveGnDivision(@Valid @RequestBody GnDivisionRequest request) {
        return ResponseEntity.ok(ApiResponse.of("GN division saved", areaService.saveGnDivision(request)));
    }

    @HasRole({Role.SUPER_ADMIN, Role.ADMIN, Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN, Role.DIVISION_ADMIN})
    @PostMapping(SecurityRoutes.Areas.GN_DIVISIONS_IMPORT)
    public ResponseEntity<ApiResponse<AreaImportResult>> importGnDivisions(
            @RequestBody @NotEmpty(message = "At least one GN division is required")
            List<@Valid GnDivisionRequest> requests) {
        return ResponseEntity.ok(ApiResponse.of("GN divisions imported", areaService.importGnDivisions(requests)));
    }
}
