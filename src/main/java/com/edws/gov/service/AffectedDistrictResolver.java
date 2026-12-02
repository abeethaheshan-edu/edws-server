package com.edws.gov.service;

import com.edws.gov.dto.alert.AlertRequestDTO;
import com.edws.gov.entity.District;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.DsDivisionRepository;
import com.edws.gov.repo.GnDivisionRepository;
import com.edws.gov.repo.ProvinceRepository;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Component
public class AffectedDistrictResolver {

    private final DistrictRepository districtRepository;
    private final ProvinceRepository provinceRepository;
    private final DsDivisionRepository dsDivisionRepository;
    private final GnDivisionRepository gnDivisionRepository;

    public AffectedDistrictResolver(DistrictRepository districtRepository,
                                    ProvinceRepository provinceRepository,
                                    DsDivisionRepository dsDivisionRepository,
                                    GnDivisionRepository gnDivisionRepository) {
        this.districtRepository = districtRepository;
        this.provinceRepository = provinceRepository;
        this.dsDivisionRepository = dsDivisionRepository;
        this.gnDivisionRepository = gnDivisionRepository;
    }

    public List<District> resolve(AlertRequestDTO request) {
        List<District> districts = requestedDistricts(request);
        if (districts.isEmpty()) {
            districts = districtsFromAreaName(request);
        }
        if (districts.isEmpty()) {
            String areaName = request.areaName() == null ? "this area" : request.areaName().trim();
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "Choose the affected districts for " + areaName);
        }
        return districts;
    }

    private List<District> requestedDistricts(AlertRequestDTO request) {
        Set<String> ids = new LinkedHashSet<>(request.affectedDistrictIds() == null ? List.of() : request.affectedDistrictIds());
        List<District> districts = new ArrayList<>(districtRepository.findAllById(ids));
        if (districts.size() != ids.size()) {
            throw new ApiException(ErrorCode.AREA_NOT_FOUND, "One of the affected districts does not exist");
        }
        Set<String> names = new LinkedHashSet<>(request.affectedDistricts() == null ? List.of() : request.affectedDistricts());
        for (String name : names) {
            District district = districtRepository.findFirstByNameIgnoreCase(withoutSuffix(name, "district"))
                    .orElseThrow(() -> new ApiException(ErrorCode.AREA_NOT_FOUND, "Unknown district: " + name));
            if (districts.stream().noneMatch(listed -> listed.getId().equals(district.getId()))) {
                districts.add(district);
            }
        }
        return districts;
    }

    private List<District> districtsFromAreaName(AlertRequestDTO request) {
        if (request.areaScope() == null || request.areaName() == null || request.areaName().isBlank()) {
            return List.of();
        }
        String areaName = request.areaName().trim();
        return switch (request.areaScope()) {
            case PROVINCE -> provinceRepository.findFirstByNameIgnoreCase(withoutSuffix(areaName, "province"))
                    .map(province -> districtRepository.findByProvinceId(province.getId()))
                    .orElse(List.of());
            case DISTRICT -> districtRepository.findFirstByNameIgnoreCase(withoutSuffix(areaName, "district"))
                    .map(List::of)
                    .orElse(List.of());
            case DIVISION -> dsDivisionRepository.findFirstByNameIgnoreCase(areaName)
                    .filter(division -> division.getDistrictId() != null)
                    .flatMap(division -> districtRepository.findById(division.getDistrictId()))
                    .map(List::of)
                    .orElse(List.of());
            case GN_DIVISION -> gnDivisionRepository.findFirstByNameIgnoreCase(areaName)
                    .filter(division -> division.getDistrictId() != null)
                    .flatMap(division -> districtRepository.findById(division.getDistrictId()))
                    .map(List::of)
                    .orElse(List.of());
        };
    }

    private static String withoutSuffix(String name, String suffix) {
        return name.trim().replaceFirst("(?i)\\s+" + suffix + "$", "");
    }
}
