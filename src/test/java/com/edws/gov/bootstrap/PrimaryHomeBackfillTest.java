package com.edws.gov.bootstrap;

import com.edws.gov.entity.Address;
import com.edws.gov.entity.User;
import com.edws.gov.entity.UserProfile;
import com.edws.gov.enums.Role;
import com.edws.gov.repo.AddressRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PrimaryHomeBackfillTest {

    private static final GeoJsonPoint MIRIGAMA_HOME = new GeoJsonPoint(80.1451976, 7.2400714);

    @Mock
    private MongoTemplate mongoTemplate;
    @Mock
    private AddressRepository addressRepository;

    @Test
    void copiesTheProfileLocationToAHomeRecordWithoutOne() {
        User householder = householderWithHomeAt(MIRIGAMA_HOME);
        Address recordWithoutLocation = primaryHomeRecord(null);
        when(mongoTemplate.find(any(Query.class), eq(User.class))).thenReturn(List.of(householder));
        when(mongoTemplate.find(any(Query.class), eq(Address.class))).thenReturn(List.of(recordWithoutLocation));

        new PrimaryHomeBackfill(mongoTemplate, addressRepository).syncPrimaryHomes();

        verify(addressRepository).save(recordWithoutLocation);
        assertThat(recordWithoutLocation.getLocation()).isEqualTo(MIRIGAMA_HOME);
    }

    @Test
    void leavesAHomeRecordWithTheSameLocationAlone() {
        User householder = householderWithHomeAt(MIRIGAMA_HOME);
        Address recordWithLocation = primaryHomeRecord(new GeoJsonPoint(80.1451976, 7.2400714));
        when(mongoTemplate.find(any(Query.class), eq(User.class))).thenReturn(List.of(householder));
        when(mongoTemplate.find(any(Query.class), eq(Address.class))).thenReturn(List.of(recordWithLocation));

        new PrimaryHomeBackfill(mongoTemplate, addressRepository).syncPrimaryHomes();

        verify(addressRepository, never()).save(any());
    }

    @Test
    void movesAHomeRecordToTheLocationShownOnTheCitizenProfile() {
        User householder = householderWithHomeAt(MIRIGAMA_HOME);
        Address recordSomewhereElse = primaryHomeRecord(new GeoJsonPoint(79.86, 6.93));
        when(mongoTemplate.find(any(Query.class), eq(User.class))).thenReturn(List.of(householder));
        when(mongoTemplate.find(any(Query.class), eq(Address.class))).thenReturn(List.of(recordSomewhereElse));

        new PrimaryHomeBackfill(mongoTemplate, addressRepository).syncPrimaryHomes();

        verify(addressRepository).save(recordSomewhereElse);
        assertThat(recordSomewhereElse.getLocation()).isEqualTo(MIRIGAMA_HOME);
    }

    @Test
    void createsAMissingHomeRecordWithTheLocation() {
        User householder = householderWithHomeAt(MIRIGAMA_HOME);
        when(mongoTemplate.find(any(Query.class), eq(User.class))).thenReturn(List.of(householder));
        when(mongoTemplate.find(any(Query.class), eq(Address.class))).thenReturn(List.of());

        new PrimaryHomeBackfill(mongoTemplate, addressRepository).syncPrimaryHomes();

        ArgumentCaptor<Address> saved = ArgumentCaptor.forClass(Address.class);
        verify(addressRepository).save(saved.capture());
        assertThat(saved.getValue().getLocation()).isEqualTo(MIRIGAMA_HOME);
        assertThat(saved.getValue().getHouseHolderId()).isEqualTo("citizen-1");
        assertThat(saved.getValue().isPrimary()).isTrue();
    }

    private static User householderWithHomeAt(GeoJsonPoint location) {
        Address home = new Address();
        home.setLocation(location);
        UserProfile profile = new UserProfile();
        profile.setAddress(home);
        User householder = new User();
        householder.setId("citizen-1");
        householder.setRole(Role.USER);
        householder.setHouseHolder(true);
        householder.setProfile(profile);
        return householder;
    }

    private static Address primaryHomeRecord(GeoJsonPoint location) {
        Address record = new Address();
        record.setHouseHolderId("citizen-1");
        record.setPrimary(true);
        record.setLocation(location);
        return record;
    }
}
