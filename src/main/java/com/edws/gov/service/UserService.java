package com.edws.gov.service;

import com.edws.gov.common.PageResponse;
import com.edws.gov.dto.user.*;
import com.edws.gov.entity.*;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.*;
import com.edws.gov.security.AccessControl;
import com.edws.gov.security.SessionContext;
import com.edws.gov.security.TemporaryPassword;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.edws.gov.dto.auth.CitizenWelcomeContent;
import com.edws.gov.dto.user.CitizenResponseDTO;
import com.edws.gov.dto.user.UpdateCitizenRequest;
import com.edws.gov.notification.NotificationChannel;
import com.edws.gov.notification.NotificationRecipient;
import com.edws.gov.notification.NotificationRequest;
import com.edws.gov.notification.NotificationService;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import com.edws.gov.dto.PageResponseDTO;
import com.edws.gov.dto.user.CitizenMemberDTO;
import com.edws.gov.entity.FamilyMember;
import com.edws.gov.entity.UserProfile;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import java.util.ArrayList;
import java.util.List;


@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;
    private final GnDivisionRepository gnDivisionRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionContext session;
    private final AccessControl access;
    private final ProvinceRepository provinceRepo;
    private final DistrictRepository districtRepo;
    private final AddressRepository addressRepo;
    private final NotificationService notificationService;
    private final HouseholdRemoval householdRemoval;

    public UserService(UserRepository userRepository,
                       GnDivisionRepository gnDivisionRepository,
                       PasswordEncoder passwordEncoder,
                       SessionContext session,
                       AccessControl access,
                       ProvinceRepository provinceRepo,
                       DistrictRepository districtRepo,
                       AddressRepository addressRepo,
                       NotificationService notificationService,
                       HouseholdRemoval householdRemoval
                       ) {
        this.userRepository = userRepository;
        this.gnDivisionRepository = gnDivisionRepository;
        this.passwordEncoder = passwordEncoder;
        this.session = session;
        this.access = access;
        this.provinceRepo = provinceRepo;
        this.districtRepo = districtRepo;
        this.addressRepo = addressRepo;
        this.notificationService = notificationService;
        this.householdRemoval = householdRemoval;
    }

    @Transactional
    public UserResponseDTO createCitizen(CitizenRequestDTO request) {
        User officer = session.getCurrentUser();
        GnDivision division = resolveResidenceDivision(officer, request);

        String email = normalise(request.email());
        if (userRepository.existsByEmail(email)) throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
        if (userRepository.existsByProfile_Nic(request.nic())) throw new ApiException(ErrorCode.NIC_ALREADY_EXISTS);

        District district = districtRepo.findById(division.getDistrictId())
                .orElseThrow(() -> new ApiException(ErrorCode.GN_DIVISION_NOT_FOUND,"GN division points at a missing district"));
        Province province = provinceRepo.findById(division.getProvinceId())
                .orElseThrow(() -> new ApiException(ErrorCode.GN_DIVISION_NOT_FOUND,"GN division points at a missing province"));

        String temporaryPassword = generateTemporaryPassword();

        User citizen = new User();
        citizen.setEmail(email);
        citizen.setPassword(passwordEncoder.encode(temporaryPassword));
        citizen.setTempPassword(true);
        citizen.setRole(Role.USER);
        citizen.setStatus(UserStatus.ACTIVE);
        citizen.setProfile(new UserProfile(request.nic(), request.fullName(), request.phone(),new Address(request.address())));
        citizen.setGnDivision(division);
        citizen.setDistrict(district);
        citizen.setProvince(province);
        citizen.setRegisteredBy(officer);
        citizen.setMembers(toMembers(request.members()));

        if (citizen.getProfile() != null) {
            citizen.getProfile().setSecondaryPhone(request.secondaryPhone());
        }

        User savedUser = userRepository.save(citizen);
        savePrimaryHome(request.address(), savedUser.getId(), division);

        List<Address> properties  = saveOtherProperties(request.properties() , savedUser.getId(), division);
        savedUser.setProperties(properties);
        User savedWithProperties = userRepository.save(savedUser);
        sendWelcome(savedWithProperties, temporaryPassword);

        return savedWithProperties.toUserResponseDTO();
    }


    @Transactional
    public UserResponseDTO saveFamilyMembers(List<CitizenRequestDTO> familyMembers, String householderId) {
        if (familyMembers == null || familyMembers.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "At least one family member is required");
        }

        User officer = session.getCurrentUser();
        GnDivision division = resolveOfficerDivision(officer);
        User householder = loadCitizenInDivision(householderId, division);

        if (!householder.isHouseHolder()) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER,"User " + householderId + " is not a household head");
        }

        assertNewIdentifiers(familyMembers);
        District district = districtRepo.findById(division.getDistrictId())
                .orElseThrow(() -> new ApiException(ErrorCode.GN_DIVISION_NOT_FOUND,"GN division points at a missing district"));
        Province province = provinceRepo.findById(division.getProvinceId())
                .orElseThrow(() -> new ApiException(ErrorCode.GN_DIVISION_NOT_FOUND,"GN division points at a missing province"));

        Address householdAddress = householder.getProfile() == null ? null : householder.getProfile().getAddress();

        Map<User, String> credentials = new LinkedHashMap<>();
        List<User> members = new ArrayList<>(familyMembers.size());

        for (CitizenRequestDTO request : familyMembers) {
            if (request.gnDivisionId() != null && !division.getId().equals(request.gnDivisionId())) {
                throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE, "Family members must belong to the household's GN division");
            }

            String temporaryPassword = generateTemporaryPassword();

            User member = new User();
            member.setEmail(normalise(request.email()));
            member.setPassword(passwordEncoder.encode(temporaryPassword));
            member.setTempPassword(true);
            member.setHouseHolder(false);
            member.setRole(Role.USER);
            member.setStatus(UserStatus.ACTIVE);
            member.setProfile(new UserProfile(request.nic(), request.fullName(), request.phone(),new Address(request.address())));
            member.setGnDivision(division);
            member.setDistrict(district);
            member.setProvince(province);
            member.setRegisteredBy(officer);

            credentials.put(member, temporaryPassword);
            members.add(member);
        }

        List<User> savedMembers = userRepository.saveAll(members);
        savedMembers.forEach(member -> sendWelcome(member, credentials.get(member)));
        List<User> household = householder.getFamilyMembers() == null ? new ArrayList<>() : new ArrayList<>(householder.getFamilyMembers());
        household.addAll(savedMembers);
        householder.setFamilyMembers(household);

        savedMembers.forEach(m -> m.setFamilyMembers(new ArrayList<>(List.of(householder))));

        List<User> toSave = new ArrayList<>(savedMembers);
        toSave.add(householder);
        List<User> users = userRepository.saveAll(toSave);
        Optional<User> houseHolderWithFamilyMembers = userRepository.findById(householderId);

        log.info("Officer {} added {} family members to householder {}",officer.getId(), savedMembers.size(), householder.getId());
        return  houseHolderWithFamilyMembers.get().toUserResponseDTO();
        // send email and phone
    }

    private void assertNewIdentifiers(List<CitizenRequestDTO> members) {
        Set<String> emails = new HashSet<>();
        Set<String> nics = new HashSet<>();

        for (CitizenRequestDTO req : members) {
            String email = normalise(req.email());

            if (!emails.add(email)) {
                throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS,
                        "Email " + req.email() + " appears more than once in this request");
            }
            if (!nics.add(req.nic())) {
                throw new ApiException(ErrorCode.NIC_ALREADY_EXISTS,
                        "NIC " + req.nic() + " appears more than once in this request");
            }
            if (userRepository.existsByEmail(email)) {
                throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS,
                        "An account already exists for " + req.email());
            }
            if (userRepository.existsByProfile_Nic(req.nic())) {
                throw new ApiException(ErrorCode.NIC_ALREADY_EXISTS,
                        "An account already exists for NIC " + req.nic());
            }
        }
    }

    private GnDivision resolveResidenceDivision(User officer, CitizenRequestDTO request) {
        GnDivision own = resolveOfficerDivision(officer);

        if (request.gnDivisionId() != null && !own.getId().equals(request.gnDivisionId())) {
            throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE,"You can only register citizens in your own GN division");
        }
        if (request.districtId() != null && !request.districtId().equals(own.getDistrictId())) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER,"districtId does not match the GN division");
        }
        if (request.provinceId() != null && !request.provinceId().equals(own.getProvinceId())) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER,
                    "provinceId does not match the GN division");
        }
        return own;
    }

    public CitizenResponseDTO findCitizen(String citizenId) {
        GnDivision division = resolveOfficerDivision(session.getCurrentUser());
        return CitizenResponseDTO.of(loadCitizenInDivision(citizenId, division));
    }

    public CitizenResponseDTO updateCitizen(String citizenId, UpdateCitizenRequest request) {
        GnDivision division = resolveOfficerDivision(session.getCurrentUser());
        User citizen = loadCitizenInDivision(citizenId, division);

        boolean emailChanged = false;
        if (request.email() != null && !request.email().isBlank()) {
            String email = normalise(request.email());
            if (!email.equals(citizen.getEmail())) {
                if (userRepository.existsByEmail(email)) {
                    throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
                }
                citizen.setEmail(email);
                emailChanged = true;
            }
        }

        UserProfile profile = citizen.getProfile() == null ? new UserProfile() : citizen.getProfile();
        if (request.nic() != null && !request.nic().isBlank() && !request.nic().equals(profile.getNic())) {
            if (userRepository.existsByProfile_Nic(request.nic())) {
                throw new ApiException(ErrorCode.NIC_ALREADY_EXISTS);
            }
            profile.setNic(request.nic());
        }
        if (request.fullName() != null && !request.fullName().isBlank()) {
            profile.setFullName(request.fullName().trim());
        }
        if (request.phone() != null && !request.phone().isBlank()) {
            profile.setPhone(request.phone());
        }
        if (request.secondaryPhone() != null) {
            profile.setSecondaryPhone(request.secondaryPhone().isBlank() ? null : request.secondaryPhone());
        }
        if (request.address() != null) {
            profile.setAddress(new Address(request.address()));
            replacePrimaryHome(request.address(), citizen.getId(), division);
        }
        citizen.setProfile(profile);

        if (request.properties() != null) {
            addressRepo.findByHouseHolderId(citizen.getId()).stream()
                    .filter(address -> !address.isPrimary())
                    .forEach(addressRepo::delete);
            citizen.setProperties(new ArrayList<>(saveOtherProperties(request.properties(), citizen.getId(), division)));
        }
        if (request.members() != null) {
            citizen.setMembers(new ArrayList<>(toMembers(request.members())));
        }
        if (request.status() != null) {
            citizen.setStatus(request.status());
        }

        User saved = userRepository.save(citizen);
        if (emailChanged && saved.isTempPassword()) {
            issueWelcome(saved);
        }
        log.info("Citizen {} updated", saved.getId());
        return CitizenResponseDTO.of(saved);
    }

    public void resendCitizenWelcome(String citizenId) {
        GnDivision division = resolveOfficerDivision(session.getCurrentUser());
        User citizen = loadCitizenInDivision(citizenId, division);
        if (!citizen.isTempPassword()) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER,
                    "This citizen has already signed in. They can use Forgot password to get a new one.");
        }
        issueWelcome(citizen);
        log.info("Welcome details sent again to citizen {}", citizen.getId());
    }

    private void issueWelcome(User citizen) {
        String temporaryPassword = generateTemporaryPassword();
        citizen.setPassword(passwordEncoder.encode(temporaryPassword));
        citizen.setTempPassword(true);
        User saved = userRepository.save(citizen);
        sendWelcome(saved, temporaryPassword);
    }

    public void removeCitizen(String citizenId) {
        User officer = session.getCurrentUser();
        User citizen = loadCitizenInDivision(citizenId, resolveOfficerDivision(officer));
        householdRemoval.removeCitizenAndPersonalData(citizen);
        log.info("Officer {} removed citizen {} from the register", officer.getId(), citizenId);
    }

    private void replacePrimaryHome(AddressDto home, String householderId, GnDivision residence) {
        addressRepo.findByHouseHolderId(householderId).stream()
                .filter(Address::isPrimary)
                .forEach(addressRepo::delete);
        savePrimaryHome(home, householderId, residence);
    }

    private void sendWelcome(User citizen, String temporaryPassword) {
        String fullName = citizen.getProfile() == null ? null : citizen.getProfile().getFullName();
        String phone = citizen.getProfile() == null ? null : citizen.getProfile().getPhone();
        NotificationRecipient recipient = NotificationRecipient.builder()
                .userId(citizen.getId())
                .name(fullName)
                .email(citizen.getEmail())
                .phone(phone)
                .build();
        CitizenWelcomeContent content = new CitizenWelcomeContent(fullName, citizen.getEmail(), temporaryPassword);
        for (NotificationChannel channel : List.of(NotificationChannel.EMAIL, NotificationChannel.SMS)) {
            notificationService.send(NotificationRequest.builder()
                    .template("citizen-welcome")
                    .channel(channel)
                    .subject("You are registered for disaster warnings")
                    .recipient(recipient)
                    .content(content)
                    .build());
        }
    }

    private void savePrimaryHome(AddressDto home, String householderId, GnDivision residence) {
        if (home == null) {
            return;
        }
        Address primaryHome = new Address(home);
        primaryHome.setHouseHolderId(householderId);
        primaryHome.setGnDivision(residence.getId());
        primaryHome.setPrimary(true);
        addressRepo.save(primaryHome);
    }

    private List<Address> saveOtherProperties(List<AddressDto> requests, String householderId, GnDivision residence) {
        if (requests == null || requests.isEmpty()) {
            return Collections.emptyList();
        }

        Set<String> divisionIds = requests.stream()
                .map(AddressDto::gnDivision)
                .filter(id -> id != null && !id.isBlank())
                .collect(Collectors.toSet());

        Map<String, GnDivision> divisions = gnDivisionRepository.findAllById(divisionIds)
                .stream()
                .collect(Collectors.toMap(GnDivision::getId, Function.identity()));

        List<Address> otherProperties = requests.stream()
                .map(request -> {
                    GnDivision division = divisions.getOrDefault(request.gnDivision(), residence);
                    Address property = new Address(request);
                    property.setHouseHolderId(householderId);
                    property.setGnDivision(division.getId());
                    property.setPrimary(false);
                    return property;
                })
                .toList();

        return addressRepo.saveAll(otherProperties);
    }

    private List<User> loadFamilyMembers(List<String> ids) {
        if (ids == null || ids.isEmpty()) return new ArrayList<>();
        List<String> distinct = ids.stream().distinct().toList();
        List<User> found = userRepository.findAllById(distinct);
        if (found.size() != distinct.size()) {
            throw new ApiException(ErrorCode.USER_NOT_FOUND, "One or more family member ids do not exist");
        }
        return new ArrayList<>(found);
    }


    public PageResponseDTO<CitizenResponseDTO> findCitizens(String search, int page, int pageSize) {
        User officer = session.getCurrentUser();
        GnDivision division = resolveOfficerDivision(officer);

        Pageable pageable = PageRequest.of(Math.max(0, page - 1), Math.max(1, pageSize),
                Sort.by(Sort.Direction.DESC, "createdAt"));

        String term = search == null ? "" : search.trim();
        Page<User> citizens = term.isEmpty()
                ? userRepository.findByGnDivisionAndRole(division, Role.USER, pageable)
                : userRepository.searchCitizens(storedIdOf(division), Pattern.quote(term), pageable);

        return PageResponseDTO.of(citizens, CitizenResponseDTO::of);
    }

    private Object storedIdOf(GnDivision division) {
        String id = division.getId();
        return ObjectId.isValid(id) ? new ObjectId(id) : id;
    }

    private List<FamilyMember> toMembers(List<CitizenMemberDTO> members) {
        if (members == null || members.isEmpty()) {
            return new ArrayList<>();
        }

        return members.stream()
                .filter(member -> member.fullName() != null && !member.fullName().isBlank())
                .map(member -> {
                    FamilyMember entity = new FamilyMember();
                    entity.setName(member.fullName());
                    entity.setNic(member.nic());
                    entity.setPhone(member.phone());
                    entity.setEmail(member.email());
                    return entity;
                })
                .toList();
    }

    private String generateTemporaryPassword() {
        return TemporaryPassword.generate();
    }

    private GnDivision resolveOfficerDivision(User officer) {
        GnDivision reference = officer.getGnDivision();
        if (reference == null || reference.getId() == null) {
            throw new ApiException(ErrorCode.GN_DIVISION_NOT_ASSIGNED);
        }
        return gnDivisionRepository.findById(reference.getId())
                .orElseThrow(() -> new ApiException(ErrorCode.GN_DIVISION_NOT_FOUND));
    }


    private User loadCitizenInDivision(String citizenId, GnDivision division) {
        User citizen = userRepository.findByIdAndRole(citizenId, Role.USER)
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));

        GnDivision citizenDivision = citizen.getGnDivision();
        if (citizenDivision == null || !division.getId().equals(citizenDivision.getId())) {
            throw new ApiException(ErrorCode.USER_NOT_FOUND);
        }
        return citizen;
    }

    private String normalise(String email) {
        return email == null ? null : email.trim().toLowerCase();
    }
}
