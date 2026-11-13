package com.edws.gov.service;

import com.edws.gov.dto.alert.AlertBoundaryPointDTO;
import com.edws.gov.dto.impact.ImpactReport;
import com.edws.gov.entity.Address;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.District;
import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.ThirdParty;
import com.edws.gov.enums.ThirdPartyType;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.GnDivisionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.geo.GeoJsonPolygon;
import org.springframework.data.mongodb.core.query.Query;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ImpactServiceTest {

    private static final List<AlertBoundaryPointDTO> SQUARE = List.of(
            new AlertBoundaryPointDTO(6.580000, 79.960000),
            new AlertBoundaryPointDTO(6.580000, 79.969052),
            new AlertBoundaryPointDTO(6.588993, 79.969052),
            new AlertBoundaryPointDTO(6.588993, 79.960000));

    @Mock private HouseholdFinder householdFinder;
    @Mock private GnDivisionRepository gnDivisionRepository;
    @Mock private DistrictRepository districtRepository;
    @Mock private MongoTemplate mongoTemplate;

    private ImpactService impactService;

    @BeforeEach
    void setUp() {
        impactService = new ImpactService(householdFinder, gnDivisionRepository, districtRepository, mongoTemplate);

        List<Address> inside = List.of(
                property("silva", "gn-1", "HOUSE"),
                property("silva", "gn-1", "shop"),
                property("perera", "gn-1", "HOUSE"),
                property("fernando", "gn-2", null));
        when(householdFinder.propertiesInside(any(GeoJsonPolygon.class))).thenReturn(inside);
        when(householdFinder.householderIdsOf(anyCollection())).thenCallRealMethod();
        when(householdFinder.householdSizes(anyCollection()))
                .thenReturn(Map.of("silva", 4, "perera", 2, "fernando", 5));

        when(gnDivisionRepository.findAllById(any())).thenReturn(List.of(
                division("gn-1", "Kalutara North", "district-kalutara"),
                division("gn-2", "Kalutara South", "district-kalutara")));
        District kalutara = new District();
        kalutara.setId("district-kalutara");
        kalutara.setName("Kalutara");
        when(districtRepository.findAllById(any())).thenReturn(List.of(kalutara));

        ThirdParty police = thirdParty("police-1", "Kalutara North Police", ThirdPartyType.POLICE);
        ThirdParty hospital = thirdParty("hospital-1", "Nagoda General Hospital", ThirdPartyType.HOSPITAL);
        when(mongoTemplate.find(any(Query.class), eq(ThirdParty.class)))
                .thenReturn(List.of(police))
                .thenReturn(List.of(police, hospital));
    }

    @Test
    @DisplayName("properties are counted in total and by category")
    void countsProperties() {
        ImpactReport report = impactService.preview(SQUARE);

        assertEquals(4, report.properties());
        assertEquals(Map.of("HOUSE", 2L, "SHOP", 1L, "UNSPECIFIED", 1L), report.propertiesByCategory());
    }

    @Test
    @DisplayName("a household with two properties in the area is counted once, with all its members")
    void countsHouseholdsAndPeopleOnce() {
        ImpactReport report = impactService.preview(SQUARE);

        assertEquals(3, report.households());
        assertEquals(11, report.people());
    }

    @Test
    @DisplayName("the area is calculated from the boundary points")
    void calculatesArea() {
        ImpactReport report = impactService.preview(SQUARE);

        assertEquals(1.0, report.areaSquareKm(), 0.01);
        assertFalse(report.islandWide());
    }

    @Test
    @DisplayName("counts are broken down by GN division and by district")
    void breaksDownByArea() {
        ImpactReport report = impactService.preview(SQUARE);

        assertEquals(2, report.byGnDivision().size());
        assertEquals("Kalutara North", report.byGnDivision().get(0).areaName());
        assertEquals(3, report.byGnDivision().get(0).properties());
        assertEquals(2, report.byGnDivision().get(0).households());
        assertEquals(6, report.byGnDivision().get(0).people());
        assertEquals(1, report.byDistrict().size());
        assertEquals("Kalutara", report.byDistrict().get(0).areaName());
        assertEquals(11, report.byDistrict().get(0).people());
    }

    @Test
    @DisplayName("third parties are listed with contact details, inside the area first and then the rest of the district")
    void listsThirdParties() {
        ImpactReport report = impactService.preview(SQUARE);

        assertEquals(2, report.thirdParties().size());
        assertEquals("Kalutara North Police", report.thirdParties().get(0).name());
        assertTrue(report.thirdParties().get(0).insideAffectedArea());
        assertEquals("0342222222", report.thirdParties().get(0).phone());
        assertEquals("Nagoda General Hospital", report.thirdParties().get(1).name());
        assertFalse(report.thirdParties().get(1).insideAffectedArea());
    }

    @Test
    @DisplayName("a boundary whose edges cross is refused before anything is counted")
    void refusesCrossingBoundary() {
        List<AlertBoundaryPointDTO> bowTie = List.of(
                new AlertBoundaryPointDTO(6.58, 79.96),
                new AlertBoundaryPointDTO(6.59, 79.97),
                new AlertBoundaryPointDTO(6.59, 79.96),
                new AlertBoundaryPointDTO(6.58, 79.97));

        ApiException thrown = assertThrows(ApiException.class, () -> impactService.preview(bowTie));

        assertEquals(ErrorCode.INVALID_PARAMETER, thrown.getErrorCode());
        verify(householdFinder, never()).propertiesInside(any());
    }

    @Test
    @DisplayName("an island-wide alert counts every registered property without a polygon")
    void islandWideCountsEveryone() {
        when(householdFinder.allRegisteredProperties()).thenReturn(List.of(
                property("silva", "gn-1", "HOUSE"), property("perera", "gn-1", "HOUSE")));
        DisasterAlert alert = DisasterAlert.builder().islandWide(true).build();

        ImpactReport report = impactService.forAlert(alert);

        assertTrue(report.islandWide());
        assertEquals(2, report.households());
        assertEquals(6, report.people());
        verify(householdFinder, never()).propertiesInside(any());
    }

    private Address property(String householderId, String gnDivisionId, String category) {
        Address address = new Address();
        address.setHouseHolderId(householderId);
        address.setGnDivision(gnDivisionId);
        address.setCategory(category);
        address.setLocation(new GeoJsonPoint(79.964, 6.584));
        return address;
    }

    private GnDivision division(String id, String name, String districtId) {
        GnDivision division = new GnDivision();
        division.setId(id);
        division.setName(name);
        division.setDistrictId(districtId);
        return division;
    }

    private ThirdParty thirdParty(String id, String name, ThirdPartyType type) {
        ThirdParty party = new ThirdParty();
        party.setId(id);
        party.setName(name);
        party.setType(type);
        party.setPhone("0342222222");
        party.setDistrictId("district-kalutara");
        party.setLocation(new GeoJsonPoint(79.964, 6.584));
        return party;
    }
}
