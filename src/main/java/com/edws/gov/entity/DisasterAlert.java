package com.edws.gov.entity;

import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.AlertSeverity;
import com.edws.gov.enums.AlertStatus;
import com.edws.gov.enums.AreaScope;
import com.edws.gov.enums.DisasterType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.geo.GeoJsonPolygon;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexType;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexed;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "disaster_alerts")
public class DisasterAlert {

    @Id
    private String id;

    @Indexed(unique = true)
    private String referenceCode;

    private String title;

    private DisasterType type;

    private AlertSeverity severity;

    @Indexed
    private AlertStatus status;

    private String description;

    @Builder.Default
    private List<AlertAttachment> attachments = new ArrayList<>();

    private AreaScope areaScope;

    private String areaName;

    @Builder.Default
    private List<AlertBoundaryPoint> boundary = new ArrayList<>();

    @GeoSpatialIndexed(type = GeoSpatialIndexType.GEO_2DSPHERE)
    private GeoJsonPolygon area;

    private Double areaSquareKm;

    private ImpactSummary impact;

    private Integer estimatedPopulation;

    private Integer criticalInfrastructure;

    private Integer displacedFamilies;

    private Integer casualties;

    private String responseNotes;

    private AdministrativeScope creationLevel;

    private boolean islandWide;

    private boolean immediate;

    private boolean immediateRequested;

    private String originProvinceId;

    private String originDistrictId;

    @Indexed
    @Builder.Default
    private List<String> affectedDistrictIds = new ArrayList<>();

    @Builder.Default
    private List<String> affectedDistrictNames = new ArrayList<>();

    @Indexed
    @Builder.Default
    private List<String> affectedProvinceIds = new ArrayList<>();

    @Builder.Default
    private List<ApprovalStep> chain = new ArrayList<>();

    @Builder.Default
    private int currentStep = -1;

    private String revisionNote;

    private StepPerson revisionRequestedBy;

    private StepPerson revisionResponsible;

    private String rejectReason;

    private StepPerson rejectedBy;

    private Instant submittedAt;

    private Instant releasedAt;

    private String createdById;

    private String createdByName;

    private String createdByEmail;

    private Instant createdAt;

    private Instant updatedAt;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AlertBoundaryPoint {
        private Double lat;
        private Double lng;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AlertAttachment {
        private String id;
        private String name;
        private Long size;
        private String type;
    }
}
