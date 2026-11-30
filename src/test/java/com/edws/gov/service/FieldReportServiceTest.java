package com.edws.gov.service;

import com.edws.gov.document.DocumentStorage;
import com.edws.gov.dto.field.FieldReportDTO;
import com.edws.gov.dto.field.FieldReportRequest;
import com.edws.gov.entity.FieldReport;
import com.edws.gov.entity.User;
import com.edws.gov.entity.UserProfile;
import com.edws.gov.enums.FieldReportStatus;
import com.edws.gov.enums.Role;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.FieldReportRepository;
import com.edws.gov.security.SessionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FieldReportServiceTest {

    @Mock private FieldReportRepository reportRepository;
    @Mock private DocumentStorage storage;
    @Mock private SessionContext session;

    private FieldReportService service;

    @BeforeEach
    void setUp() {
        service = new FieldReportService(reportRepository, storage, session);
        when(reportRepository.save(any(FieldReport.class))).thenAnswer(invocation -> {
            FieldReport report = invocation.getArgument(0);
            if (report.getId() == null) {
                report.setId("report-1");
            }
            return report;
        });
    }

    @Test
    @DisplayName("a field officer submits a report that starts as SUBMITTED, recorded against them")
    void fieldOfficerSubmits() {
        signIn(officer("fo-1", Role.FIELD_OFFICER));

        FieldReportDTO created = service.submit(new FieldReportRequest(
                "Road washed out at Ford", "Water is over the bridge", null, null,
                java.util.List.of(new FieldReportRequest.ObservationPointDto(6.58, 79.96, "Bridge"))));

        assertEquals(FieldReportStatus.SUBMITTED, created.status());
        assertEquals("fo-1", created.submittedById());
        assertEquals(1, created.observationPoints().size());
    }

    @Test
    @DisplayName("the head office admin approves a report, and it stays recorded with who approved it")
    void adminApproves() {
        FieldReport report = stored(submitted());
        signIn(officer("admin-1", Role.ADMIN));

        FieldReportDTO result = service.approve("report-1", "Confirmed with the Drawer");

        assertEquals(FieldReportStatus.APPROVED, result.status());
        assertEquals("admin-1", report.getReviewedById());
        assertEquals("Confirmed with the Drawer", report.getReviewNote());
    }

    @Test
    @DisplayName("a report cannot be reviewed twice")
    void cannotReviewTwice() {
        FieldReport report = submitted();
        report.setStatus(FieldReportStatus.APPROVED);
        stored(report);
        signIn(officer("admin-1", Role.ADMIN));

        ApiException thrown = assertThrows(ApiException.class, () -> service.approve("report-1", null));

        assertEquals(ErrorCode.INVALID_PARAMETER, thrown.getErrorCode());
    }

    @Test
    @DisplayName("rejecting needs a note")
    void rejectNeedsNote() {
        stored(submitted());
        signIn(officer("admin-1", Role.ADMIN));

        assertEquals(ErrorCode.INVALID_PARAMETER, assertThrows(ApiException.class,
                () -> service.reject("report-1", "  ")).getErrorCode());
    }

    @Test
    @DisplayName("a head office drawer sees an approved report but not one that is still submitted")
    void drawerSeesApprovedOnly() {
        FieldReport submitted = stored(submitted());
        signIn(officer("drawer-1", Role.DRAWER));

        assertEquals(ErrorCode.ACCESS_DENIED, assertThrows(ApiException.class,
                () -> service.findById("report-1")).getErrorCode());

        submitted.setStatus(FieldReportStatus.APPROVED);
        assertEquals(FieldReportStatus.APPROVED, service.findById("report-1").status());
    }

    @Test
    @DisplayName("a field officer cannot add an image to another officer's report")
    void imageOnlyByOwner() {
        stored(submitted());
        signIn(officer("fo-2", Role.FIELD_OFFICER));

        ApiException thrown = assertThrows(ApiException.class,
                () -> service.addImage("report-1", null));

        assertEquals(ErrorCode.ACCESS_DENIED, thrown.getErrorCode());
        verify(storage, never()).save(any(), any(), any(), any());
    }

    private FieldReport submitted() {
        FieldReport report = new FieldReport();
        report.setId("report-1");
        report.setTitle("Road washed out");
        report.setStatus(FieldReportStatus.SUBMITTED);
        report.setSubmittedById("fo-1");
        return report;
    }

    private FieldReport stored(FieldReport report) {
        when(reportRepository.findById("report-1")).thenReturn(Optional.of(report));
        return report;
    }

    private User officer(String id, Role role) {
        User user = new User();
        user.setId(id);
        user.setEmail(id + "@gov.lk");
        user.setRole(role);
        UserProfile profile = new UserProfile();
        profile.setFullName("Officer " + id);
        user.setProfile(profile);
        return user;
    }

    private void signIn(User user) {
        when(session.getCurrentUser()).thenReturn(user);
        when(session.getCurrentUserId()).thenReturn(user.getId());
    }
}
