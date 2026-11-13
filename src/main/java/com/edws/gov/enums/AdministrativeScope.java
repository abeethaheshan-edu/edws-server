package com.edws.gov.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Locale;

/**
 * The level an officer works at. One vocabulary for the whole system:
 * NATIONAL, PROVINCE, DISTRICT, DIVISION (Divisional Secretariat) and GN_DIVISION.
 *
 * <p>PROVINCIAL_HEAD and GRAMA_NILADHARI are kept only so documents stored before the
 * vocabulary was unified can still be read. New data is always written in the
 * canonical form; use {@link #canonical()} when comparing.
 */
public enum AdministrativeScope {
    NATIONAL,
    PROVINCE,
    DISTRICT,
    DIVISION,
    GN_DIVISION,
    @Deprecated PROVINCIAL_HEAD,
    @Deprecated GRAMA_NILADHARI;

    public AdministrativeScope canonical() {
        return switch (this) {
            case PROVINCIAL_HEAD -> PROVINCE;
            case GRAMA_NILADHARI -> GN_DIVISION;
            default -> this;
        };
    }

    /** 0 for NATIONAL down to 4 for GN_DIVISION. A larger number is a lower level. */
    public int depth() {
        return canonical().ordinal();
    }

    /**
     * Reads a scope from a request body. Accepts the canonical names and the older
     * names the web client still sends, and always returns the canonical constant.
     */
    @JsonCreator
    public static AdministrativeScope fromJson(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String key = value.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return switch (key) {
            case "NATIONAL", "HEAD_OFFICE" -> NATIONAL;
            case "PROVINCE", "PROVINCIAL", "PROVINCIAL_HEAD" -> PROVINCE;
            case "DISTRICT", "DISTRICT_HEAD" -> DISTRICT;
            case "DIVISION", "DIVISIONAL", "DS_DIVISION", "CITY_ADMIN" -> DIVISION;
            case "GN_DIVISION", "GRAMA_NILADHARI" -> GN_DIVISION;
            default -> throw new IllegalArgumentException("Unknown administrative scope: " + value);
        };
    }
}
