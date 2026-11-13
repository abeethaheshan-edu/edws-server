package com.edws.gov.repo;

import com.edws.gov.entity.InvitationToken;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface InvitationTokenRepository extends MongoRepository<InvitationToken, String> {

    Optional<InvitationToken> findByTokenHash(String tokenHash);

    void deleteByUserId(String userId);
}
