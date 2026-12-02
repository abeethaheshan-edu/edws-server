package com.edws.gov.service;

import com.edws.gov.dto.alert.AlertBoundaryPointDTO;
import com.edws.gov.dto.impact.AreaImpactCount;
import com.edws.gov.dto.impact.RegisteredHome;
import com.edws.gov.dto.impact.ImpactReport;
import com.edws.gov.dto.impact.ThirdPartyDTO;
import com.edws.gov.entity.Address;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.District;
import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.ImpactSummary;
import com.edws.gov.entity.ThirdParty;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.geo.GeoMath;
import com.edws.gov.geo.GeoMath.LatLng;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.GnDivisionRepository;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPolygon;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ImpactService {

    private static final String UNSPECIFIED_CATEGORY = "UNSPECIFIED";
    private static final String UNKNOWN_AREA = "Unknown";
    private static final double HOMES_MARGIN_DEGREES = 0.02;
    private static final int MAX_HOMES_ON_MAP = 2000;

    private final HouseholdFinder householdFinder;
    private final GnDivisionRepository gnDivisionRepository;
    private final DistrictRepository districtRepository;
    private final MongoTemplate mongoTemplate;

    public ImpactService(HouseholdFinder householdFinder,
                         GnDivisionRepository gnDivisionRepository,
                         DistrictRepository districtRepository,
                         MongoTemplate mongoTemplate) {
        this.householdFinder = householdFinder;
        this.gnDivisionRepository = gnDivisionRepository;
        this.districtRepository = districtRepository;
        this.mongoTemplate = mongoTemplate;
    }

    public ImpactReport preview(List<AlertBoundaryPointDTO> boundary) {
        List<LatLng> corners = cornersOf(boundary);
        return insidePolygon(corners, List.of()).withHomes(homesAround(corners));
    }

    private List<RegisteredHome> homesAround(List<LatLng> corners) {
        Set<String> homesInside = householdFinder.propertiesInside(GeoMath.toGeoJsonPolygon(corners)).stream()
                .map(Address::getId)
                .collect(Collectors.toSet());
        GeoJsonPolygon surroundings = GeoMath.toGeoJsonPolygon(GeoMath.surroundingBox(corners, HOMES_MARGIN_DEGREES));
        return householdFinder.propertiesInside(surroundings).stream()
                .filter(property -> property.getLocation() != null)
                .limit(MAX_HOMES_ON_MAP)
                .map(property -> new RegisteredHome(property.getLocation().getY(), property.getLocation().getX(),
                        homesInside.contains(property.getId())))
                .toList();
    }

    public ImpactReport previewIslandWide() {
        return islandWide();
    }

    public ImpactReport forAlert(DisasterAlert alert) {
        if (alert.isIslandWide()) {
            return islandWide();
        }
        List<LatLng> corners = alert.getBoundary() == null ? List.of() : alert.getBoundary().stream()
                .map(point -> new LatLng(point.getLat(), point.getLng()))
                .toList();
        return insidePolygon(corners, alert.getAffectedDistrictIds());
    }

    public ImpactSummary summaryFor(DisasterAlert alert) {
        ImpactReport report = forAlert(alert);
        return new ImpactSummary(report.areaSquareKm(), report.properties(), report.propertiesByCategory(),
                report.households(), report.people(), report.calculatedAt());
    }

    public static List<LatLng> cornersOf(List<AlertBoundaryPointDTO> boundary) {
        if (boundary == null) {
            return List.of();
        }
        return boundary.stream().map(point -> new LatLng(point.lat(), point.lng())).toList();
    }

    public static void assertValidPolygon(List<LatLng> corners) {
        if (!GeoMath.isValidPolygon(corners)) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER,
                    "The boundary must have at least 3 different points and its edges must not cross");
        }
    }

    private ImpactReport insidePolygon(List<LatLng> corners, List<String> affectedDistrictIds) {
        assertValidPolygon(corners);
        GeoJsonPolygon area = GeoMath.toGeoJsonPolygon(corners);
        List<Address> properties = householdFinder.propertiesInside(area);
        List<ThirdParty> inside = activeThirdParties(Criteria.where("location").within(area));
        return report(false, GeoMath.areaSquareKm(corners), properties, inside, affectedDistrictIds);
    }

    private ImpactReport islandWide() {
        List<Address> properties = householdFinder.allRegisteredProperties();
        List<ThirdParty> everyone = activeThirdParties(null);
        return report(true, 0, properties, everyone, List.of());
    }

    private ImpactReport report(boolean islandWide, double areaSquareKm, List<Address> properties,
                                List<ThirdParty> thirdPartiesInside, List<String> affectedDistrictIds) {
        Set<String> householderIds = householdFinder.householderIdsOf(properties);
        Map<String, Integer> householdSizes = householdFinder.householdSizes(householderIds);
        long people = householderIds.stream().mapToLong(id -> householdSizes.getOrDefault(id, 1)).sum();

        Map<String, GnDivision> divisions = divisionsOf(properties);
        List<AreaImpactCount> byGnDivision = countByArea(properties, householdSizes,
                property -> property.getGnDivision(),
                id -> divisions.containsKey(id) ? divisions.get(id).getName() : UNKNOWN_AREA);

        Map<String, String> districtNames = districtNamesOf(divisions.values());
        List<AreaImpactCount> byDistrict = countByArea(properties, householdSizes,
                property -> divisions.containsKey(property.getGnDivision())
                        ? divisions.get(property.getGnDivision()).getDistrictId() : null,
                id -> districtNames.getOrDefault(id, UNKNOWN_AREA));

        Set<String> districtIds = new LinkedHashSet<>(affectedDistrictIds == null ? List.of() : affectedDistrictIds);
        byDistrict.stream().map(AreaImpactCount::areaId).filter(Objects::nonNull).forEach(districtIds::add);

        return new ImpactReport(islandWide, round(areaSquareKm), properties.size(), countByCategory(properties),
                householderIds.size(), people, byDistrict, byGnDivision,
                thirdParties(thirdPartiesInside, districtIds, islandWide), Instant.now(), List.of());
    }

    private Map<String, Long> countByCategory(List<Address> properties) {
        Map<String, Long> counts = new TreeMap<>();
        for (Address property : properties) {
            counts.merge(categoryOf(property), 1L, Long::sum);
        }
        return counts;
    }

    private String categoryOf(Address property) {
        String category = property.getCategory();
        if (category == null || category.isBlank()) {
            return UNSPECIFIED_CATEGORY;
        }
        return category.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
    }

    private List<AreaImpactCount> countByArea(List<Address> properties,
                                              Map<String, Integer> householdSizes,
                                              Function<Address, String> areaIdOf,
                                              Function<String, String> areaNameOf) {
        Map<String, List<Address>> grouped = new LinkedHashMap<>();
        for (Address property : properties) {
            String areaId = areaIdOf.apply(property);
            grouped.computeIfAbsent(areaId == null ? "" : areaId, key -> new ArrayList<>()).add(property);
        }
        List<AreaImpactCount> counts = new ArrayList<>();
        grouped.forEach((areaId, inArea) -> {
            Set<String> households = householdFinder.householderIdsOf(inArea);
            long people = households.stream().mapToLong(id -> householdSizes.getOrDefault(id, 1)).sum();
            String id = areaId.isEmpty() ? null : areaId;
            counts.add(new AreaImpactCount(id, id == null ? UNKNOWN_AREA : areaNameOf.apply(id),
                    inArea.size(), households.size(), people));
        });
        counts.sort(Comparator.comparingLong(AreaImpactCount::people).reversed());
        return counts;
    }

    private Map<String, GnDivision> divisionsOf(List<Address> properties) {
        Set<String> ids = properties.stream()
                .map(Address::getGnDivision)
                .filter(id -> id != null && !id.isBlank())
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return gnDivisionRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(GnDivision::getId, Function.identity()));
    }

    private Map<String, String> districtNamesOf(Collection<GnDivision> divisions) {
        Set<String> ids = divisions.stream()
                .map(GnDivision::getDistrictId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return districtRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(District::getId, District::getName));
    }

    private List<ThirdPartyDTO> thirdParties(List<ThirdParty> inside, Set<String> districtIds, boolean islandWide) {
        List<ThirdPartyDTO> listed = new ArrayList<>();
        Set<String> insideIds = new LinkedHashSet<>();
        for (ThirdParty party : inside) {
            insideIds.add(party.getId());
            listed.add(ThirdPartyDTO.of(party, true));
        }
        if (!islandWide && !districtIds.isEmpty()) {
            activeThirdParties(Criteria.where("districtId").in(districtIds)).stream()
                    .filter(party -> !insideIds.contains(party.getId()))
                    .forEach(party -> listed.add(ThirdPartyDTO.of(party, false)));
        }
        return listed;
    }

    private List<ThirdParty> activeThirdParties(Criteria where) {
        Query query = Query.query(Criteria.where("active").is(true));
        if (where != null) {
            query.addCriteria(where);
        }
        return mongoTemplate.find(query, ThirdParty.class);
    }

    private static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
