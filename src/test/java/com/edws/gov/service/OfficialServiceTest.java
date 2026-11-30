package com.edws.gov.service;

import com.edws.gov.dto.user.OfficialRequestDTO;
import com.edws.gov.dto.user.UserResponseDTO;
import com.edws.gov.entity.AdminProfile;
import com.edws.gov.entity.District;
import com.edws.gov.entity.Province;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.DsDivisionRepository;
import com.edws.gov.repo.GnDivisionRepository;
import com.edws.gov.repo.ProvinceRepository;
import com.edws.gov.repo.TeamSlotRepository;
import com.edws.gov.repo.UserRepository;
import com.edws.gov.security.SessionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OfficialServiceTest {

    private static final String PROVINCE_ID = "province-1";
    private static final String DISTRICT_ID = "district-1";

    @Mock private UserRepository userRepository;
    @Mock private GnDivisionRepository gnDivisionRepository;
    @Mock private ProvinceRepository provinceRepository;
    @Mock private DistrictRepository districtRepository;
    @Mock private DsDivisionRepository dsDivisionRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private MongoTemplate mongoTemplate;
    @Mock private AuthService authService;
    @Mock private SessionContext session;
    @Mock private TeamSlotRepository teamSlotRepository;

    private OfficialService officialService;
    private Province province;
    private District district;

    @BeforeEach
    void setUp() {
        officialService = new OfficialService(userRepository, gnDivisionRepository, provinceRepository,
                districtRepository, dsDivisionRepository, passwordEncoder, mongoTemplate, authService, session,
                teamSlotRepository);

        province = new Province();
        province.setId(PROVINCE_ID);
        province.setName("Western");

        district = new District();
        district.setId(DISTRICT_ID);
        district.setName("Kalutara");
        district.setProvinceId(PROVINCE_ID);

        when(provinceRepository.findById(PROVINCE_ID)).thenReturn(Optional.of(province));
        when(provinceRepository.findFirstByNameIgnoreCase("Western")).thenReturn(Optional.of(province));
        when(districtRepository.findById(DISTRICT_ID)).thenReturn(Optional.of(district));
        when(userRepository.existsByEmail(anyString())).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
        when(authService.generateTemporaryPassword()).thenReturn("TempAbc123#1");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId("official-1");
            }
            return saved;
        });
    }

    @Test
    @DisplayName("a district admin cannot create a super admin")
    void districtAdminCannotCreateSuperAdmin() {
        signInAs(Role.DISTRICT_ADMIN, null);

        ApiException thrown = assertThrows(ApiException.class,
                () -> officialService.create(request(Role.SUPER_ADMIN, null, null, null, null)));

        assertEquals(ErrorCode.ACCESS_DENIED, thrown.getErrorCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("a district admin cannot create an account at a higher level")
    void districtAdminCannotCreateProvinceAdmin() {
        signInAs(Role.DISTRICT_ADMIN, null);

        ApiException thrown = assertThrows(ApiException.class,
                () -> officialService.create(request(Role.PROVINCE_ADMIN, null, PROVINCE_ID, null, null)));

        assertEquals(ErrorCode.ACCESS_DENIED, thrown.getErrorCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("a reviewer, who is not an admin, cannot create any account")
    void reviewerCannotCreateAccounts() {
        signInAs(Role.REVIEWER, AdministrativeScope.NATIONAL);

        ApiException thrown = assertThrows(ApiException.class,
                () -> officialService.create(request(Role.GN_OFFICER, null, null, null, null)));

        assertEquals(ErrorCode.ACCESS_DENIED, thrown.getErrorCode());
    }

    @Test
    @DisplayName("a province admin adds a drawer to their own level, with the province stored")
    void provinceAdminCreatesOwnDrawer() {
        signInAs(Role.PROVINCE_ADMIN, null);

        UserResponseDTO created = officialService.create(
                request(Role.DRAWER, AdministrativeScope.PROVINCE, PROVINCE_ID, null, null));

        assertEquals(Role.DRAWER, created.role());
        assertEquals(AdministrativeScope.PROVINCE, created.administrativeScope());
        assertEquals(PROVINCE_ID, created.provinceId());
        assertNull(created.districtId());
    }

    @Test
    @DisplayName("a province admin cannot add a drawer to the national team")
    void provinceAdminCannotCreateNationalDrawer() {
        signInAs(Role.PROVINCE_ADMIN, null);

        ApiException thrown = assertThrows(ApiException.class,
                () -> officialService.create(request(Role.DRAWER, AdministrativeScope.NATIONAL, null, null, null)));

        assertEquals(ErrorCode.ACCESS_DENIED, thrown.getErrorCode());
    }

    @Test
    @DisplayName("a reviewer or drawer must be given a level")
    void teamRoleNeedsLevel() {
        signInAs(Role.SUPER_ADMIN, null);

        ApiException missing = assertThrows(ApiException.class,
                () -> officialService.create(request(Role.REVIEWER, null, null, null, null)));
        ApiException tooLow = assertThrows(ApiException.class,
                () -> officialService.create(request(Role.REVIEWER, AdministrativeScope.GN_DIVISION, null, null, null)));

        assertEquals(ErrorCode.INVALID_PARAMETER, missing.getErrorCode());
        assertEquals(ErrorCode.INVALID_PARAMETER, tooLow.getErrorCode());
    }

    @Test
    @DisplayName("a district account carries its district and the parent province")
    void districtLevelFillsProvince() {
        signInAs(Role.PROVINCE_ADMIN, null);

        UserResponseDTO created = officialService.create(
                request(Role.DISTRICT_ADMIN, null, null, DISTRICT_ID, null));

        assertEquals(AdministrativeScope.DISTRICT, created.administrativeScope());
        assertEquals(DISTRICT_ID, created.districtId());
        assertEquals(PROVINCE_ID, created.provinceId());
    }

    @Test
    @DisplayName("the level of a fixed-level role comes from the role, not from the request")
    void fixedLevelIgnoresRequestScope() {
        signInAs(Role.SUPER_ADMIN, null);

        UserResponseDTO created = officialService.create(
                request(Role.PROVINCE_ADMIN, AdministrativeScope.NATIONAL, null, null, "Western"));

        assertEquals(AdministrativeScope.PROVINCE, created.administrativeScope());
        assertEquals(PROVINCE_ID, created.provinceId());
    }

    @Test
    @DisplayName("an area-bound role without its area is rejected")
    void areaIsRequired() {
        signInAs(Role.SUPER_ADMIN, null);

        ApiException thrown = assertThrows(ApiException.class,
                () -> officialService.create(request(Role.PROVINCE_ADMIN, null, null, null, null)));

        assertEquals(ErrorCode.INVALID_PARAMETER, thrown.getErrorCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("a new account is PENDING and receives a join request, never a password")
    void newAccountIsPendingAndInvited() {
        signInAs(Role.SUPER_ADMIN, null);

        UserResponseDTO created = officialService.create(request(Role.PROVINCE_ADMIN, null, PROVINCE_ID, null, null));

        assertEquals(UserStatus.PENDING, created.status());
        verify(authService).sendJoinRequest(any(User.class), any(User.class));
    }

    @Test
    @DisplayName("the super admin cannot skip the chain and create a district admin")
    void superAdminCannotCreateDistrictAdmin() {
        signInAs(Role.SUPER_ADMIN, null);

        ApiException thrown = assertThrows(ApiException.class,
                () -> officialService.create(request(Role.DISTRICT_ADMIN, null, null, DISTRICT_ID, null)));

        assertEquals(ErrorCode.ACCESS_DENIED, thrown.getErrorCode());
    }

    @Test
    @DisplayName("a province admin cannot create a district admin in another province")
    void provinceAdminCannotReachAnotherProvince() {
        signInAs(Role.PROVINCE_ADMIN, null);
        District other = new District();
        other.setId("district-9");
        other.setName("Galle");
        other.setProvinceId("province-9");
        Province otherProvince = new Province();
        otherProvince.setId("province-9");
        otherProvince.setName("Southern");
        when(districtRepository.findById("district-9")).thenReturn(Optional.of(other));
        when(provinceRepository.findById("province-9")).thenReturn(Optional.of(otherProvince));

        ApiException thrown = assertThrows(ApiException.class,
                () -> officialService.create(request(Role.DISTRICT_ADMIN, null, null, "district-9", null)));

        assertEquals(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE, thrown.getErrorCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("a district admin cannot create GN officers: that belongs to the DS admin")
    void districtAdminCannotCreateGnOfficer() {
        signInAs(Role.DISTRICT_ADMIN, null);

        ApiException thrown = assertThrows(ApiException.class,
                () -> officialService.create(request(Role.GN_OFFICER, null, null, null, null)));

        assertEquals(ErrorCode.ACCESS_DENIED, thrown.getErrorCode());
    }

    @Test
    @DisplayName("creating a province admin creates the default approver, reviewer and drawer slots")
    void provinceAdminGetsDefaultSlots() {
        signInAs(Role.SUPER_ADMIN, null);
        when(teamSlotRepository.findByLevelAndProvinceIdAndDistrictId(AdministrativeScope.PROVINCE, PROVINCE_ID, null))
                .thenReturn(java.util.List.of());

        officialService.create(request(Role.PROVINCE_ADMIN, null, PROVINCE_ID, null, null));

        org.mockito.ArgumentCaptor<com.edws.gov.entity.TeamSlot> slots =
                org.mockito.ArgumentCaptor.forClass(com.edws.gov.entity.TeamSlot.class);
        verify(teamSlotRepository, org.mockito.Mockito.times(3)).save(slots.capture());
        assertEquals(java.util.Set.of(Role.APPROVER, Role.REVIEWER, Role.DRAWER),
                slots.getAllValues().stream().map(com.edws.gov.entity.TeamSlot::getRole)
                        .collect(java.util.stream.Collectors.toSet()));
        slots.getAllValues().forEach(slot -> {
            assertEquals(com.edws.gov.enums.SlotStatus.VACANT, slot.getStatus());
            assertEquals(PROVINCE_ID, slot.getProvinceId());
        });
    }

    @Test
    @DisplayName("a new drawer takes the vacant default slot of the team")
    void drawerFillsVacantSlot() {
        signInAs(Role.PROVINCE_ADMIN, null);
        com.edws.gov.entity.TeamSlot vacant = new com.edws.gov.entity.TeamSlot();
        vacant.setId("slot-1");
        vacant.setRole(Role.DRAWER);
        vacant.setLevel(AdministrativeScope.PROVINCE);
        vacant.setProvinceId(PROVINCE_ID);
        vacant.setDefaultSlot(true);
        when(teamSlotRepository.findByLevelAndProvinceIdAndDistrictId(AdministrativeScope.PROVINCE, PROVINCE_ID, null))
                .thenReturn(java.util.List.of(vacant));

        officialService.create(request(Role.DRAWER, AdministrativeScope.PROVINCE, null, null, null));

        assertEquals(com.edws.gov.enums.SlotStatus.INVITED, vacant.getStatus());
        assertEquals("new.official@gov.lk", vacant.getEmail());
        assertEquals("official-1", vacant.getUserId());
        verify(teamSlotRepository).save(vacant);
    }

    @Test
    @DisplayName("an account outside the caller's area cannot be read by id")
    void findByIdIsAreaScoped() {
        signInAs(Role.DISTRICT_ADMIN, null);
        User outsider = new User();
        outsider.setId("outsider");
        outsider.setRole(Role.DIVISION_ADMIN);
        District other = new District();
        other.setId("district-9");
        outsider.setDistrict(other);
        when(userRepository.findById("outsider")).thenReturn(Optional.of(outsider));

        ApiException thrown = assertThrows(ApiException.class, () -> officialService.findById("outsider"));

        assertEquals(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE, thrown.getErrorCode());
    }

    @Test
    @DisplayName("a district admin's listing is narrowed to the district")
    void listingIsAreaScoped() {
        signInAs(Role.DISTRICT_ADMIN, null);
        org.mockito.ArgumentCaptor<org.springframework.data.mongodb.core.query.Query> query =
                org.mockito.ArgumentCaptor.forClass(org.springframework.data.mongodb.core.query.Query.class);
        when(mongoTemplate.count(any(org.springframework.data.mongodb.core.query.Query.class), org.mockito.ArgumentMatchers.eq(User.class)))
                .thenReturn(0L);

        officialService.findAll("", null, 1, 10);

        verify(mongoTemplate).count(query.capture(), org.mockito.ArgumentMatchers.eq(User.class));
        assertEquals(district, query.getValue().getQueryObject().get("district"));
    }

    @Test
    @DisplayName("a deactivated team member frees the default slot")
    void deleteReleasesSlot() {
        signInAs(Role.PROVINCE_ADMIN, null);
        User drawer = new User();
        drawer.setId("drawer-1");
        drawer.setRole(Role.DRAWER);
        drawer.setProvince(province);
        drawer.setAdminProfile(AdminProfile.builder().administrativeScope(AdministrativeScope.PROVINCE).build());
        com.edws.gov.entity.TeamSlot slot = new com.edws.gov.entity.TeamSlot();
        slot.setDefaultSlot(true);
        slot.setUserId("drawer-1");
        slot.setStatus(com.edws.gov.enums.SlotStatus.FILLED);
        when(userRepository.findById("drawer-1")).thenReturn(Optional.of(drawer));
        when(teamSlotRepository.findByUserId("drawer-1")).thenReturn(Optional.of(slot));

        officialService.delete("drawer-1");

        assertEquals(UserStatus.INACTIVE, drawer.getStatus());
        assertEquals(com.edws.gov.enums.SlotStatus.VACANT, slot.getStatus());
        assertNull(slot.getUserId());
        verify(authService).revokeInvitations("drawer-1");
    }

    private void signInAs(Role role, AdministrativeScope scope) {
        User caller = new User();
        caller.setId("caller-1");
        caller.setEmail("caller@gov.lk");
        caller.setRole(role);
        caller.setStatus(UserStatus.ACTIVE);
        caller.setAdminProfile(AdminProfile.builder().administrativeScope(scope).build());
        if (role == Role.PROVINCE_ADMIN || role == Role.DISTRICT_ADMIN) {
            caller.setProvince(province);
        }
        if (role == Role.DISTRICT_ADMIN) {
            caller.setDistrict(district);
        }

        when(session.getCurrentUser()).thenReturn(caller);
        when(session.getCurrentUserId()).thenReturn(caller.getId());
    }

    private OfficialRequestDTO request(Role role,
                                       AdministrativeScope scope,
                                       String provinceId,
                                       String districtId,
                                       String provinceName) {
        return new OfficialRequestDTO(
                "New Official",
                "new.official@gov.lk",
                "0771234567",
                role,
                scope,
                "Disaster Management",
                "Head Office",
                provinceId,
                districtId,
                null,
                null,
                null,
                provinceName,
                null,
                null,
                null);
    }
}
