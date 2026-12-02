package com.edws.gov.repo;

import com.edws.gov.entity.DsDivision;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface DsDivisionRepository extends MongoRepository<DsDivision, String> {

    Optional<DsDivision> findByCode(String code);

    Optional<DsDivision> findFirstByNameIgnoreCase(String name);

    Optional<DsDivision> findFirstByDistrictIdAndNameIgnoreCase(String districtId, String name);

    List<DsDivision> findByDistrictId(String districtId);
}
