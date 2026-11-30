package com.edws.gov.entity;

import com.edws.gov.enums.DisasterType;
import com.edws.gov.enums.FieldReportStatus;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexType;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexed;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document(collection = "field_reports")
@Getter
@Setter
public class FieldReport extends BaseDocument {

    private String title;
    private String description;
    private DisasterType type;

    @GeoSpatialIndexed(type = GeoSpatialIndexType.GEO_2DSPHERE)
    private GeoJsonPoint location;

    private List<ObservationPoint> observationPoints = new ArrayList<>();
    private List<String> imageFiles = new ArrayList<>();

    @Indexed
    private FieldReportStatus status = FieldReportStatus.SUBMITTED;

    private String submittedById;
    private String submittedByName;
    private String reviewedById;
    private String reviewedByName;
    private String reviewNote;
    private Instant submittedAt;
    private Instant reviewedAt;

    @Getter
    @Setter
    public static class ObservationPoint {
        private Double lat;
        private Double lng;
        private String note;
    }
}
