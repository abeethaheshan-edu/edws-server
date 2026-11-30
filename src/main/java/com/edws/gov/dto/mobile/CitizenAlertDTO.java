package com.edws.gov.dto.mobile;

import com.edws.gov.dto.alert.AlertBoundaryPointDTO;
import com.edws.gov.dto.alert.AlertDocumentInfo;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.enums.AlertSeverity;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.DisasterType;

import java.time.Instant;
import java.util.List;

public record CitizenAlertDTO(
        String id,
        String referenceCode,
        String title,
        DisasterType type,
        AlertSeverity severity,
        boolean active,
        String description,
        String instructions,
        String areaName,
        boolean islandWide,
        List<AlertBoundaryPointDTO> boundary,
        Instant releasedAt,
        AlertDocumentInfo document
) {
    public static CitizenAlertDTO of(DisasterAlert alert, AlertDocumentInfo document) {
        List<AlertBoundaryPointDTO> boundary = alert.getBoundary() == null ? List.of()
                : alert.getBoundary().stream()
                        .map(point -> new AlertBoundaryPointDTO(point.getLat(), point.getLng()))
                        .toList();
        return new CitizenAlertDTO(
                alert.getId(),
                alert.getReferenceCode(),
                alert.getTitle(),
                alert.getType(),
                alert.getSeverity(),
                alert.getStatus() != null && alert.getStatus().canonical() == AlertStatus.APPROVED,
                alert.getDescription(),
                alert.getResponseNotes(),
                alert.isIslandWide() ? "Whole island" : alert.getAreaName(),
                alert.isIslandWide(),
                boundary,
                alert.getReleasedAt(),
                document);
    }
}
