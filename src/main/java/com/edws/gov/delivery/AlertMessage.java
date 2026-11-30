package com.edws.gov.delivery;

import com.edws.gov.entity.DisasterAlert;

import java.util.List;

public record AlertMessage(
        String referenceCode,
        String title,
        String type,
        String severity,
        String areaName,
        String shortDescription,
        String description,
        String instructions,
        long households,
        long people,
        long properties,
        List<String> approvingOfficers
) {
    private static final int SHORT_DESCRIPTION_LENGTH = 160;

    public static AlertMessage of(DisasterAlert alert) {
        long households = alert.getImpact() == null ? 0 : alert.getImpact().getHouseholds();
        long people = alert.getImpact() == null ? 0 : alert.getImpact().getPeople();
        long properties = alert.getImpact() == null ? 0 : alert.getImpact().getProperties();
        List<String> officers = alert.getChain() == null ? List.of() : alert.getChain().stream()
                .filter(step -> step.getActedBy() != null)
                .map(step -> step.getActedBy().getName() + " (" + readable(step.getRole().name()) + ", "
                        + step.getActedBy().getEmail() + ")")
                .toList();
        return new AlertMessage(
                alert.getReferenceCode(),
                alert.getTitle(),
                readable(alert.getType() == null ? null : alert.getType().name()),
                readable(alert.getSeverity() == null ? null : alert.getSeverity().name()),
                alert.isIslandWide() ? "Whole island" : alert.getAreaName(),
                shorten(alert.getDescription()),
                alert.getDescription(),
                alert.getResponseNotes(),
                households,
                people,
                properties,
                officers);
    }

    private static String shorten(String text) {
        if (text == null) {
            return "";
        }
        String singleLine = text.replaceAll("\\s+", " ").trim();
        return singleLine.length() <= SHORT_DESCRIPTION_LENGTH
                ? singleLine : singleLine.substring(0, SHORT_DESCRIPTION_LENGTH - 3) + "...";
    }

    private static String readable(String constant) {
        if (constant == null || constant.isBlank()) {
            return "";
        }
        String lower = constant.replace('_', ' ').toLowerCase();
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
