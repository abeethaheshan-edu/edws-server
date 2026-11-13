package com.edws.gov.repo;

import com.edws.gov.entity.ThirdParty;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ThirdPartyRepository extends MongoRepository<ThirdParty, String> {
}
