package com.edws.gov.repo;

import com.edws.gov.entity.AvailabilityChange;
import org.springframework.data.repository.Repository;

import java.util.List;

public interface AvailabilityChangeRepository extends Repository<AvailabilityChange, String> {

    AvailabilityChange insert(AvailabilityChange change);

    List<AvailabilityChange> findByUserIdOrderByAtDesc(String userId);
}
