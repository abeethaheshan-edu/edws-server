package com.edws.gov.delivery;

import com.edws.gov.dto.impact.ThirdPartyDTO;
import com.edws.gov.entity.Address;
import com.edws.gov.entity.DisasterAlert;
import com.edws.gov.entity.FamilyMember;
import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.RecipientType;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.repo.GnDivisionRepository;
import com.edws.gov.repo.UserRepository;
import com.edws.gov.service.HouseholdFinder;
import com.edws.gov.service.ImpactService;
import com.edws.gov.service.OfficerDirectory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class RecipientFinder {

    private final HouseholdFinder householdFinder;
    private final ImpactService impactService;
    private final OfficerDirectory officerDirectory;
    private final UserRepository userRepository;
    private final GnDivisionRepository gnDivisionRepository;
    private final MongoTemplate mongoTemplate;

    public RecipientFinder(HouseholdFinder householdFinder,
                           ImpactService impactService,
                           OfficerDirectory officerDirectory,
                           UserRepository userRepository,
                           GnDivisionRepository gnDivisionRepository,
                           MongoTemplate mongoTemplate) {
        this.householdFinder = householdFinder;
        this.impactService = impactService;
        this.officerDirectory = officerDirectory;
        this.userRepository = userRepository;
        this.gnDivisionRepository = gnDivisionRepository;
        this.mongoTemplate = mongoTemplate;
    }

    public List<Recipient> recipientsOf(DisasterAlert alert) {
        List<Address> affectedProperties = alert.isIslandWide() || alert.getArea() == null
                ? List.of() : householdFinder.propertiesInside(alert.getArea());

        List<Recipient> recipients = new ArrayList<>();
        recipients.addAll(alert.isIslandWide() ? everyCitizen() : citizensOf(affectedProperties));
        recipients.addAll(officersOf(alert, affectedProperties));
        recipients.addAll(thirdPartiesOf(alert));
        return recipients;
    }

    private List<Recipient> everyCitizen() {
        Query activeCitizens = Query.query(Criteria.where("role").is(Role.USER).and("status").is(UserStatus.ACTIVE));
        List<Recipient> recipients = new ArrayList<>();
        for (User citizen : mongoTemplate.find(activeCitizens, User.class)) {
            recipients.add(citizen(citizen));
            recipients.addAll(membersWithoutAccounts(citizen));
        }
        return recipients;
    }

    private List<Recipient> citizensOf(List<Address> affectedProperties) {
        Set<String> householderIds = householdFinder.householderIdsOf(affectedProperties);
        List<Recipient> recipients = new ArrayList<>();
        for (User householder : userRepository.findAllById(householderIds)) {
            if (householder.getStatus() != UserStatus.ACTIVE) {
                continue;
            }
            recipients.add(citizen(householder));
            recipients.addAll(membersWithoutAccounts(householder));
            if (householder.getFamilyMembers() != null) {
                householder.getFamilyMembers().stream()
                        .filter(member -> member != null && member.getStatus() == UserStatus.ACTIVE)
                        .forEach(member -> recipients.add(citizen(member)));
            }
        }
        return recipients;
    }

    private List<Recipient> membersWithoutAccounts(User householder) {
        if (householder.getMembers() == null) {
            return List.of();
        }
        return householder.getMembers().stream()
                .filter(member -> member.getPhone() != null && !member.getPhone().isBlank())
                .map(this::member)
                .toList();
    }

    private List<Recipient> officersOf(DisasterAlert alert, List<Address> affectedProperties) {
        List<User> officers = new ArrayList<>();
        if (alert.isIslandWide()) {
            for (Role role : List.of(Role.PROVINCE_ADMIN, Role.DISTRICT_ADMIN, Role.DIVISION_ADMIN, Role.GN_OFFICER)) {
                officers.addAll(officerDirectory.activeOfficers(role));
            }
        } else {
            for (String provinceId : alert.getAffectedProvinceIds()) {
                officers.addAll(officerDirectory.activeOfficers(
                        Role.PROVINCE_ADMIN, AdministrativeScope.PROVINCE, provinceId, null));
            }
            officers.addAll(officerDirectory.activeOfficersInDistricts(Role.DISTRICT_ADMIN, alert.getAffectedDistrictIds()));
            officers.addAll(officerDirectory.activeOfficersInDistricts(Role.DIVISION_ADMIN, alert.getAffectedDistrictIds()));
            officers.addAll(gnOfficersOf(affectedProperties));
        }
        return officers.stream().map(this::officer).toList();
    }

    private List<User> gnOfficersOf(List<Address> affectedProperties) {
        Set<String> divisionIds = affectedProperties.stream()
                .map(Address::getGnDivision)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (divisionIds.isEmpty()) {
            return List.of();
        }
        List<GnDivision> divisions = gnDivisionRepository.findAllById(divisionIds);
        if (divisions.isEmpty()) {
            return List.of();
        }
        Query officersOfDivisions = Query.query(Criteria.where("role").is(Role.GN_OFFICER)
                .and("status").is(UserStatus.ACTIVE)
                .and("gnDivision").in(divisions));
        return mongoTemplate.find(officersOfDivisions, User.class);
    }

    private List<Recipient> thirdPartiesOf(DisasterAlert alert) {
        return impactService.forAlert(alert).thirdParties().stream().map(this::thirdParty).toList();
    }

    private Recipient citizen(User user) {
        return new Recipient(RecipientType.CITIZEN, user.getId(), nameOf(user), phoneOf(user), null);
    }

    private Recipient member(FamilyMember member) {
        return new Recipient(RecipientType.CITIZEN, null, member.getName(), member.getPhone(), null);
    }

    private Recipient officer(User user) {
        return new Recipient(RecipientType.OFFICER, user.getId(), nameOf(user), phoneOf(user), user.getEmail());
    }

    private Recipient thirdParty(ThirdPartyDTO party) {
        return new Recipient(RecipientType.THIRD_PARTY, null, party.name(), party.phone(), party.email());
    }

    private String nameOf(User user) {
        return user.getProfile() == null ? null : user.getProfile().getFullName();
    }

    private String phoneOf(User user) {
        return user.getProfile() == null ? null : user.getProfile().getPhone();
    }
}
