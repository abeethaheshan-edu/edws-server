package com.edws.gov.service;

import com.edws.gov.document.DocumentStorage;
import com.edws.gov.dto.PageResponseDTO;
import com.edws.gov.dto.field.FieldReportDTO;
import com.edws.gov.dto.field.FieldReportRequest;
import com.edws.gov.entity.FieldReport;
import com.edws.gov.entity.User;
import com.edws.gov.enums.FieldReportStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.FieldReportRepository;
import com.edws.gov.security.SessionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class FieldReportService {

    private static final Logger log = LoggerFactory.getLogger(FieldReportService.class);
    private static final String IMAGE_FOLDER = "field-reports";
    private static final long MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_IMAGES = 20;

    private final FieldReportRepository reportRepository;
    private final DocumentStorage storage;
    private final SessionContext session;

    public FieldReportService(FieldReportRepository reportRepository,
                              DocumentStorage storage,
                              SessionContext session) {
        this.reportRepository = reportRepository;
        this.storage = storage;
        this.session = session;
    }

    public FieldReportDTO submit(FieldReportRequest request) {
        User officer = session.getCurrentUser();
        FieldReport report = new FieldReport();
        report.setTitle(request.title().trim());
        report.setDescription(request.description().trim());
        report.setType(request.type());
        if (request.location() != null) {
            report.setLocation(new GeoJsonPoint(request.location().longitude(), request.location().latitude()));
        }
        if (request.observationPoints() != null) {
            List<FieldReport.ObservationPoint> points = new ArrayList<>();
            request.observationPoints().forEach(dto -> {
                FieldReport.ObservationPoint point = new FieldReport.ObservationPoint();
                point.setLat(dto.lat());
                point.setLng(dto.lng());
                point.setNote(dto.note());
                points.add(point);
            });
            report.setObservationPoints(points);
        }
        report.setStatus(FieldReportStatus.SUBMITTED);
        report.setSubmittedById(officer.getId());
        report.setSubmittedByName(nameOf(officer));
        report.setSubmittedAt(Instant.now());

        FieldReport saved = reportRepository.save(report);
        log.info("Field report {} submitted by {}", saved.getId(), officer.getId());
        return FieldReportDTO.of(saved);
    }

    public FieldReportDTO addImage(String reportId, MultipartFile file) {
        User officer = session.getCurrentUser();
        FieldReport report = loadOwn(reportId, officer);
        if (report.getStatus() != FieldReportStatus.SUBMITTED) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "A reviewed report can no longer be changed");
        }
        if (report.getImageFiles().size() >= MAX_IMAGES) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "At most " + MAX_IMAGES + " images per report");
        }
        if (file == null || file.isEmpty() || file.getSize() > MAX_IMAGE_BYTES) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "Each image must be between 1 byte and 5 MB");
        }
        String fileName = UUID.randomUUID().toString().replace("-", "") + ".png";
        storage.save(IMAGE_FOLDER, reportId, fileName, toPng(file));
        report.getImageFiles().add(fileName);
        return FieldReportDTO.of(reportRepository.save(report));
    }

    public byte[] image(String reportId, String fileName) {
        FieldReport report = load(reportId);
        assertMaySee(session.getCurrentUser(), report);
        return storage.read(IMAGE_FOLDER, reportId, fileName)
                .orElseThrow(() -> new ApiException(ErrorCode.PATH_NOT_FOUND, "Image not found"));
    }

    public PageResponseDTO<FieldReportDTO> listForCurrentUser(FieldReportStatus status, int page, int pageSize) {
        User viewer = session.getCurrentUser();
        Pageable pageable = PageRequest.of(Math.max(0, page - 1), pageSize <= 0 ? 10 : pageSize,
                Sort.by(Sort.Direction.DESC, "submittedAt"));

        Page<FieldReport> reports;
        if (viewer.getRole() == Role.FIELD_OFFICER) {
            reports = reportRepository.findBySubmittedById(viewer.getId(), pageable);
        } else if (viewer.getRole() == Role.DRAWER) {
            reports = reportRepository.findByStatus(FieldReportStatus.APPROVED, pageable);
        } else if (status != null) {
            reports = reportRepository.findByStatus(status, pageable);
        } else {
            reports = reportRepository.findAll(pageable);
        }
        return PageResponseDTO.of(reports, FieldReportDTO::of);
    }

    public FieldReportDTO findById(String reportId) {
        FieldReport report = load(reportId);
        assertMaySee(session.getCurrentUser(), report);
        return FieldReportDTO.of(report);
    }

    public FieldReportDTO approve(String reportId, String note) {
        return review(reportId, FieldReportStatus.APPROVED, note);
    }

    public FieldReportDTO reject(String reportId, String note) {
        if (note == null || note.isBlank()) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "A reject note is required");
        }
        return review(reportId, FieldReportStatus.REJECTED, note);
    }

    private FieldReportDTO review(String reportId, FieldReportStatus status, String note) {
        User admin = session.getCurrentUser();
        FieldReport report = load(reportId);
        if (report.getStatus() != FieldReportStatus.SUBMITTED) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "This report has already been reviewed");
        }
        report.setStatus(status);
        report.setReviewedById(admin.getId());
        report.setReviewedByName(nameOf(admin));
        report.setReviewNote(note == null || note.isBlank() ? null : note.trim());
        report.setReviewedAt(Instant.now());
        log.info("Field report {} {} by {}", reportId, status, admin.getId());
        return FieldReportDTO.of(reportRepository.save(report));
    }

    private void assertMaySee(User viewer, FieldReport report) {
        boolean headOffice = viewer.getRole() == Role.ADMIN || viewer.getRole() == Role.SUPER_ADMIN;
        boolean drawerOfApproved = viewer.getRole() == Role.DRAWER
                && report.getStatus() == FieldReportStatus.APPROVED;
        boolean owner = viewer.getId() != null && viewer.getId().equals(report.getSubmittedById());
        if (!headOffice && !drawerOfApproved && !owner) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "You cannot view this field report");
        }
    }

    private FieldReport loadOwn(String reportId, User officer) {
        FieldReport report = load(reportId);
        if (officer.getId() == null || !officer.getId().equals(report.getSubmittedById())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "This field report belongs to another officer");
        }
        return report;
    }

    private FieldReport load(String reportId) {
        return reportRepository.findById(reportId)
                .orElseThrow(() -> new ApiException(ErrorCode.PATH_NOT_FOUND, "Field report not found"));
    }

    private byte[] toPng(MultipartFile file) {
        try {
            java.awt.image.BufferedImage image = ImageIO.read(file.getInputStream());
            if (image == null) {
                throw new ApiException(ErrorCode.INVALID_PARAMETER, "The image must be a PNG or JPEG");
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "The image could not be read");
        }
    }

    private String nameOf(User user) {
        if (user.getProfile() != null && user.getProfile().getFullName() != null) {
            return user.getProfile().getFullName();
        }
        return user.getEmail();
    }
}
