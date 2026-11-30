package com.edws.gov.repo;

import com.edws.gov.entity.RefreshToken;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface RefreshTokenRepository extends MongoRepository<RefreshToken, String> {

    Optional<RefreshToken> findByTokenId(String tokenId);

    void deleteByUserId(String userId);
}
