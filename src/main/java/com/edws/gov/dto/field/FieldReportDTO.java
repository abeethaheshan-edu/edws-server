package com.edws.gov.dto.field;

import com.edws.gov.entity.FieldReport;
import com.edws.gov.enums.DisasterType;
import com.edws.gov.enums.FieldReportStatus;
import com.edws.gov.security.SecurityRoutes;

import java.time.Instant;
import java.util.List;

public record FieldReportDTO(
        String id,
        String title,
        String description,
        DisasterType type,
        Double latitude,
        Double longitude,
        List<ObservationPointDTO> observationPoints,
        List<String> imagePaths,
        FieldReportStatus status,
        String submittedById,
        String submittedByName,
        String reviewedByName,
        String reviewNote,
        Instant submittedAt,
        Instant reviewedAt
) {
    public record ObservationPointDTO(Double lat, Double lng, String note) {
    }

    public static FieldReportDTO of(FieldReport report) {
        List<ObservationPointDTO> points = report.getObservationPoints() == null ? List.of()
                : report.getObservationPoints().stream()
                        .map(point -> new ObservationPointDTO(point.getLat(), point.getLng(), point.getNote()))
                        .toList();
        List<String> images = report.getImageFiles() == null ? List.of()
                : report.getImageFiles().stream()
                        .map(file -> SecurityRoutes.FieldReports.BASE + "/" + report.getId() + "/images/" + file)
                        .toList();
        return new FieldReportDTO(
                report.getId(), report.getTitle(), report.getDescription(), report.getType(),
                report.getLocation() == null ? null : report.getLocation().getY(),
                report.getLocation() == null ? null : report.getLocation().getX(),
                points, images, report.getStatus(),
                report.getSubmittedById(), report.getSubmittedByName(),
                report.getReviewedByName(), report.getReviewNote(),
                report.getSubmittedAt(), report.getReviewedAt());
    }
}
