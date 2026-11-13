package com.edws.gov.bootstrap;

import com.edws.gov.entity.Address;
import com.edws.gov.entity.User;
import com.edws.gov.enums.Role;
import com.edws.gov.repo.AddressRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Order(2)
public class PrimaryHomeBackfill implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PrimaryHomeBackfill.class);

    private final MongoTemplate mongoTemplate;
    private final AddressRepository addressRepository;

    public PrimaryHomeBackfill(MongoTemplate mongoTemplate, AddressRepository addressRepository) {
        this.mongoTemplate = mongoTemplate;
        this.addressRepository = addressRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        Query citizensWithAHome = Query.query(Criteria.where("role").is(Role.USER)
                .and("profile.address").ne(null));
        List<User> householders = mongoTemplate.find(citizensWithAHome, User.class).stream()
                .filter(User::isHouseHolder)
                .toList();

        int created = 0;
        for (User householder : householders) {
            if (!hasPrimaryHomeRecord(householder.getId())) {
                addressRepository.save(primaryHomeOf(householder));
                created++;
            }
        }
        if (created > 0) {
            log.info("Created {} primary home records for households registered earlier", created);
        }
    }

    private boolean hasPrimaryHomeRecord(String householderId) {
        Query propertiesOfHousehold = Query.query(Criteria.where("houseHolderId").is(householderId));
        return mongoTemplate.find(propertiesOfHousehold, Address.class).stream().anyMatch(Address::isPrimary);
    }

    private Address primaryHomeOf(User householder) {
        Address home = householder.getProfile().getAddress();
        Address record = new Address();
        record.setHouseHolderId(householder.getId());
        record.setGnDivision(householder.getGnDivision() == null ? home.getGnDivision() : householder.getGnDivision().getId());
        record.setHouseName(home.getHouseName());
        record.setHouseNo(home.getHouseNo());
        record.setStreetAddress1(home.getStreetAddress1());
        record.setStreetAddress2(home.getStreetAddress2());
        record.setZipCode(home.getZipCode());
        record.setCity(home.getCity());
        record.setCategory(home.getCategory());
        record.setCategoryOther(home.getCategoryOther());
        record.setProvince(home.getProvince());
        record.setDistrict(home.getDistrict());
        record.setLocation(home.getLocation());
        record.setPrimary(true);
        return record;
    }
}
