package com.edws.gov.entity;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

@Document(collection = "users")
@Getter
@Setter
public class HouseholdMembers {

    private static final int HEAD_OF_HOUSEHOLD = 1;

    @Id
    private String id;

    private List<FamilyMember> members = new ArrayList<>();
    private List<Object> familyMembers = new ArrayList<>();

    public int size() {
        int listedMembers = members == null ? 0 : members.size();
        int membersWithAccounts = familyMembers == null ? 0 : familyMembers.size();
        return HEAD_OF_HOUSEHOLD + listedMembers + membersWithAccounts;
    }
}
