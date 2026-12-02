package com.edws.gov.service;

import com.edws.gov.dto.area.AreaDTO;
import com.edws.gov.dto.area.AreaImportResult;
import com.edws.gov.dto.area.DsDivisionRequest;
import com.edws.gov.dto.area.GnDivisionRequest;
import com.edws.gov.entity.District;
import com.edws.gov.entity.DsDivision;
import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.DsDivisionRepository;
import com.edws.gov.repo.GnDivisionRepository;
import com.edws.gov.repo.ProvinceRepository;
import com.edws.gov.security.AccountChain;
import com.edws.gov.security.AccountChain.Area;
import com.edws.gov.security.SessionContext;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class AreaService {

    private static final Sort BY_NAME = Sort.by("name");

    private final ProvinceRepository provinceRepository;
    private final DistrictRepository districtRepository;
    private final DsDivisionRepository dsDivisionRepository;
    private final GnDivisionRepository gnDivisionRepository;
    private final SessionContext session;

    public AreaService(ProvinceRepository provinceRepository,
                       DistrictRepository districtRepository,
                       DsDivisionRepository dsDivisionRepository,
                       GnDivisionRepository gnDivisionRepository,
                       SessionContext session) {
        this.provinceRepository = provinceRepository;
        this.districtRepository = districtRepository;
        this.dsDivisionRepository = dsDivisionRepository;
        this.gnDivisionRepository = gnDivisionRepository;
        this.session = session;
    }

    public List<AreaDTO> provinces() {
        return provinceRepository.findAll(BY_NAME).stream().map(AreaDTO::of).toList();
    }

    public List<AreaDTO> districts(String provinceId) {
        List<District> districts = hasText(provinceId)
                ? districtRepository.findByProvinceId(provinceId.trim())
                : districtRepository.findAll(BY_NAME);
        return districts.stream().map(AreaDTO::of).sorted(AreaService::byName).toList();
    }

    public List<AreaDTO> dsDivisions(String districtId, String districtName) {
        District district = resolveDistrict(districtId, districtName);
        return dsDivisionRepository.findByDistrictId(district.getId()).stream()
                .map(AreaDTO::of).sorted(AreaService::byName).toList();
    }

    public static String dsDivisionCode(String districtName, String divisionName) {
        return "DS-" + slug(districtName) + "-" + slug(divisionName);
    }

    public static String gnDivisionCode(String districtName, String dsDivisionName, String divisionName) {
        return "GN-" + slug(districtName) + "-" + slug(dsDivisionName) + "-" + slug(divisionName);
    }

    public List<AreaDTO> gnDivisions(String dsDivisionId, String districtId, String dsDivisionName, String districtName) {
        List<GnDivision> divisions;
        if (hasText(dsDivisionId)) {
            divisions = gnDivisionRepository.findByDsDivisionId(dsDivisionId.trim());
        } else if (hasText(dsDivisionName)) {
            DsDivision dsDivision = dsDivisionByName(districtId, districtName, dsDivisionName);
            divisions = gnDivisionRepository.findByDsDivisionId(dsDivision.getId());
        } else if (hasText(districtId)) {
            divisions = gnDivisionRepository.findByDistrictId(districtId.trim());
        } else {
            throw new ApiException(ErrorCode.MISSING_PARAMETER, "dsDivisionId or districtId is required");
        }
        return divisions.stream().map(AreaDTO::of).sorted(AreaService::byName).toList();
    }

    public AreaDTO saveDsDivision(DsDivisionRequest request) {
        return AreaDTO.of(upsertDsDivision(request, session.getCurrentUser()).division());
    }

    public AreaImportResult importDsDivisions(List<DsDivisionRequest> requests) {
        User caller = session.getCurrentUser();
        int created = 0;
        int updated = 0;
        for (DsDivisionRequest request : requests) {
            if (upsertDsDivision(request, caller).created()) {
                created++;
            } else {
                updated++;
            }
        }
        return new AreaImportResult(created, updated);
    }

    public AreaDTO saveGnDivision(GnDivisionRequest request) {
        return AreaDTO.of(upsertGnDivision(request, session.getCurrentUser()).division());
    }

    public AreaImportResult importGnDivisions(List<GnDivisionRequest> requests) {
        User caller = session.getCurrentUser();
        int created = 0;
        int updated = 0;
        for (GnDivisionRequest request : requests) {
            if (upsertGnDivision(request, caller).created()) {
                created++;
            } else {
                updated++;
            }
        }
        return new AreaImportResult(created, updated);
    }

    private record SavedDs(DsDivision division, boolean created) {
    }

    private record SavedGn(GnDivision division, boolean created) {
    }

    private SavedDs upsertDsDivision(DsDivisionRequest request, User caller) {
        District district = resolveDistrict(request.districtId(), request.district());
        assertInOwnArea(caller, new Area(district.getProvinceId(), district.getId(), null, null),
                AdministrativeScope.DISTRICT);

        String name = request.name().trim();
        String code = hasText(request.code()) ? request.code().trim() : dsDivisionCode(district.getName(), name);
        Optional<DsDivision> existing = hasText(request.code())
                ? dsDivisionRepository.findByCode(code)
                : dsDivisionRepository.findFirstByDistrictIdAndNameIgnoreCase(district.getId(), name)
                        .or(() -> dsDivisionRepository.findByCode(code));
        DsDivision division = existing.orElseGet(DsDivision::new);
        if (existing.isPresent() && !district.getId().equals(division.getDistrictId())) {
            throw new ApiException(ErrorCode.DUPLICATE_RESOURCE,
                    "DS division code " + code + " is already used in another district");
        }
        if (existing.isEmpty()) {
            division.setCode(code);
        }
        division.setName(name);
        division.setDistrictId(district.getId());
        division.setProvinceId(district.getProvinceId());
        return new SavedDs(dsDivisionRepository.save(division), existing.isEmpty());
    }

    private SavedGn upsertGnDivision(GnDivisionRequest request, User caller) {
        DsDivision dsDivision = resolveDsDivision(request);
        assertInOwnArea(caller,
                new Area(dsDivision.getProvinceId(), dsDivision.getDistrictId(), dsDivision.getId(), null),
                AdministrativeScope.DIVISION);

        String name = request.name().trim();
        String code = hasText(request.code()) ? request.code().trim() : generatedGnCode(dsDivision, name);
        Optional<GnDivision> existing = hasText(request.code())
                ? gnDivisionRepository.findByCode(code)
                : gnDivisionRepository.findFirstByDsDivisionIdAndNameIgnoreCase(dsDivision.getId(), name)
                        .or(() -> gnDivisionRepository.findByCode(code));
        GnDivision division = existing.orElseGet(GnDivision::new);
        if (existing.isPresent() && division.getDsDivisionId() != null
                && !dsDivision.getId().equals(division.getDsDivisionId())) {
            throw new ApiException(ErrorCode.DUPLICATE_RESOURCE,
                    "GN division code " + code + " is already used in another DS division");
        }
        if (existing.isEmpty()) {
            division.setCode(code);
        }
        division.setName(name);
        division.setDsDivisionId(dsDivision.getId());
        division.setDistrictId(dsDivision.getDistrictId());
        division.setProvinceId(dsDivision.getProvinceId());
        return new SavedGn(gnDivisionRepository.save(division), existing.isEmpty());
    }

    private void assertInOwnArea(User caller, Area target, AdministrativeScope lowestLevel) {
        AdministrativeScope level = caller.level();
        boolean admin = caller.getRole() != null && caller.getRole().isAdminRole();
        if (!admin || level == null || level.depth() > lowestLevel.depth()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Your role cannot add areas at this level");
        }
        if (!AccountChain.inArea(caller, target)) {
            throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE);
        }
    }

    private District resolveDistrict(String districtId, String districtName) {
        if (hasText(districtId)) {
            return districtRepository.findById(districtId.trim())
                    .orElseThrow(() -> new ApiException(ErrorCode.AREA_NOT_FOUND,
                            "Unknown district: " + districtId));
        }
        if (hasText(districtName)) {
            return districtRepository.findFirstByNameIgnoreCase(districtName.trim())
                    .orElseThrow(() -> new ApiException(ErrorCode.AREA_NOT_FOUND,
                            "Unknown district: " + districtName));
        }
        throw new ApiException(ErrorCode.MISSING_PARAMETER, "districtId or district is required");
    }

    private static String slug(String value) {
        return String.valueOf(value).trim().toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
    }

    private DsDivision resolveDsDivision(GnDivisionRequest request) {
        if (hasText(request.dsDivisionId())) {
            return dsDivisionRepository.findById(request.dsDivisionId().trim())
                    .orElseThrow(() -> new ApiException(ErrorCode.AREA_NOT_FOUND,
                            "Unknown DS division: " + request.dsDivisionId()));
        }
        if (hasText(request.dsDivisionCode())) {
            return dsDivisionRepository.findByCode(request.dsDivisionCode().trim())
                    .orElseThrow(() -> new ApiException(ErrorCode.AREA_NOT_FOUND,
                            "Unknown DS division: " + request.dsDivisionCode()));
        }
        if (hasText(request.dsDivision())) {
            return dsDivisionByName(null, request.district(), request.dsDivision());
        }
        throw new ApiException(ErrorCode.MISSING_PARAMETER, "dsDivisionId, dsDivisionCode or dsDivision is required");
    }

    private DsDivision dsDivisionByName(String districtId, String districtName, String dsDivisionName) {
        District district = resolveDistrict(districtId, districtName);
        String name = dsDivisionName.trim();
        return dsDivisionRepository.findFirstByDistrictIdAndNameIgnoreCase(district.getId(), name)
                .orElseThrow(() -> new ApiException(ErrorCode.AREA_NOT_FOUND,
                        "Unknown DS division: " + name + " in " + district.getName() + " district"));
    }

    private String generatedGnCode(DsDivision dsDivision, String name) {
        String districtName = districtRepository.findById(dsDivision.getDistrictId())
                .map(District::getName).orElse(dsDivision.getDistrictId());
        return gnDivisionCode(districtName, dsDivision.getName(), name);
    }

    private static int byName(AreaDTO a, AreaDTO b) {
        return String.valueOf(a.name()).compareToIgnoreCase(String.valueOf(b.name()));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
