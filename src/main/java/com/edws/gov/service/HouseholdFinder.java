package com.edws.gov.service;

import com.edws.gov.entity.Address;
import com.edws.gov.entity.HouseholdMembers;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPolygon;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class HouseholdFinder {

    private final MongoTemplate mongoTemplate;

    public HouseholdFinder(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public List<Address> propertiesInside(GeoJsonPolygon area) {
        Query query = Query.query(Criteria.where("location").within(area)
                .and("houseHolderId").ne(null));
        return mongoTemplate.find(query, Address.class);
    }

    public List<Address> allRegisteredProperties() {
        return mongoTemplate.find(Query.query(Criteria.where("houseHolderId").ne(null)), Address.class);
    }

    public Set<String> householderIdsOf(Collection<Address> properties) {
        return properties.stream()
                .map(Address::getHouseHolderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public Map<String, Integer> householdSizes(Collection<String> householderIds) {
        if (householderIds.isEmpty()) {
            return Map.of();
        }
        Query query = Query.query(Criteria.where("id").in(householderIds));
        query.fields().include("members", "familyMembers");
        return mongoTemplate.find(query, HouseholdMembers.class).stream()
                .collect(Collectors.toMap(HouseholdMembers::getId, HouseholdMembers::size));
    }
}
