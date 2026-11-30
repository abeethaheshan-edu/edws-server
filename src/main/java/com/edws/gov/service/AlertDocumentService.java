package com.edws.gov.service;

import com.edws.gov.document.AlertDocumentContent;
import com.edws.gov.document.AlertDocumentContent.ApprovalRow;
import com.edws.gov.document.AlertDocumentContent.AreaRow;
import com.edws.gov.document.AlertDocumentContent.ContactRow;
import com.edws.gov.document.AlertDocumentRenderer;
import com.edws.gov.document.AlertPdfWriter;
import com.edws.gov.document.DocumentStorage;
import com.edws.gov.dto.alert.AlertDocumentInfo;
import com.edws.gov.dto.impact.ImpactReport;
import com.edws.gov.entity.ApprovalStep;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.DisasterDocument;
import com.edws.gov.entity.District;
import com.edws.gov.entity.DocumentApprover;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.ApprovalAction;
import com.edws.gov.enums.ApproverLevel;
import com.edws.gov.enums.DocumentStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.StepStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.geo.GeoMath.LatLng;
import com.edws.gov.repo.DisasterAlertRepository;
import com.edws.gov.repo.DisasterDocumentRepository;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.security.SecurityRoutes;
import com.edws.gov.security.SessionContext;
import com.edws.gov.workflow.AlertReleasedEvent;
import com.edws.gov.workflow.AlertVisibility;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

@Service
public class AlertDocumentService {

    public static final int RELEASED_DOCUMENT_FIRST = 1;

    private static final Logger log = LoggerFactory.getLogger(AlertDocumentService.class);
    private static final String FINAL_DOCUMENTS = "alert-documents";
    private static final String MAP_SNAPSHOTS = "alert-maps";
    private static final String SNAPSHOT_FILE = "map.png";
    private static final String PDF_FILE = "alert.pdf";
    private static final long MAX_SNAPSHOT_BYTES = 5 * 1024 * 1024;
    private static final int PAGE_COUNT = 4;

    private final DisasterAlertRepository alertRepository;
    private final DisasterDocumentRepository documentRepository;
    private final DistrictRepository districtRepository;
    private final AlertWorkflowService workflowService;
    private final ImpactService impactService;
    private final DocumentStorage storage;
    private final SessionContext session;

    public AlertDocumentService(DisasterAlertRepository alertRepository,
                                DisasterDocumentRepository documentRepository,
                                DistrictRepository districtRepository,
                                AlertWorkflowService workflowService,
                                ImpactService impactService,
                                DocumentStorage storage,
                                SessionContext session) {
        this.alertRepository = alertRepository;
        this.documentRepository = documentRepository;
        this.districtRepository = districtRepository;
        this.workflowService = workflowService;
        this.impactService = impactService;
        this.storage = storage;
        this.session = session;
    }

    public AlertDocumentInfo info(String alertId) {
        return infoOf(visibleAlert(alertId), SecurityRoutes.Alerts.BASE);
    }

    public byte[] pageImage(String alertId, int pageNumber) {
        return pageImageOf(visibleAlert(alertId), pageNumber);
    }

    public byte[] pdf(String alertId) {
        return pdfOf(visibleAlert(alertId));
    }

    public AlertDocumentInfo infoOf(DisasterAlert alert, String basePath) {
        String documentPath = basePath + "/" + alert.getId() + "/document";
        List<String> pagePaths = new ArrayList<>();
        for (int page = 1; page <= PAGE_COUNT; page++) {
            pagePaths.add(documentPath + "/pages/" + page);
        }
        return new AlertDocumentInfo(alert.getId(), alert.getReferenceCode(), PAGE_COUNT,
                hasFinalDocument(alert), pagePaths, documentPath + "/pdf");
    }

    public byte[] pageImageOf(DisasterAlert alert, int pageNumber) {
        if (pageNumber < 1 || pageNumber > PAGE_COUNT) {
            throw new ApiException(ErrorCode.PATH_NOT_FOUND, "The document has " + PAGE_COUNT + " pages");
        }
        return storage.read(FINAL_DOCUMENTS, alert.getId(), pageFile(pageNumber))
                .orElseGet(() -> toPng(render(alert).get(pageNumber - 1)));
    }

    public byte[] pdfOf(DisasterAlert alert) {
        return storage.read(FINAL_DOCUMENTS, alert.getId(), PDF_FILE)
                .orElseGet(() -> AlertPdfWriter.write(render(alert)));
    }

    public void saveMapSnapshot(String alertId, MultipartFile file) {
        User drawer = session.getCurrentUser();
        DisasterAlert alert = workflowService.loadVisible(alertId, drawer);
        if (drawer.getRole() != Role.DRAWER || !AlertVisibility.isOnCreatingTeam(drawer, alert)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Only a Drawer of the creating team can set the map");
        }
        if (alert.getStatus() != null && alert.getStatus().isReleased()) {
            throw new ApiException(ErrorCode.INVALID_ALERT_STATE, "The document of a released alert cannot change");
        }
        if (file == null || file.isEmpty() || file.getSize() > MAX_SNAPSHOT_BYTES) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "The map image must be between 1 byte and 5 MB");
        }
        storage.save(MAP_SNAPSHOTS, alert.getId(), SNAPSHOT_FILE, toPng(readImage(file)));
    }

    @Order(RELEASED_DOCUMENT_FIRST)
    @EventListener
    public void storeFinalDocument(AlertReleasedEvent event) {
        try {
            DisasterAlert alert = alertRepository.findById(event.alertId()).orElseThrow();
            List<BufferedImage> pages = render(alert);
            List<String> pageFiles = new ArrayList<>();
            for (int page = 1; page <= pages.size(); page++) {
                storage.save(FINAL_DOCUMENTS, alert.getId(), pageFile(page), toPng(pages.get(page - 1)));
                pageFiles.add(pageFile(page));
            }
            storage.save(FINAL_DOCUMENTS, alert.getId(), PDF_FILE, AlertPdfWriter.write(pages));
            documentRepository.save(recordOf(alert, pageFiles));
            log.info("Final document stored for alert {}", alert.getReferenceCode());
        } catch (RuntimeException failure) {
            log.error("Could not store the final document for alert {}: {}", event.alertId(), failure.getMessage());
        }
    }

    private DisasterAlert visibleAlert(String alertId) {
        return workflowService.loadVisible(alertId, session.getCurrentUser());
    }

    private boolean hasFinalDocument(DisasterAlert alert) {
        return storage.exists(FINAL_DOCUMENTS, alert.getId(), PDF_FILE);
    }

    private List<BufferedImage> render(DisasterAlert alert) {
        return AlertDocumentRenderer.render(contentOf(alert));
    }

    private AlertDocumentContent contentOf(DisasterAlert alert) {
        ImpactReport impact = impactService.forAlert(alert);
        List<LatLng> boundary = alert.getBoundary() == null ? List.of() : alert.getBoundary().stream()
                .map(point -> new LatLng(point.getLat(), point.getLng()))
                .toList();
        List<String> districtNames = alert.getAffectedDistrictIds() == null ? List.of()
                : districtRepository.findAllById(alert.getAffectedDistrictIds()).stream().map(District::getName).toList();

        return new AlertDocumentContent(
                alert.getReferenceCode(),
                alert.getTitle(),
                alert.getType() == null ? null : alert.getType().name(),
                alert.getSeverity() == null ? null : alert.getSeverity().name(),
                alert.getStatus() == null ? null : alert.getStatus().canonical().name(),
                alert.getCreationLevel() == null ? null : alert.getCreationLevel().name(),
                alert.isIslandWide(),
                alert.getAreaName(),
                districtNames,
                alert.getDescription(),
                alert.getResponseNotes(),
                alert.getCriticalInfrastructure(),
                alert.getDisplacedFamilies(),
                alert.getCasualties(),
                alert.getCreatedByName(),
                alert.getSubmittedAt(),
                alert.getReleasedAt(),
                boundary,
                mapSnapshotOf(alert),
                impact.areaSquareKm(),
                impact.properties(),
                impact.propertiesByCategory(),
                impact.households(),
                impact.people(),
                impact.byDistrict().stream()
                        .map(area -> new AreaRow(area.areaName(), area.properties(), area.households(), area.people()))
                        .toList(),
                impact.byGnDivision().stream()
                        .map(area -> new AreaRow(area.areaName(), area.properties(), area.households(), area.people()))
                        .toList(),
                impact.thirdParties().stream()
                        .map(party -> new ContactRow(party.name(), party.type().name(), party.phone(),
                                party.address(), party.insideAffectedArea()))
                        .toList(),
                approvalsOf(alert));
    }

    private List<ApprovalRow> approvalsOf(DisasterAlert alert) {
        if (alert.getChain() == null) {
            return List.of();
        }
        return alert.getChain().stream()
                .map(step -> new ApprovalRow(step.getOrder(), step.getStage().name(), step.getRole().name(),
                        step.getLevel().name(), step.getAreaName(), step.getStatus().name(),
                        step.getActedBy() == null ? "-" : step.getActedBy().getName(), step.getActedAt()))
                .toList();
    }

    private BufferedImage mapSnapshotOf(DisasterAlert alert) {
        return storage.read(MAP_SNAPSHOTS, alert.getId(), SNAPSHOT_FILE)
                .map(bytes -> {
                    try {
                        return ImageIO.read(new ByteArrayInputStream(bytes));
                    } catch (IOException failure) {
                        return null;
                    }
                })
                .orElse(null);
    }

    private DisasterDocument recordOf(DisasterAlert alert, List<String> pageFiles) {
        DisasterDocument document = documentRepository.findFirstByAlertId(alert.getId()).orElseGet(DisasterDocument::new);
        document.setAlertId(alert.getId());
        document.setReferenceCode(alert.getReferenceCode());
        document.setType(alert.getType() == null ? null : alert.getType().name());
        document.setCategory("ALERT");
        document.setTitle(alert.getTitle());
        document.setDescription(alert.getDescription());
        document.setStatus(DocumentStatus.RELEASED);
        document.setImages(pageFiles);
        document.setPdfUrl(SecurityRoutes.Alerts.BASE + "/" + alert.getId() + "/document/pdf");
        document.setArea(alert.getArea());
        document.setCreatedBy(alert.getCreatedById());
        document.setApprovers(alert.getChain().stream().map(this::approverOf).toList());
        return document;
    }

    private DocumentApprover approverOf(ApprovalStep step) {
        DocumentApprover approver = new DocumentApprover();
        approver.setOrder(step.getOrder());
        approver.setApproverId(step.getActedBy() == null ? null : step.getActedBy().getId());
        approver.setName(step.getActedBy() == null ? null : step.getActedBy().getName());
        approver.setPosition(step.getRole().name());
        approver.setLevel(levelOf(step.getLevel()));
        approver.setAction(step.getStatus() == StepStatus.APPROVED ? ApprovalAction.APPROVED : ApprovalAction.PENDING);
        approver.setComment(step.getComment());
        approver.setSignedAt(step.getActedAt());
        return approver;
    }

    private ApproverLevel levelOf(AdministrativeScope level) {
        return switch (level) {
            case PROVINCE -> ApproverLevel.PROVINCE;
            case DISTRICT -> ApproverLevel.DISTRICT;
            case DIVISION -> ApproverLevel.DIVISIONAL;
            default -> ApproverLevel.NATIONAL;
        };
    }

    private BufferedImage readImage(MultipartFile file) {
        try {
            BufferedImage image = ImageIO.read(file.getInputStream());
            if (image == null) {
                throw new ApiException(ErrorCode.INVALID_PARAMETER, "The map must be a PNG or JPEG image");
            }
            return image;
        } catch (IOException failure) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "The map image could not be read");
        }
    }

    private byte[] toPng(BufferedImage image) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not encode the page as PNG", failure);
        }
    }

    private static String pageFile(int pageNumber) {
        return "page-" + pageNumber + ".png";
    }
}
