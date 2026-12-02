package com.edws.gov.service;

import com.edws.gov.enums.AlertStatus;
import com.edws.gov.dto.user.CitizenResponseDTO;
import com.edws.gov.dto.alert.AlertDocumentInfo;
import com.edws.gov.dto.mobile.CitizenAlertDTO;
import com.edws.gov.dto.mobile.DeviceRegistrationRequest;
import com.edws.gov.dto.user.UserResponseDTO;
import com.edws.gov.entity.AlertDelivery;
import com.edws.gov.entity.DeviceToken;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.User;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.AlertDeliveryRepository;
import com.edws.gov.repo.DeviceTokenRepository;
import com.edws.gov.repo.DisasterAlertRepository;
import com.edws.gov.repo.UserRepository;
import com.edws.gov.security.SecurityRoutes;
import com.edws.gov.security.SessionContext;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class CitizenMobileService {

    private static final String MOBILE_ALERTS = SecurityRoutes.Mobile.BASE + "/alerts";
    private static final List<AlertStatus> RELEASED_STATUSES =
            List.of(AlertStatus.APPROVED, AlertStatus.PUBLISHED, AlertStatus.CLOSED);

    private final AlertDeliveryRepository deliveryRepository;
    private final DisasterAlertRepository alertRepository;
    private final DeviceTokenRepository deviceTokenRepository;
    private final UserRepository userRepository;
    private final AlertDocumentService documentService;
    private final HouseholdRemoval householdRemoval;
    private final SessionContext session;

    public CitizenMobileService(AlertDeliveryRepository deliveryRepository,
                                DisasterAlertRepository alertRepository,
                                DeviceTokenRepository deviceTokenRepository,
                                UserRepository userRepository,
                                AlertDocumentService documentService,
                                HouseholdRemoval householdRemoval,
                                SessionContext session) {
        this.deliveryRepository = deliveryRepository;
        this.alertRepository = alertRepository;
        this.deviceTokenRepository = deviceTokenRepository;
        this.userRepository = userRepository;
        this.documentService = documentService;
        this.householdRemoval = householdRemoval;
        this.session = session;
    }

    public void registerDevice(DeviceRegistrationRequest request) {
        String userId = session.getCurrentUserId();
        DeviceToken device = deviceTokenRepository.findByToken(request.token().trim()).orElseGet(DeviceToken::new);
        device.setToken(request.token().trim());
        device.setUserId(userId);
        device.setPlatform(request.platform());
        deviceTokenRepository.save(device);
    }

    public void removeDevice(String token) {
        deviceTokenRepository.deleteByUserIdAndToken(session.getCurrentUserId(), token);
    }

    public List<CitizenAlertDTO> alertHistory() {
        Set<String> alertIds = new LinkedHashSet<>();
        deliveryRepository.findByUserIdOrderByQueuedAtDesc(session.getCurrentUserId()).stream()
                .map(AlertDelivery::getAlertId)
                .forEach(alertIds::add);
        alertRepository.findTop50ByIslandWideTrueAndStatusInOrderByReleasedAtDesc(RELEASED_STATUSES).stream()
                .map(DisasterAlert::getId)
                .forEach(alertIds::add);
        return alertRepository.findAllById(alertIds).stream()
                .filter(alert -> alert.getStatus() != null && alert.getStatus().isReleased())
                .sorted(Comparator.comparing(DisasterAlert::getReleasedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .map(this::toCitizenAlert)
                .toList();
    }

    public CitizenAlertDTO alert(String alertId) {
        return toCitizenAlert(receivedAlert(alertId));
    }

    public byte[] documentPage(String alertId, int pageNumber) {
        return documentService.pageImageOf(receivedAlert(alertId), pageNumber);
    }

    public byte[] documentPdf(String alertId) {
        return documentService.pdfOf(receivedAlert(alertId));
    }

    public CitizenResponseDTO myRegistration() {
        return CitizenResponseDTO.of(currentCitizen());
    }

    public void deleteMyRegistration() {
        householdRemoval.removeCitizenAndPersonalData(currentCitizen());
    }

    private User currentCitizen() {
        return userRepository.findById(session.getCurrentUserId())
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
    }

    private DisasterAlert receivedAlert(String alertId) {
        DisasterAlert alert = alertRepository.findById(alertId)
                .orElseThrow(() -> new ApiException(ErrorCode.ALERT_NOT_FOUND));
        boolean released = alert.getStatus() != null && alert.getStatus().isReleased();
        boolean sentToMe = alert.isIslandWide()
                || deliveryRepository.existsByAlertIdAndUserId(alertId, session.getCurrentUserId());
        if (!released || !sentToMe) {
            throw new ApiException(ErrorCode.ALERT_NOT_FOUND);
        }
        return alert;
    }

    private CitizenAlertDTO toCitizenAlert(DisasterAlert alert) {
        AlertDocumentInfo document = documentService.infoOf(alert, MOBILE_ALERTS);
        return CitizenAlertDTO.of(alert, document);
    }
}
