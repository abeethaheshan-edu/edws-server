package com.edws.gov.repo;

import com.edws.gov.entity.GnDivision;
import com.edws.gov.entity.User;
import com.edws.gov.enums.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.util.Optional;

public interface UserRepository extends MongoRepository<User, String> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByProfile_Nic(String nic);

    Optional<User> findByProfile_Nic(String nic);

    Page<User> findByGnDivisionAndRole(GnDivision gnDivision, Role role, Pageable pageable);

    Optional<User> findByIdAndRole(String id, Role role);

    long countByGnDivisionAndRole(GnDivision gnDivision, Role role);

    @Query("{ 'gnDivision': ?0, 'role': 'USER', '$or': [ "
            + "{ 'email': { '$regex': ?1, '$options': 'i' } }, "
            + "{ 'profile.fullName': { '$regex': ?1, '$options': 'i' } }, "
            + "{ 'profile.nic': { '$regex': ?1, '$options': 'i' } } ] }")
    Page<User> searchCitizens(Object gnDivisionId, String quotedTerm, Pageable pageable);
}
