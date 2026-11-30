package com.edws.gov.service;

import com.edws.gov.dto.PageResponseDTO;
import com.edws.gov.dto.alert.AlertRequestDTO;
import com.edws.gov.dto.alert.AlertResponseDTO;
import com.edws.gov.dto.alert.AlertStatusRequestDTO;
import com.edws.gov.dto.impact.ImpactPreviewRequest;
import com.edws.gov.dto.impact.ImpactReport;
import com.edws.gov.entity.AlertCounter;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.District;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.AreaScope;
import com.edws.gov.enums.DisasterType;
import com.edws.gov.enums.Role;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.geo.GeoMath;
import com.edws.gov.geo.GeoMath.LatLng;
import com.edws.gov.repo.DisasterAlertRepository;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.security.SessionContext;
import com.edws.gov.workflow.AlertVisibility;
import com.edws.gov.workflow.AlertWorkflow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class DisasterAlertService {

    private static final Logger log = LoggerFactory.getLogger(DisasterAlertService.class);

    private final DisasterAlertRepository alertRepository;
    private final DistrictRepository districtRepository;
    private final AlertWorkflowService workflowService;
    private final ImpactService impactService;
    private final MongoTemplate mongoTemplate;
    private final SessionContext session;

    public DisasterAlertService(DisasterAlertRepository alertRepository,
                                DistrictRepository districtRepository,
                                AlertWorkflowService workflowService,
                                ImpactService impactService,
                                MongoTemplate mongoTemplate,
                                SessionContext session) {
        this.alertRepository = alertRepository;
        this.districtRepository = districtRepository;
        this.workflowService = workflowService;
        this.impactService = impactService;
        this.mongoTemplate = mongoTemplate;
        this.session = session;
    }

    public PageResponseDTO<AlertResponseDTO> findAll(String search,
                                                     DisasterType type,
                                                     AlertStatus status,
                                                     int page,
                                                     int pageSize) {
        User viewer = session.getCurrentUser();
        Pageable pageable = PageRequest.of(
                Math.max(0, page - 1),
                pageSize <= 0 ? 10 : pageSize,
                Sort.by(Sort.Direction.DESC, "updatedAt"));

        List<Criteria> filters = new ArrayList<>();
        AlertVisibility.criteriaFor(viewer).ifPresent(filters::add);
        if (search != null && !search.isBlank()) {
            String quoted = Pattern.quote(search.trim());
            filters.add(new Criteria().orOperator(
                    Criteria.where("title").regex(quoted, "i"),
                    Criteria.where("referenceCode").regex(quoted, "i"),
                    Criteria.where("areaName").regex(quoted, "i")));
        }
        if (type != null) {
            filters.add(Criteria.where("type").is(type));
        }
        if (status != null) {
            filters.add(Criteria.where("status").is(status));
        }
        Query query = filters.isEmpty()
                ? new Query()
                : new Query(new Criteria().andOperator(filters.toArray(new Criteria[0])));

        long total = mongoTemplate.count(query, DisasterAlert.class);
        List<DisasterAlert> alerts = mongoTemplate.find(query.with(pageable), DisasterAlert.class);
        Page<DisasterAlert> result = new PageImpl<>(alerts, pageable, total);

        return PageResponseDTO.of(result, AlertResponseDTO::from);
    }

    public ImpactReport impactOf(String alertId) {
        return impactService.forAlert(workflowService.loadVisible(alertId, session.getCurrentUser()));
    }

    public ImpactReport previewImpact(ImpactPreviewRequest request) {
        return impactService.preview(request.boundary());
    }

    public AlertResponseDTO findById(String alertId) {
        return AlertResponseDTO.from(workflowService.loadVisible(alertId, session.getCurrentUser()));
    }

    public AlertResponseDTO create(AlertRequestDTO request, AlertStatus requestedStatus) {
        User drawer = session.getCurrentUser();
        AdministrativeScope level = drawingLevelOf(drawer);
        boolean submitNow = submitsNow(requestedStatus);

        Instant now = Instant.now();
        DisasterAlert alert = DisasterAlert.builder()
                .referenceCode(nextReferenceCode(request.type()))
                .status(AlertStatus.DRAFT)
                .creationLevel(level)
                .originProvinceId(drawer.getProvince() == null ? null : drawer.getProvince().getId())
                .originDistrictId(drawer.getDistrict() == null ? null : drawer.getDistrict().getId())
                .createdById(drawer.getId())
                .createdByName(drawer.getProfile() != null && drawer.getProfile().getFullName() != null
                        ? drawer.getProfile().getFullName() : drawer.getEmail())
                .createdByEmail(drawer.getEmail())
                .createdAt(now)
                .updatedAt(now)
                .build();

        apply(alert, request, drawer);

        DisasterAlert saved = alertRepository.save(alert);
        if (submitNow) {
            saved = workflowService.submit(saved, drawer);
        }
        log.info("Alert {} created by {}", saved.getReferenceCode(), drawer.getId());
        return AlertResponseDTO.from(saved);
    }

    public AlertResponseDTO update(String alertId, AlertRequestDTO request, AlertStatus requestedStatus) {
        User drawer = session.getCurrentUser();
        DisasterAlert alert = workflowService.loadVisible(alertId, drawer);
        assertTeamDrawer(drawer, alert);
        if (!isWithDrawer(alert)) {
            throw new ApiException(ErrorCode.INVALID_ALERT_STATE,
                    "An alert can be edited only as a draft or when it has been returned to the Drawer");
        }

        apply(alert, request, drawer);
        alert.setUpdatedAt(Instant.now());
        DisasterAlert saved = alertRepository.save(alert);
        if (submitsNow(requestedStatus)) {
            saved = workflowService.submit(saved, drawer);
        }
        return AlertResponseDTO.from(saved);
    }

    public AlertResponseDTO changeStatus(String alertId, AlertStatusRequestDTO request) {
        User actor = session.getCurrentUser();
        DisasterAlert alert = workflowService.loadVisible(alertId, actor);
        if (request.status() != AlertStatus.CLOSED) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER,
                    "Only closing is done here. Release happens through the approval chain");
        }
        if (alert.getStatus() == null || alert.getStatus().canonical() != AlertStatus.APPROVED) {
            throw new ApiException(ErrorCode.INVALID_ALERT_STATE, "Only a released alert can be closed");
        }
        boolean nationalAdmin = actor.getRole() == Role.ADMIN;
        boolean creatingLevelAdmin = actor.getRole() != null && actor.getRole().isAdminRole()
                && AlertVisibility.isOnCreatingTeam(actor, alert);
        if (!nationalAdmin && !creatingLevelAdmin) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Only the Admin of the creating level can close this alert");
        }
        alert.setStatus(AlertStatus.CLOSED);
        alert.setUpdatedAt(Instant.now());
        DisasterAlert saved = alertRepository.save(alert);
        workflowService.recordClosed(saved, actor, request.note());
        log.info("Alert {} closed by {}", saved.getReferenceCode(), actor.getId());
        return AlertResponseDTO.from(saved);
    }

    public void delete(String alertId) {
        User drawer = session.getCurrentUser();
        DisasterAlert alert = workflowService.loadVisible(alertId, drawer);
        assertTeamDrawer(drawer, alert);
        if (alert.getStatus() != AlertStatus.DRAFT) {
            throw new ApiException(ErrorCode.INVALID_ALERT_STATE, "Only a draft can be deleted");
        }
        alertRepository.delete(alert);
        log.info("Draft alert {} deleted", alert.getReferenceCode());
    }

    private AdministrativeScope drawingLevelOf(User drawer) {
        AdministrativeScope level = drawer.level();
        boolean hasArea = level == AdministrativeScope.NATIONAL
                || (level == AdministrativeScope.PROVINCE && drawer.getProvince() != null)
                || (level == AdministrativeScope.DISTRICT && drawer.getDistrict() != null);
        if (drawer.getRole() != Role.DRAWER || !hasArea) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Only a Drawer creates alerts");
        }
        return level;
    }

    private void assertTeamDrawer(User drawer, DisasterAlert alert) {
        if (drawer.getRole() != Role.DRAWER || !AlertVisibility.isOnCreatingTeam(drawer, alert)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Only a Drawer of the creating team can change this alert");
        }
    }

    private boolean isWithDrawer(DisasterAlert alert) {
        return alert.getStatus() == AlertStatus.DRAFT || AlertWorkflow.isReturnedToDrawer(alert);
    }

    private boolean submitsNow(AlertStatus requestedStatus) {
        if (requestedStatus == null) {
            return true;
        }
        AlertStatus status = requestedStatus.canonical();
        if (status == AlertStatus.DRAFT) {
            return false;
        }
        if (status == AlertStatus.PENDING) {
            return true;
        }
        throw new ApiException(ErrorCode.INVALID_PARAMETER, "An alert can only be saved as DRAFT or submitted as PENDING");
    }

    private void apply(DisasterAlert alert, AlertRequestDTO request, User drawer) {
        boolean islandWide = Boolean.TRUE.equals(request.islandWide());
        List<LatLng> corners = ImpactService.cornersOf(request.boundary());
        if (!islandWide) {
            ImpactService.assertValidPolygon(corners);
        }
        if (!islandWide && (request.areaName() == null || request.areaName().isBlank())) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "Specific area is required");
        }

        alert.setIslandWide(islandWide);
        alert.setImmediateRequested(Boolean.TRUE.equals(request.immediateRequested()));
        alert.setTitle(request.title().trim());
        alert.setType(request.type());
        alert.setSeverity(request.severity());
        alert.setDescription(request.description().trim());
        alert.setAreaScope(request.areaScope());
        alert.setAreaName(islandWide && (request.areaName() == null || request.areaName().isBlank())
                ? "Island-wide" : request.areaName().trim());
        alert.setEstimatedPopulation(request.estimatedPopulation());
        alert.setCriticalInfrastructure(request.criticalInfrastructure());
        alert.setDisplacedFamilies(request.displacedFamilies());
        alert.setCasualties(request.casualties());
        alert.setResponseNotes(request.responseNotes());

        List<District> districts = islandWide ? List.of() : affectedDistricts(alert, request, drawer);
        Set<String> provinceIds = new LinkedHashSet<>();
        districts.forEach(district -> provinceIds.add(district.getProvinceId()));
        alert.setAffectedDistrictIds(districts.stream().map(District::getId).toList());
        alert.setAffectedProvinceIds(new ArrayList<>(provinceIds));

        List<DisasterAlert.AlertBoundaryPoint> boundary = new ArrayList<>();
        if (request.boundary() != null) {
            request.boundary().forEach(point -> boundary.add(
                    DisasterAlert.AlertBoundaryPoint.builder().lat(point.lat()).lng(point.lng()).build()));
        }
        alert.setBoundary(boundary);
        alert.setArea(corners.isEmpty() ? null : GeoMath.toGeoJsonPolygon(corners));
        alert.setAreaSquareKm(corners.isEmpty() ? null : GeoMath.areaSquareKm(corners));

        List<DisasterAlert.AlertAttachment> attachments = new ArrayList<>();
        if (request.attachments() != null) {
            request.attachments().forEach(file -> attachments.add(
                    DisasterAlert.AlertAttachment.builder()
                            .id(file.id())
                            .name(file.name())
                            .size(file.size())
                            .type(file.type())
                            .build()));
        }
        alert.setAttachments(attachments);
    }

    private List<District> affectedDistricts(DisasterAlert alert, AlertRequestDTO request, User drawer) {
        if (alert.getCreationLevel() == AdministrativeScope.DISTRICT) {
            return districtRepository.findById(alert.getOriginDistrictId())
                    .map(List::of)
                    .orElseThrow(() -> new ApiException(ErrorCode.AREA_NOT_FOUND, "Your district no longer exists"));
        }
        List<String> requestedIds = request.affectedDistrictIds() == null ? List.of() : request.affectedDistrictIds();
        if (requestedIds.isEmpty()) {
            District fromArea = districtFromAreaName(request);
            if (fromArea != null) {
                return List.of(fromArea);
            }
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "Select at least one affected district");
        }
        List<District> districts = districtRepository.findAllById(new LinkedHashSet<>(requestedIds));
        if (districts.size() != new LinkedHashSet<>(requestedIds).size()) {
            throw new ApiException(ErrorCode.AREA_NOT_FOUND, "One of the affected districts does not exist");
        }
        if (alert.getCreationLevel() == AdministrativeScope.PROVINCE) {
            boolean allInProvince = districts.stream()
                    .allMatch(district -> alert.getOriginProvinceId().equals(district.getProvinceId()));
            if (!allInProvince) {
                throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE,
                        "A province alert can only cover districts of that province");
            }
        }
        return districts;
    }

    private District districtFromAreaName(AlertRequestDTO request) {
        if (request.areaScope() != AreaScope.DISTRICT || request.areaName() == null || request.areaName().isBlank()) {
            return null;
        }
        String name = request.areaName().trim().replaceFirst("(?i)\\s+district$", "");
        return districtRepository.findFirstByNameIgnoreCase(name).orElse(null);
    }

    private String nextReferenceCode(DisasterType type) {
        String year = String.valueOf(Year.now().getValue());
        String code = type.name().substring(0, 2);
        AlertCounter counter = mongoTemplate.findAndModify(
                Query.query(Criteria.where("_id").is(year + "-" + code)),
                new Update().inc("seq", 1),
                FindAndModifyOptions.options().returnNew(true).upsert(true),
                AlertCounter.class);
        long sequence = counter == null ? 1 : counter.getSeq();
        return "DMC/%s/%s/%04d".formatted(year, code, sequence);
    }
}
