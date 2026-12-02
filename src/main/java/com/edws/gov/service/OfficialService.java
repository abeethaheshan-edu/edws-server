package com.edws.gov.service;

import com.edws.gov.dto.PageResponseDTO;
import com.edws.gov.dto.user.OfficialRequestDTO;
import com.edws.gov.dto.user.OfficialTeamRequestDTO;
import com.edws.gov.dto.user.TeamSlotAssignRequest;
import com.edws.gov.dto.user.TeamSlotDTO;
import com.edws.gov.dto.user.UserResponseDTO;
import com.edws.gov.entity.AdminProfile;
import com.edws.gov.entity.District;
import com.edws.gov.entity.DsDivision;
import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.Province;
import com.edws.gov.entity.TeamSlot;
import com.edws.gov.entity.User;
import com.edws.gov.entity.UserProfile;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.SlotStatus;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.DsDivisionRepository;
import com.edws.gov.repo.GnDivisionRepository;
import com.edws.gov.repo.ProvinceRepository;
import com.edws.gov.repo.TeamSlotRepository;
import com.edws.gov.repo.UserRepository;
import com.edws.gov.security.AccountChain;
import com.edws.gov.security.AccountChain.Area;
import com.edws.gov.security.SessionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Objects;
import java.util.regex.Pattern;

@Service
public class OfficialService {

    private static final Logger log = LoggerFactory.getLogger(OfficialService.class);

    private final UserRepository userRepository;
    private final GnDivisionRepository gnDivisionRepository;
    private final ProvinceRepository provinceRepository;
    private final DistrictRepository districtRepository;
    private final DsDivisionRepository dsDivisionRepository;
    private final PasswordEncoder passwordEncoder;
    private final MongoTemplate mongoTemplate;
    private final AuthService authService;
    private final SessionContext session;
    private final TeamSlotRepository teamSlotRepository;

    public OfficialService(UserRepository userRepository,
                           GnDivisionRepository gnDivisionRepository,
                           ProvinceRepository provinceRepository,
                           DistrictRepository districtRepository,
                           DsDivisionRepository dsDivisionRepository,
                           PasswordEncoder passwordEncoder,
                           MongoTemplate mongoTemplate,
                           AuthService authService,
                           SessionContext session,
                           TeamSlotRepository teamSlotRepository) {
        this.userRepository = userRepository;
        this.gnDivisionRepository = gnDivisionRepository;
        this.provinceRepository = provinceRepository;
        this.districtRepository = districtRepository;
        this.dsDivisionRepository = dsDivisionRepository;
        this.passwordEncoder = passwordEncoder;
        this.mongoTemplate = mongoTemplate;
        this.authService = authService;
        this.session = session;
        this.teamSlotRepository = teamSlotRepository;
    }

    public PageResponseDTO<UserResponseDTO> findAll(String search, Role role, int page, int pageSize) {
        User caller = session.getCurrentUser();
        Pageable pageable = PageRequest.of(
                Math.max(0, page - 1),
                pageSize <= 0 ? 10 : pageSize,
                Sort.by(Sort.Direction.DESC, "createdAt"));

        Query query = new Query();
        query.addCriteria(Criteria.where("role").ne(Role.USER));
        if (!addAreaCriteria(query, caller)) {
            return PageResponseDTO.of(new PageImpl<User>(List.of(), pageable, 0), User::toUserResponseDTO);
        }

        if (search != null && !search.isBlank()) {
            String quoted = Pattern.quote(search.trim());
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("email").regex(quoted, "i"),
                    Criteria.where("profile.fullName").regex(quoted, "i")));
        }
        if (role != null) {
            query.addCriteria(Criteria.where("role").is(role));
        }

        long total = mongoTemplate.count(query, User.class);
        List<User> officials = mongoTemplate.find(query.with(pageable), User.class);
        Page<User> result = new PageImpl<>(officials, pageable, total);

        return PageResponseDTO.of(result, User::toUserResponseDTO);
    }

    private boolean addAreaCriteria(Query query, User caller) {
        AdministrativeScope level = caller.level();
        if (level == null || caller.getRole() == null || !caller.getRole().isAdminRole()) {
            return false;
        }
        Area own = Area.of(caller);
        switch (level) {
            case NATIONAL -> {
                return true;
            }
            case PROVINCE -> {
                Province province = provinceOf(own.provinceId());
                if (province == null) {
                    return false;
                }
                query.addCriteria(Criteria.where("province").is(province));
                return true;
            }
            case DISTRICT -> {
                District district = districtOf(own.districtId());
                if (district == null) {
                    return false;
                }
                query.addCriteria(Criteria.where("district").is(district));
                return true;
            }
            case DIVISION -> {
                DsDivision division = own.dsDivisionId() == null ? null
                        : dsDivisionRepository.findById(own.dsDivisionId()).orElse(null);
                if (division == null) {
                    return false;
                }
                query.addCriteria(Criteria.where("dsDivision").is(division));
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    public UserResponseDTO findById(String userId) {
        User official = load(userId);
        if (!AccountChain.maySee(session.getCurrentUser(), official)) {
            throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE);
        }
        return official.toUserResponseDTO();
    }

    public UserResponseDTO create(OfficialRequestDTO request) {
        return create(request, null);
    }

    private UserResponseDTO create(OfficialRequestDTO request, String slotId) {
        User caller = session.getCurrentUser();
        String email = request.email().trim().toLowerCase();

        if (request.role() == Role.USER) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "Citizens are registered through the citizen endpoint");
        }
        AdministrativeScope level = resolveLevel(request);
        if (!AccountChain.mayCreateRole(caller, request.role(), level)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED,
                    "Your role cannot create an account with role " + request.role());
        }
        if (userRepository.existsByEmail(email)) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }

        User official = new User();
        official.setEmail(email);
        official.setPassword(passwordEncoder.encode(authService.generateTemporaryPassword()));
        official.setTempPassword(false);
        official.setHouseHolder(false);
        official.setRole(request.role());
        official.setStatus(UserStatus.PENDING);

        UserProfile profile = new UserProfile();
        profile.setFullName(hasText(request.fullName()) ? request.fullName().trim() : null);
        profile.setPhone(hasText(request.telephone()) ? request.telephone().trim() : null);
        official.setProfile(profile);

        applyScope(official, request, level, caller);
        if (!AccountChain.inArea(caller, Area.of(official))) {
            throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE,
                    "You can only create accounts inside your own area");
        }
        if (official.getAdminProfile().getReportsToAdminId() == null) {
            official.getAdminProfile().setReportsToAdminId(caller.getId());
        }

        User saved = userRepository.save(official);

        if (saved.getRole().isTeamRole()) {
            claimSlot(saved, level, slotId);
        } else if (leadsTeam(saved.getRole())) {
            ensureDefaultSlots(level, Area.of(saved));
        }

        authService.sendJoinRequest(saved, caller);

        log.info("Official {} invited by {}", saved.getId(), caller.getId());
        return saved.toUserResponseDTO();
    }

    public UserResponseDTO update(String userId, OfficialRequestDTO request) {
        User caller = session.getCurrentUser();
        User official = load(userId);
        if (request.role() == Role.USER) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "An official cannot be changed into a citizen");
        }
        if (!AccountChain.mayManage(caller, official)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "You cannot change this account");
        }
        AdministrativeScope level = resolveLevel(request);
        boolean superAdmin = caller.getRole() == Role.SUPER_ADMIN;
        if (request.role() == Role.SUPER_ADMIN
                || (!superAdmin && !AccountChain.mayCreateRole(caller, request.role(), level))) {
            throw new ApiException(ErrorCode.ACCESS_DENIED,
                    "Your role cannot assign the role " + request.role());
        }
        String email = request.email().trim().toLowerCase();

        if (!email.equals(official.getEmail()) && userRepository.existsByEmail(email)) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }

        official.setEmail(email);
        official.setRole(request.role());

        UserProfile existing = official.getProfile() == null ? new UserProfile() : official.getProfile();
        if (hasText(request.fullName())) {
            existing.setFullName(request.fullName().trim());
        }
        if (hasText(request.telephone())) {
            existing.setPhone(request.telephone().trim());
        }
        official.setProfile(existing);

        applyScope(official, request, level, caller);
        if (!AccountChain.inArea(caller, Area.of(official))) {
            throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE,
                    "You can only place accounts inside your own area");
        }

        return userRepository.save(official).toUserResponseDTO();
    }

    public void delete(String userId) {
        User caller = session.getCurrentUser();
        User official = load(userId);
        if (!AccountChain.mayManage(caller, official)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "You cannot remove this account");
        }
        official.setStatus(UserStatus.INACTIVE);
        userRepository.save(official);
        authService.revokeInvitations(userId);
        releaseSlot(userId);

        log.info("Official {} deactivated by {}", userId, caller.getId());
    }

    public void resendInvitation(String userId) {
        User caller = session.getCurrentUser();
        User official = load(userId);
        if (!AccountChain.mayManage(caller, official)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "You cannot invite this account");
        }
        if (official.getStatus() != UserStatus.PENDING) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "This account has already joined");
        }
        authService.sendJoinRequest(official, caller);
    }

    public UserResponseDTO assignTeam(String adminId, OfficialTeamRequestDTO request) {
        User caller = session.getCurrentUser();
        User admin = load(adminId);
        if (!admin.getId().equals(caller.getId()) && !AccountChain.mayManage(caller, admin)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "You cannot change this admin's team");
        }

        List<String> memberIds = new ArrayList<>();
        if (request.reviewerIds() != null) {
            memberIds.addAll(request.reviewerIds());
        }
        if (request.drawerIds() != null) {
            memberIds.addAll(request.drawerIds());
        }

        List<User> members = userRepository.findAllById(memberIds);
        members.forEach(member -> {
            if (member.getRole() == null || !member.getRole().isTeamRole()) {
                throw new ApiException(ErrorCode.INVALID_PARAMETER,
                        "Only reviewers and drawers can be assigned to an admin's team");
            }
            if (!AccountChain.mayManage(caller, member)) {
                throw new ApiException(ErrorCode.ACCESS_DENIED,
                        "You cannot assign " + member.getEmail() + " to a team");
            }
            if (member.level() != admin.level()
                    || !AccountChain.inArea(admin, Area.of(member))) {
                throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE,
                        member.getEmail() + " does not work at this admin's level and area");
            }
        });
        members.forEach(member -> {
            AdminProfile profile = member.getAdminProfile() == null ? new AdminProfile() : member.getAdminProfile();
            profile.setReportsToAdminId(admin.getId());
            member.setAdminProfile(profile);
        });
        userRepository.saveAll(members);

        log.info("{} officials now report to admin {}", members.size(), adminId);
        return admin.toUserResponseDTO();
    }

    public List<TeamSlotDTO> teamSlots() {
        User caller = session.getCurrentUser();
        AdministrativeScope level = teamLevelOf(caller);
        Area area = Area.of(caller);
        ensureDefaultSlots(level, area);
        return slotsOf(level, area).stream().map(TeamSlotDTO::of).toList();
    }

    public UserResponseDTO assignSlot(String slotId, TeamSlotAssignRequest request) {
        User caller = session.getCurrentUser();
        AdministrativeScope level = teamLevelOf(caller);
        Area area = Area.of(caller);

        TeamSlot slot = teamSlotRepository.findById(slotId)
                .orElseThrow(() -> new ApiException(ErrorCode.TEAM_SLOT_NOT_FOUND));
        String[] key = teamKey(level, area);
        if (slot.getLevel() != level
                || !Objects.equals(slot.getProvinceId(), key[0])
                || !Objects.equals(slot.getDistrictId(), key[1])) {
            throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE, "This slot belongs to another team");
        }
        if (slot.getStatus() != SlotStatus.VACANT) {
            throw new ApiException(ErrorCode.TEAM_SLOT_TAKEN);
        }

        OfficialRequestDTO official = new OfficialRequestDTO(
                request.fullName(), request.email(), request.telephone(), slot.getRole(), level,
                null, null, area.provinceId(), area.districtId(), null, caller.getId(), null,
                null, null, null, null);
        return create(official, slot.getId());
    }

    private AdministrativeScope teamLevelOf(User caller) {
        AdministrativeScope level = caller.level();
        Role role = caller.getRole();
        boolean leads = role == Role.SUPER_ADMIN || leadsTeam(role);
        if (!leads || level == null) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Only a national, province or district admin has a team");
        }
        return level;
    }

    private static boolean leadsTeam(Role role) {
        return role == Role.ADMIN || role == Role.PROVINCE_ADMIN || role == Role.DISTRICT_ADMIN;
    }

    private static String[] teamKey(AdministrativeScope level, Area area) {
        return switch (level) {
            case PROVINCE -> new String[]{area.provinceId(), null};
            case DISTRICT -> new String[]{area.provinceId(), area.districtId()};
            default -> new String[]{null, null};
        };
    }

    private List<TeamSlot> slotsOf(AdministrativeScope level, Area area) {
        String[] key = teamKey(level, area);
        return teamSlotRepository.findByLevelAndProvinceIdAndDistrictId(level, key[0], key[1]);
    }

    private void ensureDefaultSlots(AdministrativeScope level, Area area) {
        List<TeamSlot> existing = slotsOf(level, area);
        for (Role role : List.of(Role.APPROVER, Role.REVIEWER, Role.DRAWER)) {
            boolean present = existing.stream().anyMatch(slot -> slot.isDefaultSlot() && slot.getRole() == role);
            if (!present) {
                teamSlotRepository.save(newSlot(role, level, area, true));
            }
        }
    }

    private TeamSlot newSlot(Role role, AdministrativeScope level, Area area, boolean defaultSlot) {
        String[] key = teamKey(level, area);
        TeamSlot slot = new TeamSlot();
        slot.setRole(role);
        slot.setLevel(level);
        slot.setProvinceId(key[0]);
        slot.setDistrictId(key[1]);
        slot.setDefaultSlot(defaultSlot);
        slot.setStatus(SlotStatus.VACANT);
        return slot;
    }

    private void claimSlot(User member, AdministrativeScope level, String slotId) {
        Area area = Area.of(member);
        List<TeamSlot> slots = slotsOf(level, area);
        TeamSlot slot = slots.stream()
                .filter(candidate -> candidate.getStatus() == SlotStatus.VACANT
                        && candidate.getRole() == member.getRole()
                        && (slotId == null || slotId.equals(candidate.getId())))
                .findFirst()
                .orElseGet(() -> newSlot(member.getRole(), level, area, false));
        slot.setStatus(SlotStatus.INVITED);
        slot.setEmail(member.getEmail());
        slot.setUserId(member.getId());
        teamSlotRepository.save(slot);
    }

    private void releaseSlot(String userId) {
        teamSlotRepository.findByUserId(userId).ifPresent(slot -> {
            if (slot.isDefaultSlot()) {
                slot.setStatus(SlotStatus.VACANT);
                slot.setEmail(null);
                slot.setUserId(null);
                teamSlotRepository.save(slot);
            } else {
                teamSlotRepository.delete(slot);
            }
        });
    }

    /**
     * The level the account will work at. Fixed by the role for every role except
     * REVIEWER and DRAWER, which must name NATIONAL, PROVINCE or DISTRICT.
     */
    private AdministrativeScope resolveLevel(OfficialRequestDTO request) {
        Role role = request.role();
        AdministrativeScope fixed = role.fixedScope();
        if (fixed != null) {
            return fixed;
        }
        AdministrativeScope requested = request.administrativeScope() == null
                ? null : request.administrativeScope().canonical();
        if (requested == null || !role.allowedScopes().contains(requested)) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER,
                    "A " + role + " must be assigned to the NATIONAL, PROVINCE or DISTRICT level");
        }
        return requested;
    }

    /**
     * Stores the level and the area that goes with it. The parent areas are filled in
     * from the chosen one, so a district officer always carries the province as well.
     * Areas that do not belong to the level are cleared. When the request names no area
     * and the caller works at that same level, the caller's own area is used.
     */
    private void applyScope(User official, OfficialRequestDTO request, AdministrativeScope level, User caller) {
        AdminProfile profile = official.getAdminProfile() == null ? new AdminProfile() : official.getAdminProfile();
        profile.setAdministrativeScope(level);
        profile.setDesignation(request.department());
        profile.setOfficeAddress(request.officeAddress());
        profile.setReportsToAdminId(request.reportsToAdminId());
        official.setAdminProfile(profile);

        Province province = null;
        District district = null;
        DsDivision dsDivision = null;
        GnDivision gnDivision = null;

        switch (level) {
            case NATIONAL -> {
            }
            case PROVINCE -> province = requireProvince(request, caller);
            case DISTRICT -> {
                district = requireDistrict(request, caller);
                province = provinceOf(district.getProvinceId());
            }
            case DIVISION -> {
                dsDivision = requireDsDivision(request, caller);
                district = districtOf(dsDivision.getDistrictId());
                province = provinceOf(dsDivision.getProvinceId() != null
                        ? dsDivision.getProvinceId()
                        : district == null ? null : district.getProvinceId());
            }
            case GN_DIVISION -> {
                gnDivision = requireGnDivision(request, caller);
                dsDivision = gnDivision.getDsDivisionId() == null ? null
                        : dsDivisionRepository.findById(gnDivision.getDsDivisionId()).orElse(null);
                district = districtOf(gnDivision.getDistrictId());
                province = provinceOf(gnDivision.getProvinceId());
            }
            default -> throw new ApiException(ErrorCode.INVALID_PARAMETER,
                    "Unsupported administrative level: " + level);
        }

        official.setProvince(province);
        official.setDistrict(district);
        official.setDsDivision(dsDivision);
        official.setGnDivision(gnDivision);
    }

    private Province requireProvince(OfficialRequestDTO request, User caller) {
        if (hasText(request.provinceId())) {
            return provinceRepository.findById(request.provinceId().trim())
                    .orElseThrow(() -> unknownArea("province", request.provinceId()));
        }
        if (hasText(request.province())) {
            return provinceRepository.findFirstByNameIgnoreCase(request.province().trim())
                    .orElseThrow(() -> unknownArea("province", request.province()));
        }
        Province own = caller == null || caller.getProvince() == null ? null
                : provinceOf(caller.getProvince().getId());
        if (own != null) {
            return own;
        }
        throw missingArea("province");
    }

    private District requireDistrict(OfficialRequestDTO request, User caller) {
        if (hasText(request.districtId())) {
            return districtRepository.findById(request.districtId().trim())
                    .orElseThrow(() -> unknownArea("district", request.districtId()));
        }
        if (hasText(request.district())) {
            return districtRepository.findFirstByNameIgnoreCase(request.district().trim())
                    .orElseThrow(() -> unknownArea("district", request.district()));
        }
        District own = caller == null || caller.getDistrict() == null ? null
                : districtOf(caller.getDistrict().getId());
        if (own != null) {
            return own;
        }
        throw missingArea("district");
    }

    private DsDivision requireDsDivision(OfficialRequestDTO request, User caller) {
        if (hasText(request.dsDivisionId())) {
            return dsDivisionRepository.findById(request.dsDivisionId().trim())
                    .orElseThrow(() -> unknownArea("divisional secretariat division", request.dsDivisionId()));
        }
        if (hasText(request.dsDivision())) {
            String value = request.dsDivision().trim();
            District district = hasText(request.districtId()) || hasText(request.district())
                    ? requireDistrict(request, caller) : null;
            Optional<DsDivision> inDistrict = district == null ? Optional.empty()
                    : dsDivisionRepository.findFirstByDistrictIdAndNameIgnoreCase(district.getId(), value);
            return inDistrict
                    .or(() -> dsDivisionRepository.findByCode(value))
                    .or(() -> district == null ? dsDivisionRepository.findFirstByNameIgnoreCase(value) : Optional.empty())
                    .orElseThrow(() -> district == null
                            ? unknownArea("divisional secretariat division", value)
                            : new ApiException(ErrorCode.INVALID_PARAMETER,
                                    "Unknown divisional secretariat division: " + value + " in " + district.getName() + " district"));
        }
        DsDivision own = caller == null || caller.getDsDivision() == null ? null
                : dsDivisionRepository.findById(caller.getDsDivision().getId()).orElse(null);
        if (own != null) {
            return own;
        }
        throw missingArea("divisional secretariat division");
    }

    private GnDivision requireGnDivision(OfficialRequestDTO request, User caller) {
        if (hasText(request.gnDivisionId())) {
            return gnDivisionRepository.findById(request.gnDivisionId().trim())
                    .orElseThrow(() -> unknownArea("GN division", request.gnDivisionId()));
        }
        if (hasText(request.gnDivision())) {
            String value = request.gnDivision().trim();
            if (hasText(request.dsDivisionId()) || hasText(request.dsDivision())) {
                DsDivision dsDivision = requireDsDivision(request, caller);
                return gnDivisionRepository.findFirstByDsDivisionIdAndNameIgnoreCase(dsDivision.getId(), value)
                        .or(() -> gnDivisionRepository.findByCode(value))
                        .orElseThrow(() -> new ApiException(ErrorCode.INVALID_PARAMETER,
                                "Unknown GN division: " + value + " in " + dsDivision.getName()
                                        + " divisional secretariat"));
            }
            return gnDivisionRepository.findByCode(value)
                    .or(() -> gnDivisionRepository.findFirstByNameIgnoreCase(value))
                    .orElseThrow(() -> unknownArea("GN division", value));
        }
        throw missingArea("GN division");
    }

    private Province provinceOf(String provinceId) {
        return provinceId == null ? null : provinceRepository.findById(provinceId).orElse(null);
    }

    private District districtOf(String districtId) {
        return districtId == null ? null : districtRepository.findById(districtId).orElse(null);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static ApiException unknownArea(String kind, String value) {
        return new ApiException(ErrorCode.INVALID_PARAMETER, "Unknown " + kind + ": " + value);
    }

    private static ApiException missingArea(String kind) {
        return new ApiException(ErrorCode.INVALID_PARAMETER, "A " + kind + " is required for this role");
    }

    private User load(String userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND, "Official not found: " + userId));
    }
}
