package com.edws.gov.service;

import com.edws.gov.dto.alert.AlertRequestDTO;
import com.edws.gov.entity.District;
import com.edws.gov.entity.DsDivision;
import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.Province;
import com.edws.gov.enums.AreaScope;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.DsDivisionRepository;
import com.edws.gov.repo.GnDivisionRepository;
import com.edws.gov.repo.ProvinceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AffectedDistrictResolverTest {

    @Mock
    private DistrictRepository districtRepository;
    @Mock
    private ProvinceRepository provinceRepository;
    @Mock
    private DsDivisionRepository dsDivisionRepository;
    @Mock
    private GnDivisionRepository gnDivisionRepository;

    private AffectedDistrictResolver resolver;
    private final District gampaha = district("district-gampaha", "Gampaha");
    private final District colombo = district("district-colombo", "Colombo");

    @BeforeEach
    void setUp() {
        resolver = new AffectedDistrictResolver(districtRepository, provinceRepository, dsDivisionRepository,
                gnDivisionRepository);
        when(districtRepository.findAllById(any())).thenReturn(List.of());
        when(districtRepository.findFirstByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(districtRepository.findFirstByNameIgnoreCase("Gampaha")).thenReturn(Optional.of(gampaha));
        when(districtRepository.findFirstByNameIgnoreCase("Colombo")).thenReturn(Optional.of(colombo));
        when(districtRepository.findById("district-gampaha")).thenReturn(Optional.of(gampaha));
        when(dsDivisionRepository.findFirstByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(gnDivisionRepository.findFirstByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(provinceRepository.findFirstByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
    }

    @Test
    void usesTheDistrictNamesChosenByTheDrawer() {
        List<District> districts = resolver.resolve(request(AreaScope.DIVISION, "Mirigama", List.of("Gampaha", "Colombo District")));

        assertThat(districts).containsExactly(gampaha, colombo);
    }

    @Test
    void rejectsAnUnknownDistrictName() {
        assertThatThrownBy(() -> resolver.resolve(request(AreaScope.DIVISION, "Mirigama", List.of("Atlantis"))))
                .isInstanceOf(ApiException.class)
                .extracting(problem -> ((ApiException) problem).getErrorCode())
                .isEqualTo(ErrorCode.AREA_NOT_FOUND);
    }

    @Test
    void findsTheDistrictOfADivisionalSecretariatByName() {
        DsDivision mirigama = new DsDivision();
        mirigama.setName("Mirigama");
        mirigama.setDistrictId("district-gampaha");
        when(dsDivisionRepository.findFirstByNameIgnoreCase("Mirigama")).thenReturn(Optional.of(mirigama));

        assertThat(resolver.resolve(request(AreaScope.DIVISION, "Mirigama", null))).containsExactly(gampaha);
    }

    @Test
    void findsTheDistrictOfAGnDivisionByName() {
        GnDivision division = new GnDivision();
        division.setName("Pallewela");
        division.setDistrictId("district-gampaha");
        when(gnDivisionRepository.findFirstByNameIgnoreCase("Pallewela")).thenReturn(Optional.of(division));

        assertThat(resolver.resolve(request(AreaScope.GN_DIVISION, "Pallewela", null))).containsExactly(gampaha);
    }

    @Test
    void readsADistrictNameWithTheDistrictWord() {
        assertThat(resolver.resolve(request(AreaScope.DISTRICT, "Gampaha District", null))).containsExactly(gampaha);
    }

    @Test
    void coversEveryDistrictOfAProvince() {
        Province western = new Province();
        western.setId("province-western");
        western.setName("Western");
        when(provinceRepository.findFirstByNameIgnoreCase("Western")).thenReturn(Optional.of(western));
        when(districtRepository.findByProvinceId("province-western")).thenReturn(List.of(colombo, gampaha));

        assertThat(resolver.resolve(request(AreaScope.PROVINCE, "Western Province", null))).containsExactly(colombo, gampaha);
    }

    @Test
    void asksForDistrictsWhenTheAreaCannotBeMatched() {
        assertThatThrownBy(() -> resolver.resolve(request(AreaScope.DIVISION, "Unknown Place", null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Choose the affected districts for Unknown Place");
    }

    private static AlertRequestDTO request(AreaScope scope, String areaName, List<String> districtNames) {
        return new AlertRequestDTO("Flood", null, null, "Rising water", null, scope, areaName, null,
                null, null, null, null, null, false, false, null, districtNames);
    }

    private static District district(String id, String name) {
        District district = new District();
        district.setId(id);
        district.setName(name);
        return district;
    }
}
