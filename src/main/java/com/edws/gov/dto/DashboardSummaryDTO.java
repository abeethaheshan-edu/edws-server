package com.edws.gov.dto;

import java.util.Map;

public record DashboardSummaryDTO(
        String role,
        String level,
        String areaName,
        long alertsTotal,
        Map<String, Long> alertsByStatus,
        long alertsAwaitingMe,
        long fieldReportsPending,
        long citizensInMyDivision,
        long officialsInMyArea,
        long thirdPartiesInMyArea
) {
}
