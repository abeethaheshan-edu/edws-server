package com.edws.gov.repo;

import com.edws.gov.entity.Address;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface AddressRepository extends MongoRepository<Address, String> {

    List<Address> findByHouseHolderId(String houseHolderId);
}
