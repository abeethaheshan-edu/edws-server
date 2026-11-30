package com.edws.gov.repo;

import com.edws.gov.entity.DeviceToken;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeviceTokenRepository extends MongoRepository<DeviceToken, String> {

    Optional<DeviceToken> findByToken(String token);

    List<DeviceToken> findByUserId(String userId);

    List<DeviceToken> findByUserIdIn(Collection<String> userIds);

    void deleteByUserId(String userId);

    void deleteByUserIdAndToken(String userId, String token);
}
