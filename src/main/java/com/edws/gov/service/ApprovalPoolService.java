package com.edws.gov.service;

import com.edws.gov.dto.pool.AvailabilityChangeDTO;
import com.edws.gov.dto.pool.PoolMemberDTO;
import com.edws.gov.dto.pool.PoolTeamDTO;
import com.edws.gov.dto.pool.UnassignedStepDTO;
import com.edws.gov.entity.AvailabilityChange;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.District;
import com.edws.gov.entity.Province;
import com.edws.gov.entity.StepPerson;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.AvailabilityChangeRepository;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.ProvinceRepository;
import com.edws.gov.repo.UserRepository;
import com.edws.gov.security.AccountChain;
import com.edws.gov.security.AccountChain.Area;
import com.edws.gov.security.SessionContext;
import com.edws.gov.workflow.AlertWorkflow;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
public class ApprovalPoolService {

    private static final List<Role> TEAM_ROLES = List.of(Role.APPROVER, Role.REVIEWER, Role.DRAWER);
    private static final String HEAD_OFFICE = "Head office";

    private final ApprovalPool approvalPool;
    private final AlertWorkflowService workflowService;
    private final AvailabilityChangeRepository availabilityLog;
    private final UserRepository userRepository;
    private final ProvinceRepository provinceRepository;
    private final DistrictRepository districtRepository;
    private final MongoTemplate mongoTemplate;
    private final SessionContext session;

    public ApprovalPoolService(ApprovalPool approvalPool,
                               AlertWorkflowService workflowService,
                               AvailabilityChangeRepository availabilityLog,
                               UserRepository userRepository,
                               ProvinceRepository provinceRepository,
                               DistrictRepository districtRepository,
                               MongoTemplate mongoTemplate,
                               SessionContext session) {
        this.approvalPool = approvalPool;
        this.workflowService = workflowService;
        this.availabilityLog = availabilityLog;
        this.userRepository = userRepository;
        this.provinceRepository = provinceRepository;
        this.districtRepository = districtRepository;
        this.mongoTemplate = mongoTemplate;
        this.session = session;
    }

    public boolean changeMyAvailability(boolean available) {
        User officer = userRepository.findById(session.getCurrentUserId())
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        if (officer.isAvailableForWork() == available) {
            return available;
        }
        officer.setAvailable(available);
        userRepository.save(officer);
        availabilityLog.insert(changeOf(officer, available));

        if (available) {
            workflowService.assignWaitingSteps();
        } else {
            workflowService.releaseStepsOf(officer);
        }
        return available;
    }

    public List<AvailabilityChangeDTO> availabilityLogOf(String userId) {
        User officer = userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        if (!AccountChain.maySee(session.getCurrentUser(), officer)) {
            throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE);
        }
        return availabilityLog.findByUserIdOrderByAtDesc(userId).stream().map(AvailabilityChangeDTO::of).toList();
    }

    public PoolTeamDTO poolOfMyArea() {
        User admin = session.getCurrentUser();
        AdministrativeScope level = admin.level();
        Area area = Area.of(admin);
        List<User> officers = activeTeamOfficers();

        if (level == AdministrativeScope.NATIONAL) {
            List<PoolTeamDTO> provinces = provinceRepository.findAll().stream()
                    .map(province -> provinceTeam(province, officers))
                    .toList();
            return team(AdministrativeScope.NATIONAL, null, HEAD_OFFICE, officers, provinces);
        }
        if (level == AdministrativeScope.PROVINCE && area.provinceId() != null) {
            Province province = provinceRepository.findById(area.provinceId())
                    .orElseThrow(() -> new ApiException(ErrorCode.AREA_NOT_FOUND));
            return provinceTeam(province, officers);
        }
        if (level == AdministrativeScope.DISTRICT && area.districtId() != null) {
            District district = districtRepository.findById(area.districtId())
                    .orElseThrow(() -> new ApiException(ErrorCode.AREA_NOT_FOUND));
            return districtTeam(district, officers);
        }
        throw new ApiException(ErrorCode.ACCESS_DENIED, "Only a national, province or district admin has an approver pool");
    }

    public List<UnassignedStepDTO> stepsWaitingForMe() {
        User admin = session.getCurrentUser();
        List<UnassignedStepDTO> waiting = new ArrayList<>();
        for (DisasterAlert alert : approvalPool.alertsWithUnassignedSteps()) {
            AlertWorkflow.activeSteps(alert).stream()
                    .filter(step -> step.isUnassigned()
                            && (step.isAdministeredBy(admin) || admin.getRole() == Role.SUPER_ADMIN))
                    .forEach(step -> waiting.add(new UnassignedStepDTO(alert.getId(), alert.getReferenceCode(),
                            alert.getTitle(), step.getOrder(), step.getStage(), step.getLevel(), step.getAreaName())));
        }
        return waiting;
    }

    private PoolTeamDTO provinceTeam(Province province, List<User> officers) {
        List<PoolTeamDTO> districts = districtRepository.findByProvinceId(province.getId()).stream()
                .map(district -> districtTeam(district, officers))
                .toList();
        return team(AdministrativeScope.PROVINCE, province.getId(), province.getName(), officers, districts);
    }

    private PoolTeamDTO districtTeam(District district, List<User> officers) {
        return team(AdministrativeScope.DISTRICT, district.getId(), district.getName(), officers, List.of());
    }

    private PoolTeamDTO team(AdministrativeScope level, String areaId, String areaName,
                             List<User> officers, List<PoolTeamDTO> teamsBelow) {
        List<User> members = officers.stream().filter(officer -> worksIn(officer, level, areaId)).toList();
        return new PoolTeamDTO(level, areaId, areaName,
                membersWithRole(members, Role.APPROVER),
                membersWithRole(members, Role.REVIEWER),
                membersWithRole(members, Role.DRAWER),
                teamsBelow);
    }

    private boolean worksIn(User officer, AdministrativeScope level, String areaId) {
        if (officer.level() != level) {
            return false;
        }
        Area area = Area.of(officer);
        return switch (level) {
            case NATIONAL -> true;
            case PROVINCE -> Objects.equals(area.provinceId(), areaId);
            case DISTRICT -> Objects.equals(area.districtId(), areaId);
            default -> false;
        };
    }

    private List<PoolMemberDTO> membersWithRole(List<User> members, Role role) {
        return members.stream()
                .filter(member -> member.getRole() == role)
                .map(member -> {
                    StepPerson person = StepPerson.of(member);
                    return new PoolMemberDTO(person.getId(), person.getName(), person.getEmail(), role,
                            member.isAvailableForWork(), approvalPool.pendingCount(member.getId()));
                })
                .toList();
    }

    private List<User> activeTeamOfficers() {
        Query query = Query.query(Criteria.where("role").in(TEAM_ROLES).and("status").is(UserStatus.ACTIVE));
        return mongoTemplate.find(query, User.class);
    }

    private AvailabilityChange changeOf(User officer, boolean available) {
        StepPerson person = StepPerson.of(officer);
        Area area = Area.of(officer);
        return AvailabilityChange.builder()
                .userId(officer.getId())
                .name(person.getName())
                .email(person.getEmail())
                .role(officer.getRole())
                .level(officer.level())
                .provinceId(area.provinceId())
                .districtId(area.districtId())
                .available(available)
                .changedById(session.getCurrentUserId())
                .at(Instant.now())
                .build();
    }
}
