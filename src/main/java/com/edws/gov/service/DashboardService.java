package com.edws.gov.service;

import com.edws.gov.dto.DashboardSummaryDTO;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.ThirdParty;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.FieldReportStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.security.SessionContext;
import com.edws.gov.workflow.AlertVisibility;
import com.edws.gov.workflow.AlertWorkflow;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Service
public class DashboardService {

    private final MongoTemplate mongoTemplate;
    private final FieldReportServiceCounts fieldReportCounts;
    private final SessionContext session;

    public DashboardService(MongoTemplate mongoTemplate,
                            FieldReportServiceCounts fieldReportCounts,
                            SessionContext session) {
        this.mongoTemplate = mongoTemplate;
        this.fieldReportCounts = fieldReportCounts;
        this.session = session;
    }

    public DashboardSummaryDTO summary() {
        User viewer = session.getCurrentUser();

        Query visibleAlerts = new Query();
        AlertVisibility.criteriaFor(viewer).ifPresent(visibleAlerts::addCriteria);
        List<DisasterAlert> alerts = mongoTemplate.find(visibleAlerts, DisasterAlert.class);

        Map<String, Long> byStatus = alerts.stream().collect(Collectors.groupingBy(
                alert -> alert.getStatus() == null ? "UNKNOWN" : alert.getStatus().canonical().name(),
                TreeMap::new, Collectors.counting()));
        long awaitingMe = alerts.stream().filter(alert -> AlertWorkflow.isTurnOf(alert, viewer)).count();

        long fieldReportsPending = isHeadOffice(viewer)
                ? fieldReportCounts.countByStatus(FieldReportStatus.SUBMITTED) : 0;
        long citizens = viewer.getRole() == Role.GN_OFFICER && viewer.getGnDivision() != null
                ? countCitizens(viewer.getGnDivision()) : 0;
        long officials = viewer.getRole() != null && viewer.getRole().isAdminRole() ? countOfficials(viewer) : 0;
        long thirdParties = countThirdParties(viewer);

        return new DashboardSummaryDTO(
                viewer.getRole() == null ? null : viewer.getRole().name(),
                viewer.level() == null ? null : viewer.level().name(),
                areaName(viewer),
                alerts.size(),
                byStatus,
                awaitingMe,
                fieldReportsPending,
                citizens,
                officials,
                thirdParties);
    }

    private long countCitizens(GnDivision division) {
        return mongoTemplate.count(Query.query(Criteria.where("role").is(Role.USER)
                .and("gnDivision").is(division)), User.class);
    }

    private long countOfficials(User admin) {
        Query query = new Query(Criteria.where("role").ne(Role.USER));
        switch (admin.level()) {
            case PROVINCE -> {
                if (admin.getProvince() == null) {
                    return 0;
                }
                query.addCriteria(Criteria.where("province").is(admin.getProvince()));
            }
            case DISTRICT -> {
                if (admin.getDistrict() == null) {
                    return 0;
                }
                query.addCriteria(Criteria.where("district").is(admin.getDistrict()));
            }
            default -> {
            }
        }
        return mongoTemplate.count(query, User.class);
    }

    private long countThirdParties(User viewer) {
        Query query = Query.query(Criteria.where("active").is(true));
        if (viewer.level() == com.edws.gov.enums.AdministrativeScope.DISTRICT && viewer.getDistrict() != null) {
            query.addCriteria(Criteria.where("districtId").is(viewer.getDistrict().getId()));
        } else if (viewer.level() == com.edws.gov.enums.AdministrativeScope.PROVINCE && viewer.getProvince() != null) {
            query.addCriteria(Criteria.where("provinceId").is(viewer.getProvince().getId()));
        }
        return mongoTemplate.count(query, ThirdParty.class);
    }

    private boolean isHeadOffice(User viewer) {
        return viewer.getRole() == Role.ADMIN || viewer.getRole() == Role.SUPER_ADMIN
                || (viewer.level() == com.edws.gov.enums.AdministrativeScope.NATIONAL
                && viewer.getRole() != Role.FIELD_OFFICER);
    }

    private String areaName(User viewer) {
        if (viewer.getGnDivision() != null) {
            return viewer.getGnDivision().getName();
        }
        if (viewer.getDsDivision() != null) {
            return viewer.getDsDivision().getName();
        }
        if (viewer.getDistrict() != null) {
            return viewer.getDistrict().getName();
        }
        if (viewer.getProvince() != null) {
            return viewer.getProvince().getName();
        }
        return "Sri Lanka";
    }
}
