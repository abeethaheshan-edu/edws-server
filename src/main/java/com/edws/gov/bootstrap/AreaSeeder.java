package com.edws.gov.bootstrap;

import com.edws.gov.entity.District;
import com.edws.gov.entity.Province;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.ProvinceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@Order(0)
public class AreaSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AreaSeeder.class);

    static final Map<String, List<String>> PROVINCES = provinces();

    private final ProvinceRepository provinceRepository;
    private final DistrictRepository districtRepository;
    private final boolean enabled;

    public AreaSeeder(ProvinceRepository provinceRepository,
                      DistrictRepository districtRepository,
                      @Value("${edws.bootstrap.seed-areas:true}") boolean enabled) {
        this.provinceRepository = provinceRepository;
        this.districtRepository = districtRepository;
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
