package com.edws.gov.bootstrap;

import com.edws.gov.entity.Address;
import com.edws.gov.geo.SriLankaBounds;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Order(3)
public class AddressLocationRepair implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AddressLocationRepair.class);

    private final MongoTemplate mongoTemplate;

    public AddressLocationRepair(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int repaired = repairSwappedLocations();
            if (repaired > 0) {
                log.warn("Swapped latitude and longitude back on {} address locations", repaired);
            }
        } catch (DataAccessException problem) {
            log.warn("Could not check address locations: {}", problem.getMessage());
        }
    }

    int repairSwappedLocations() {
        Query swapped = Query.query(Criteria.where("location.coordinates.0")
                .gte(SriLankaBounds.MIN_LATITUDE).lte(SriLankaBounds.MAX_LATITUDE)
                .and("location.coordinates.1")
                .gte(SriLankaBounds.MIN_LONGITUDE).lte(SriLankaBounds.MAX_LONGITUDE));
        List<Address> addresses = mongoTemplate.find(swapped, Address.class);

        int repaired = 0;
        for (Address address : addresses) {
            GeoJsonPoint stored = address.getLocation();
            if (stored == null || !SriLankaBounds.looksSwapped(stored.getY(), stored.getX())) {
                continue;
            }
            GeoJsonPoint corrected = new GeoJsonPoint(stored.getY(), stored.getX());
            mongoTemplate.updateFirst(Query.query(Criteria.where("id").is(address.getId())),
                    Update.update("location", corrected), Address.class);
            repaired++;
        }
        return repaired;
    }
}
