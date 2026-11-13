package com.edws.gov.document;

import com.edws.gov.geo.GeoMath.LatLng;

import java.awt.image.BufferedImage;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record AlertDocumentContent(
        String referenceCode,
        String title,
        String disasterType,
        String severity,
        String status,
        String creationLevel,
        boolean islandWide,
        String areaName,
        List<String> affectedDistricts,
        String description,
        String responseNotes,
        Integer criticalInfrastructure,
        Integer displacedFamilies,
        Integer casualties,
        String createdBy,
        Instant submittedAt,
        Instant releasedAt,
        List<LatLng> boundary,
        BufferedImage mapSnapshot,
        double areaSquareKm,
        long properties,
        Map<String, Long> propertiesByCategory,
        long households,
        long people,
        List<AreaRow> districts,
        List<AreaRow> gnDivisions,
        List<ContactRow> thirdParties,
        List<ApprovalRow> approvals
) {
    public record AreaRow(String name, long properties, long households, long people) {
    }

    public record ContactRow(String name, String type, String phone, String address, boolean insideAffectedArea) {
    }

    public record ApprovalRow(int order, String stage, String role, String level, String area,
                              String status, String actedBy, Instant actedAt) {
    }
}
