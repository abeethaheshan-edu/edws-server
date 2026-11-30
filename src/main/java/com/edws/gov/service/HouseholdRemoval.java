package com.edws.gov.service;

import com.edws.gov.entity.Address;
import com.edws.gov.entity.AlertDelivery;
import com.edws.gov.entity.User;
import com.edws.gov.repo.DeviceTokenRepository;
import com.edws.gov.repo.PasswordResetTokenRepository;
import com.edws.gov.repo.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class HouseholdRemoval {

    private static final Logger log = LoggerFactory.getLogger(HouseholdRemoval.class);

    private final UserRepository userRepository;
    private final DeviceTokenRepository deviceTokenRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final MongoTemplate mongoTemplate;

    public HouseholdRemoval(UserRepository userRepository,
                            DeviceTokenRepository deviceTokenRepository,
                            PasswordResetTokenRepository resetTokenRepository,
                            MongoTemplate mongoTemplate) {
        this.userRepository = userRepository;
        this.deviceTokenRepository = deviceTokenRepository;
        this.resetTokenRepository = resetTokenRepository;
        this.mongoTemplate = mongoTemplate;
    }

    public void removeCitizenAndPersonalData(User citizen) {
        String citizenId = citizen.getId();
        unlinkFromFamily(citizen);
        mongoTemplate.remove(Query.query(Criteria.where("houseHolderId").is(citizenId)), Address.class);
        deviceTokenRepository.deleteByUserId(citizenId);
        resetTokenRepository.deleteByUserId(citizenId);
        forgetInDeliveryRecords(citizenId);
        userRepository.delete(citizen);
        log.info("Citizen {} and their personal data were removed", citizenId);
    }

    private void unlinkFromFamily(User citizen) {
        if (citizen.getFamilyMembers() == null) {
            return;
        }
        List<User> relatives = new ArrayList<>(citizen.getFamilyMembers());
        for (User relative : relatives) {
            if (relative == null || relative.getFamilyMembers() == null) {
                continue;
            }
            List<User> remaining = relative.getFamilyMembers().stream()
                    .filter(member -> member != null && !citizen.getId().equals(member.getId()))
                    .toList();
            relative.setFamilyMembers(new ArrayList<>(remaining));
            userRepository.save(relative);
        }
    }

    private void forgetInDeliveryRecords(String citizenId) {
        Update removePersonalData = new Update()
                .unset("userId")
                .unset("recipientName")
                .unset("address");
        mongoTemplate.updateMulti(Query.query(Criteria.where("userId").is(citizenId)),
                removePersonalData, AlertDelivery.class);
    }
}
