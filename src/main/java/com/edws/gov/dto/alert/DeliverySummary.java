package com.edws.gov.dto.alert;

import java.util.Map;

public record DeliverySummary(
        String alertId,
        long total,
        Map<String, Long> byStatus,
        Map<String, Map<String, Long>> byChannelAndStatus,
        Map<String, Long> byRecipientType
) {
}
