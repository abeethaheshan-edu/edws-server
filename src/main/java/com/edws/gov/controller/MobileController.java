package com.edws.gov.controller;

import com.edws.gov.dto.user.CitizenResponseDTO;
import com.edws.gov.common.ApiResponse;
import com.edws.gov.dto.mobile.CitizenAlertDTO;
import com.edws.gov.dto.mobile.DeviceRegistrationRequest;
import com.edws.gov.dto.user.UserResponseDTO;
import com.edws.gov.enums.Role;
import com.edws.gov.security.SecurityRoutes;
import com.edws.gov.security.annotation.HasRole;
import com.edws.gov.service.CitizenMobileService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(SecurityRoutes.Mobile.BASE)
@HasRole({Role.USER})
public class MobileController {

    private final CitizenMobileService mobileService;

    public MobileController(CitizenMobileService mobileService) {
        this.mobileService = mobileService;
    }

    @PostMapping(SecurityRoutes.Mobile.DEVICES)
    public ResponseEntity<ApiResponse<Void>> registerDevice(@Valid @RequestBody DeviceRegistrationRequest request) {
        mobileService.registerDevice(request);
        return ResponseEntity.ok(ApiResponse.message("Device registered for push alerts"));
    }

    @DeleteMapping(SecurityRoutes.Mobile.DEVICES)
    public ResponseEntity<ApiResponse<Void>> removeDevice(@RequestParam String token) {
        mobileService.removeDevice(token);
        return ResponseEntity.ok(ApiResponse.message("Device removed"));
    }

    @GetMapping(SecurityRoutes.Mobile.ALERTS)
    public ResponseEntity<ApiResponse<List<CitizenAlertDTO>>> alertHistory() {
        return ResponseEntity.ok(ApiResponse.of("Alert history retrieved successfully", mobileService.alertHistory()));
    }

    @GetMapping(SecurityRoutes.Mobile.ALERT_BY_ID)
    public ResponseEntity<ApiResponse<CitizenAlertDTO>> alert(@PathVariable String alertId) {
        return ResponseEntity.ok(ApiResponse.of("Alert retrieved successfully", mobileService.alert(alertId)));
    }

    @GetMapping(SecurityRoutes.Mobile.ALERT_DOCUMENT_PAGE)
    public ResponseEntity<byte[]> documentPage(@PathVariable String alertId, @PathVariable int pageNumber) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.IMAGE_PNG)
                .body(mobileService.documentPage(alertId, pageNumber));
    }

    @GetMapping(SecurityRoutes.Mobile.ALERT_DOCUMENT_PDF)
    public ResponseEntity<byte[]> documentPdf(@PathVariable String alertId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PDF)
                .body(mobileService.documentPdf(alertId));
    }

    @GetMapping(SecurityRoutes.Mobile.ME)
    public ResponseEntity<ApiResponse<CitizenResponseDTO>> myRegistration() {
        return ResponseEntity.ok(ApiResponse.of("Registration retrieved successfully", mobileService.myRegistration()));
    }

    @DeleteMapping(SecurityRoutes.Mobile.ME)
    public ResponseEntity<ApiResponse<Void>> deleteMyRegistration() {
        mobileService.deleteMyRegistration();
        return ResponseEntity.ok(ApiResponse.message("Your registration and personal data have been deleted"));
    }
}
