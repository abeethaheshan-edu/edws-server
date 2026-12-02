package com.edws.gov.security;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemporaryPasswordTest {

    @Test
    void sixCharactersWithLettersNumbersAndOneSymbol() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            String password = TemporaryPassword.generate();
            assertEquals(6, password.length(), password);
            assertTrue(password.chars().anyMatch(Character::isLetter), password);
            assertTrue(password.chars().anyMatch(Character::isDigit), password);
            assertEquals(1, password.chars().filter(c -> "@#$%&*!?".indexOf(c) >= 0).count(), password);
            assertTrue(password.matches("[A-Za-z2-9@#$%&*!?]{6}"), password);
            seen.add(password);
        }
        assertTrue(seen.size() > 1990);
    }
}
