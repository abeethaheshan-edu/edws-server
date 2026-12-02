package com.edws.gov.bootstrap;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AddressLocationRepairTest {

    @Mock
    private MongoTemplate mongoTemplate;

    @Test
    void swapsBackAProfileLocationStoredAsLatitudeThenLongitude() {
        Document citizen = citizenWithHomeCoordinates(7.2400714, 80.1451976);
        when(mongoTemplate.find(any(Query.class), eq(Document.class), eq("users"))).thenReturn(List.of(citizen));

        int repaired = new AddressLocationRepair(mongoTemplate).repairSwapped("users", "profile.address.location");

        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate).updateFirst(any(Query.class), update.capture(), eq("users"));
        Document corrected = (Document) update.getValue().getUpdateObject().get("$set", Document.class)
                .get("profile.address.location");
        assertThat(repaired).isEqualTo(1);
        assertThat(corrected.get("coordinates")).isEqualTo(List.of(80.1451976, 7.2400714));
    }

    @Test
    void leavesACorrectLocationAlone() {
        Document citizen = citizenWithHomeCoordinates(80.1451976, 7.2400714);
        when(mongoTemplate.find(any(Query.class), eq(Document.class), eq("users"))).thenReturn(List.of(citizen));

        int repaired = new AddressLocationRepair(mongoTemplate).repairSwapped("users", "profile.address.location");

        assertThat(repaired).isZero();
        verify(mongoTemplate, never()).updateFirst(any(Query.class), any(Update.class), eq("users"));
    }

    private static Document citizenWithHomeCoordinates(double first, double second) {
        Document location = new Document("type", "Point").append("coordinates", List.of(first, second));
        return new Document("_id", "citizen-1")
                .append("profile", new Document("address", new Document("location", location)));
    }
}
