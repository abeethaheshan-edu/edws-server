package com.edws.gov.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.mongodb.core.mapping.Field;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StepPerson {

    @Field("userId")
    private String id;
    private String name;
    private String email;

    public static StepPerson of(User user) {
        if (user == null) {
            return null;
        }
        String name = user.getProfile() == null ? null : user.getProfile().getFullName();
        return new StepPerson(user.getId(), name == null || name.isBlank() ? user.getEmail() : name, user.getEmail());
    }
}
