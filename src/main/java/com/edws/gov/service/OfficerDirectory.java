package com.edws.gov.service;

import com.edws.gov.entity.District;
import com.edws.gov.entity.Province;
import com.edws.gov.entity.User;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.ProvinceRepository;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;

@Component
public class OfficerDirectory {

    private final MongoTemplate mongoTemplate;
    private final ProvinceRepository provinceRepository;
    private final DistrictRepository districtRepository;

    public OfficerDirectory(MongoTemplate mongoTemplate,
                            ProvinceRepository provinceRepository,
                            DistrictRepository districtRepository) {
        this.mongoTemplate = mongoTemplate;
        this.provinceRepository = provinceRepository;
        this.districtRepository = districtRepository;
    }

    public List<User> activeOfficers(Role role, AdministrativeScope level, String provinceId, String districtId) {
        Query query = activeWithRole(role);
        if (role.isTeamRole()) {
            query.addCriteria(Criteria.where("adminProfile.administrativeScope").is(level));
        }
        if (level == AdministrativeScope.PROVINCE) {
            Province province = provinceId == null ? null : provinceRepository.findById(provinceId).orElse(null);
            if (province == null) {
                return List.of();
            }
            query.addCriteria(Criteria.where("province").is(province));
        }
        if (level == AdministrativeScope.DISTRICT) {
            District district = districtId == null ? null : districtRepository.findById(districtId).orElse(null);
            if (district == null) {
                return List.of();
            }
            query.addCriteria(Criteria.where("district").is(district));
        }
        return mongoTemplate.find(query, User.class);
    }

    public List<User> activeOfficersInDistricts(Role role, Collection<String> districtIds) {
        if (districtIds == null || districtIds.isEmpty()) {
            return List.of();
        }
        List<District> districts = districtRepository.findAllById(districtIds);
        if (districts.isEmpty()) {
            return List.of();
        }
        Query query = activeWithRole(role).addCriteria(Criteria.where("district").in(districts));
        return mongoTemplate.find(query, User.class);
    }

    public List<User> activeOfficers(Role role) {
        return mongoTemplate.find(activeWithRole(role), User.class);
    }

    private Query activeWithRole(Role role) {
        return new Query()
                .addCriteria(Criteria.where("role").is(role))
                .addCriteria(Criteria.where("status").is(UserStatus.ACTIVE));
    }
}
