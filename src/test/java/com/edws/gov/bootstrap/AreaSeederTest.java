package com.edws.gov.bootstrap;

import com.edws.gov.entity.District;
import com.edws.gov.entity.DsDivision;
import com.edws.gov.entity.Province;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.DsDivisionRepository;
import com.edws.gov.repo.ProvinceRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AreaSeederTest {

    @Test
    @SuppressWarnings("unchecked")
    void seedsOnlyMissingDsDivisionsInOneBatch() {
        ProvinceRepository provinces = mock(ProvinceRepository.class);
        DistrictRepository districts = mock(DistrictRepository.class);
        DsDivisionRepository dsDivisions = mock(DsDivisionRepository.class);

        Province western = new Province();
        western.setId("p-1");
        when(provinces.findFirstByNameIgnoreCase(anyString())).thenReturn(Optional.of(western));
        when(districts.findFirstByNameIgnoreCase(anyString())).thenReturn(Optional.of(new District()));

        List<District> all = new ArrayList<>();
        for (String name : List.of("Colombo", "Gampaha", "Kalutara")) {
            District district = new District();
            district.setId("d-" + name);
            district.setName(name);
            district.setProvinceId("p-1");
            all.add(district);
        }
        when(districts.findAll()).thenReturn(all);

        DsDivision mirigama = new DsDivision();
        mirigama.setCode("DS-GAMPAHA-MIRIGAMA");
        mirigama.setName("Mirigama");
        mirigama.setDistrictId("d-Gampaha");
        when(dsDivisions.findAll()).thenReturn(List.of(mirigama));

        new AreaSeeder(provinces, districts, dsDivisions, true).run(null);

        ArgumentCaptor<List<DsDivision>> saved = ArgumentCaptor.forClass(List.class);
        verify(dsDivisions).saveAll(saved.capture());
        List<DsDivision> batch = saved.getValue();

        assertEquals(13 + 12 + 14, batch.size());
        assertTrue(batch.stream().noneMatch(d -> d.getName().equals("Mirigama")));
        assertTrue(batch.stream().anyMatch(d -> d.getCode().equals("DS-GAMPAHA-ATTANAGALLA")
                && d.getDistrictId().equals("d-Gampaha") && d.getProvinceId().equals("p-1")));
    }
}
