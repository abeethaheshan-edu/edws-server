package com.edws.gov.bootstrap;

import com.edws.gov.entity.District;
import com.edws.gov.entity.DsDivision;
import com.edws.gov.entity.Province;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.DsDivisionRepository;
import com.edws.gov.repo.ProvinceRepository;
import com.edws.gov.service.AreaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
@Order(0)
public class AreaSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AreaSeeder.class);

    static final Map<String, List<String>> PROVINCES = provinces();

    private static final String DS_DIVISIONS_FILE = "areas/ds-divisions.json";

    private final ProvinceRepository provinceRepository;
    private final DistrictRepository districtRepository;
    private final DsDivisionRepository dsDivisionRepository;
    private final boolean enabled;

    public AreaSeeder(ProvinceRepository provinceRepository,
                      DistrictRepository districtRepository,
                      DsDivisionRepository dsDivisionRepository,
                      @Value("${edws.bootstrap.seed-areas:true}") boolean enabled) {
        this.provinceRepository = provinceRepository;
        this.districtRepository = districtRepository;
        this.dsDivisionRepository = dsDivisionRepository;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        int created = 0;
        for (Map.Entry<String, List<String>> entry : PROVINCES.entrySet()) {
            Province province = provinceRepository.findFirstByNameIgnoreCase(entry.getKey()).orElse(null);
            if (province == null) {
                province = new Province();
                province.setName(entry.getKey());
                province = provinceRepository.save(province);
                created++;
            }
            for (String name : entry.getValue()) {
                if (districtRepository.findFirstByNameIgnoreCase(name).isEmpty()) {
                    District district = new District();
                    district.setName(name);
                    district.setProvinceId(province.getId());
                    districtRepository.save(district);
                    created++;
                }
            }
        }
        if (created > 0) {
            log.info("Seeded {} provinces and districts", created);
        }
        seedDsDivisions();
    }

    private void seedDsDivisions() {
        try {
            int created = insertMissingDsDivisions();
            if (created > 0) {
                log.info("Seeded {} divisional secretariat divisions", created);
            }
        } catch (DataAccessException ex) {
            log.warn("Could not seed divisional secretariat divisions, will retry on next start: {}", ex.getMessage());
        }
    }

    private int insertMissingDsDivisions() {
        Map<String, District> districts = new HashMap<>();
        districtRepository.findAll().forEach(district -> districts.put(key(district.getName()), district));

        Set<String> existing = new HashSet<>();
        Set<String> codes = new HashSet<>();
        for (DsDivision division : dsDivisionRepository.findAll()) {
            existing.add(division.getDistrictId() + "|" + key(division.getName()));
            codes.add(division.getCode());
        }

        List<DsDivision> missing = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : readDsDivisions().entrySet()) {
            District district = districts.get(key(entry.getKey()));
            if (district == null) {
                log.warn("Skipping DS divisions of unknown district {}", entry.getKey());
                continue;
            }
            for (String name : entry.getValue()) {
                String code = AreaService.dsDivisionCode(district.getName(), name);
                if (!existing.add(district.getId() + "|" + key(name)) || !codes.add(code)) {
                    continue;
                }
                DsDivision division = new DsDivision();
                division.setCode(code);
                division.setName(name);
                division.setDistrictId(district.getId());
                division.setProvinceId(district.getProvinceId());
                missing.add(division);
            }
        }
        if (!missing.isEmpty()) {
            dsDivisionRepository.saveAll(missing);
        }
        return missing.size();
    }

    private static String key(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static Map<String, List<String>> readDsDivisions() {
        ClassPathResource resource = new ClassPathResource(DS_DIVISIONS_FILE);
        if (!resource.exists()) {
            log.warn("classpath:{} not found, no DS divisions seeded", DS_DIVISIONS_FILE);
            return Map.of();
        }
        try (InputStream in = resource.getInputStream()) {
            return JsonMapper.builder().build().readValue(in, new TypeReference<LinkedHashMap<String, List<String>>>() {
            });
        } catch (IOException ex) {
            throw new IllegalStateException("Could not read classpath:" + DS_DIVISIONS_FILE, ex);
        }
    }

    private static Map<String, List<String>> provinces() {
        Map<String, List<String>> map = new LinkedHashMap<>();
        map.put("Western", List.of("Colombo", "Gampaha", "Kalutara"));
        map.put("Central", List.of("Kandy", "Matale", "Nuwara Eliya"));
        map.put("Southern", List.of("Galle", "Matara", "Hambantota"));
        map.put("Northern", List.of("Jaffna", "Kilinochchi", "Mannar", "Mullaitivu", "Vavuniya"));
        map.put("Eastern", List.of("Ampara", "Batticaloa", "Trincomalee"));
        map.put("North Western", List.of("Kurunegala", "Puttalam"));
        map.put("North Central", List.of("Anuradhapura", "Polonnaruwa"));
        map.put("Uva", List.of("Badulla", "Monaragala"));
        map.put("Sabaragamuwa", List.of("Kegalle", "Ratnapura"));
        return map;
    }
}
