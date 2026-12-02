package com.edws.gov.bootstrap;

import com.edws.gov.entity.Address;
import com.edws.gov.entity.User;
import com.edws.gov.enums.Role;
import com.edws.gov.geo.SriLankaBounds;
import com.edws.gov.repo.AddressRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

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
        try {
            syncPrimaryHomes();
        } catch (DataAccessException problem) {
            log.warn("Could not check citizen home records: {}", problem.getMessage());
        }
    }

    void syncPrimaryHomes() {
        Query citizensWithAHome = Query.query(Criteria.where("role").is(Role.USER)
                .and("profile.address").ne(null));
        List<User> householders = mongoTemplate.find(citizensWithAHome, User.class).stream()
                .filter(User::isHouseHolder)
                .toList();

        int created = 0;
        int locationsCopied = 0;
        int homesWithoutLocation = 0;
        for (User householder : householders) {
            Address profileHome = householder.getProfile().getAddress();
            Optional<Address> primaryHome = primaryHomeRecordOf(householder.getId());
            if (primaryHome.isEmpty()) {
                addressRepository.save(primaryHomeOf(householder));
                created++;
            } else if (hasLocationInSriLanka(profileHome) && !sameLocation(profileHome, primaryHome.get())) {
                primaryHome.get().setLocation(profileHome.getLocation());
                addressRepository.save(primaryHome.get());
                locationsCopied++;
            }
            if (profileHome.getLocation() == null && primaryHome.map(Address::getLocation).isEmpty()) {
                homesWithoutLocation++;
            }
        }
        log.info("Citizen homes checked: {} householders, {} home records created, {} locations copied, "
                        + "{} homes without a map location (not counted inside alert areas)",
                householders.size(), created, locationsCopied, homesWithoutLocation);
    }

    private static boolean sameLocation(Address first, Address second) {
        return first.getLocation() != null && first.getLocation().equals(second.getLocation());
    }

    private static boolean hasLocationInSriLanka(Address home) {
        return home.getLocation() != null
                && SriLankaBounds.contains(home.getLocation().getY(), home.getLocation().getX());
    }

    private Optional<Address> primaryHomeRecordOf(String householderId) {
        Query propertiesOfHousehold = Query.query(Criteria.where("houseHolderId").is(householderId));
        return mongoTemplate.find(propertiesOfHousehold, Address.class).stream()
                .filter(Address::isPrimary)
                .findFirst();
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
