package com.edws.gov.bootstrap;

import com.edws.gov.geo.SriLankaBounds;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Order(1)
public class AddressLocationRepair implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AddressLocationRepair.class);

    private static final String ADDRESS_COLLECTION = "address";
    private static final String USERS_COLLECTION = "users";
    private static final String HOME_LOCATION = "location";
    private static final String PROFILE_HOME_LOCATION = "profile.address.location";

    private final MongoTemplate mongoTemplate;

    public AddressLocationRepair(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int homeRecordsRepaired = repairSwapped(ADDRESS_COLLECTION, HOME_LOCATION);
            int profilesRepaired = repairSwapped(USERS_COLLECTION, PROFILE_HOME_LOCATION);
            log.info("Home locations checked: swapped latitude and longitude fixed on {} home records and {} citizen profiles",
                    homeRecordsRepaired, profilesRepaired);
        } catch (DataAccessException problem) {
            log.warn("Could not check home locations: {}", problem.getMessage());
        }
    }

    int repairSwapped(String collection, String locationField) {
        Query withLocation = Query.query(Criteria.where(locationField).exists(true));
        withLocation.fields().include(locationField);

        int repaired = 0;
        for (Document stored : mongoTemplate.find(withLocation, Document.class, collection)) {
            List<Double> coordinates = coordinatesAt(stored, locationField);
            if (coordinates.size() != 2) {
                continue;
            }
            double storedLongitude = coordinates.get(0);
            double storedLatitude = coordinates.get(1);
            if (!SriLankaBounds.looksSwapped(storedLatitude, storedLongitude)) {
                continue;
            }
            Document corrected = new Document("type", "Point")
                    .append("coordinates", List.of(storedLatitude, storedLongitude));
            mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(stored.get("_id"))),
                    Update.update(locationField, corrected), collection);
            repaired++;
        }
        return repaired;
    }

    static List<Double> coordinatesAt(Document document, String locationField) {
        Object current = document;
        for (String part : (locationField + ".coordinates").split("\\.")) {
            if (!(current instanceof Document level)) {
                return List.of();
            }
            current = level.get(part);
        }
        if (!(current instanceof List<?> values)) {
            return List.of();
        }
        return values.stream()
                .filter(Number.class::isInstance)
                .map(value -> ((Number) value).doubleValue())
                .toList();
    }
}
