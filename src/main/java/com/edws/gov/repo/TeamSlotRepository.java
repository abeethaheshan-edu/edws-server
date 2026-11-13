package com.edws.gov.repo;

import com.edws.gov.entity.TeamSlot;
import com.edws.gov.enums.AdministrativeScope;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface TeamSlotRepository extends MongoRepository<TeamSlot, String> {

    List<TeamSlot> findByLevelAndProvinceIdAndDistrictId(AdministrativeScope level, String provinceId, String districtId);

    Optional<TeamSlot> findByUserId(String userId);
}
