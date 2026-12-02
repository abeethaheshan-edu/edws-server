package com.edws.gov.service;

import com.edws.gov.dto.user.AddressDto;
import com.edws.gov.dto.user.CitizenMemberDTO;
import com.edws.gov.dto.user.CitizenResponseDTO;
import com.edws.gov.dto.user.UpdateCitizenRequest;
import com.edws.gov.entity.Address;
import com.edws.gov.entity.District;
import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.Province;
import com.edws.gov.entity.User;
import com.edws.gov.entity.UserProfile;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.notification.NotificationService;
import com.edws.gov.repo.AddressRepository;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.GnDivisionRepository;
import com.edws.gov.repo.ProvinceRepository;
import com.edws.gov.repo.UserRepository;
import com.edws.gov.security.AccessControl;
import com.edws.gov.security.SessionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CitizenEditTest {

    @Mock private UserRepository userRepository;
    @Mock private GnDivisionRepository gnDivisionRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private SessionContext session;
    @Mock private AccessControl access;
    @Mock private ProvinceRepository provinceRepo;
    @Mock private DistrictRepository districtRepo;
    @Mock private AddressRepository addressRepo;
    @Mock private NotificationService notificationService;
    @Mock private HouseholdRemoval householdRemoval;

    private UserService userService;
    private User citizen;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, gnDivisionRepository, passwordEncoder,
                session, access, provinceRepo, districtRepo, addressRepo, notificationService, householdRemoval);

        Province province = new Province();
        province.setId("province-1");
        province.setName("Western");
        District district = new District();
        district.setId("district-1");
        district.setName("Gampaha");
        GnDivision division = new GnDivision();
        division.setId("gn-1");
        division.setName("Halugama");
        division.setDistrictId("district-1");
        division.setProvinceId("province-1");

        User officer = new User();
        officer.setId("officer-1");
        officer.setRole(Role.GN_OFFICER);
        officer.setGnDivision(division);

        citizen = new User();
        citizen.setId("citizen-1");
        citizen.setEmail("nimal@example.lk");
        citizen.setRole(Role.USER);
        citizen.setStatus(UserStatus.ACTIVE);
        citizen.setTempPassword(true);
        citizen.setGnDivision(division);
        citizen.setDistrict(district);
        citizen.setProvince(province);
        citizen.setProfile(new UserProfile("199512345678", "Nimal Perera", "0771234567", null));

        when(session.getCurrentUser()).thenReturn(officer);
        when(gnDivisionRepository.findById("gn-1")).thenReturn(Optional.of(division));
        when(gnDivisionRepository.findAllById(any())).thenReturn(List.of(division));
        when(userRepository.findByIdAndRole("citizen-1", Role.USER)).thenReturn(Optional.of(citizen));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(addressRepo.findByHouseHolderId("citizen-1")).thenReturn(new ArrayList<>());
        when(addressRepo.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
    }

    private static AddressDto home(String city) {
        return new AddressDto(null, "12", "Temple Road", null, null, city, null, 7.1, 80.0,
                "HOUSE", null, "Western", "Gampaha", true);
    }

    @Test
    @DisplayName("updateCitizen saves every edited field and returns the full citizen view")
    void updatesAllFields() {
        UpdateCitizenRequest request = new UpdateCitizenRequest("Nimal Silva", "0779999999", home("Mirigama"), null,
                "nimal.silva@example.lk", "199512345679", "0112223334",
                List.of(home("Pasyala")), List.of(new CitizenMemberDTO("Kamala Silva", "", "", "")));

        CitizenResponseDTO result = userService.updateCitizen("citizen-1", request);

        assertEquals("Nimal Silva", result.fullName());
        assertEquals("nimal.silva@example.lk", result.email());
        assertEquals("199512345679", result.nic());
        assertEquals("0112223334", result.secondaryPhone());
        assertEquals("Mirigama", result.address().city());
        assertEquals(1, result.properties().size());
        assertEquals(1, result.members().size());
        assertEquals(2, result.propertyCount());
        assertEquals("Halugama", result.gnDivisionName());
        assertEquals("Gampaha", result.districtName());
        verify(notificationService, atLeastOnce()).send(any());
    }

    @Test
    @DisplayName("updateCitizen refuses an email that belongs to someone else")
    void refusesTakenEmail() {
        when(userRepository.existsByEmail("taken@example.lk")).thenReturn(true);
        UpdateCitizenRequest request = new UpdateCitizenRequest(null, null, null, null,
                "taken@example.lk", null, null, null, null);

        ApiException error = assertThrows(ApiException.class, () -> userService.updateCitizen("citizen-1", request));
        assertEquals(ErrorCode.EMAIL_ALREADY_EXISTS, error.getErrorCode());
    }

    @Test
    @DisplayName("resendCitizenWelcome issues a new temporary password while the citizen has not signed in")
    void resendsWelcome() {
        userService.resendCitizenWelcome("citizen-1");

        assertTrue(citizen.isTempPassword());
        assertEquals("hashed", citizen.getPassword());
        verify(notificationService, atLeastOnce()).send(any());
    }

    @Test
    @DisplayName("resendCitizenWelcome refuses once the citizen has signed in")
    void refusesResendAfterSignIn() {
        citizen.setTempPassword(false);

        assertThrows(ApiException.class, () -> userService.resendCitizenWelcome("citizen-1"));
        verify(notificationService, never()).send(any());
        assertFalse(citizen.isTempPassword());
    }
}
