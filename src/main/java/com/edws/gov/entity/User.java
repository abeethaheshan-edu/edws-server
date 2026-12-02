package com.edws.gov.entity;

import com.edws.gov.dto.auth.AuthenticatedUserResponse;
import com.edws.gov.dto.user.AddressDto;
import com.edws.gov.dto.user.UserResponseDTO;
import com.edws.gov.enums.AdministrativeScope;
import com.edws.gov.enums.Permission;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.*;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexed;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexType;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.DocumentReference;

import java.util.*;

@Document(collection = "users")
@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class User extends BaseDocument {
    private boolean isTempPassword = true;
    private boolean isHouseHolder = true;

    @JsonIgnore
    private String password;

    private String email;
    private Role role;
    private UserStatus status;
    private UserProfile profile;
    private AdminProfile adminProfile;

    private Boolean available = Boolean.TRUE;

    private Set<Permission> permissions = new HashSet<>();

    @DocumentReference(lazy = true)
    private Province province;

    @DocumentReference(lazy = true)
    private District district;

    @DocumentReference(lazy = true)
    private DsDivision dsDivision;

    @DocumentReference(lazy = true)
    private GnDivision gnDivision;

    @GeoSpatialIndexed(type = GeoSpatialIndexType.GEO_2DSPHERE)
    private GeoJsonPoint liveLocation;

    @DocumentReference(lazy = true)
    private List<Address> primaryAddress = new ArrayList<>();

    @DocumentReference(lazy = true)
    private List<Address> properties = new ArrayList<>();

    @DocumentReference(lazy = true)
    private List<User> familyMembers = new ArrayList<>();
    private List<FamilyMember> members = new ArrayList<>();

    @DocumentReference(lazy = true)
    private User registeredBy;


    /**
     * The level this account works at, in the canonical vocabulary. Roles with a fixed
     * level (every role except REVIEWER and DRAWER) ignore whatever is stored on the
     * profile, so accounts created before levels existed still resolve correctly.
     */
    public AdministrativeScope level() {
        if (this.role == null) {
            return null;
        }
        AdministrativeScope fixed = this.role.fixedScope();
        if (fixed != null) {
            return fixed;
        }
        if (this.adminProfile == null || this.adminProfile.getAdministrativeScope() == null) {
            return null;
        }
        return this.adminProfile.getAdministrativeScope().canonical();
    }

    public boolean isAvailableForWork() {
        return !Boolean.FALSE.equals(this.available);
    }

    public UserResponseDTO toUserResponseDTO() {
        AddressDto addressDto = null;
        if (this.getProfile() != null && this.getProfile().getAddress() != null) {
            Address address = this.getProfile().getAddress();

            addressDto = new AddressDto(
                    address.getHouseName(),
                    address.getHouseNo(),
                    address.getStreetAddress1(),
                    address.getStreetAddress2(),
                    address.getZipCode(),
                    address.getCity(),
                    address.getGnDivision(),
                    address.getLocation() != null ? address.getLocation().getY() : null,
                    address.getLocation() != null ? address.getLocation().getX() : null
            );
        }

        return new UserResponseDTO(
                this.getId(),
                this.getEmail(),
                this.getRole(),
                this.getStatus(),
                this.getProfile() != null ? this.getProfile().getFullName() : null,
                this.getProfile() != null ? this.getProfile().getNic() : null,
                this.getProfile() != null ? this.getProfile().getPhone() : null,
                addressDto,
                this.getGnDivision() != null ? this.getGnDivision().getId() : null,
                this.getGnDivision() != null ? this.getGnDivision().getName() : null,
                this.getRegisteredBy() != null ? this.getRegisteredBy().getId() : null,
                this.isHouseHolder,
                this.getCreatedAt(),
                this.getUpdatedAt(),
                this.level(),
                this.getAdminProfile() != null ? this.getAdminProfile().getDesignation() : null,
                this.getAdminProfile() != null ? this.getAdminProfile().getOfficeAddress() : null,
                this.getAdminProfile() != null ? this.getAdminProfile().getReportsToAdminId() : null,
                this.getProvince() != null ? this.getProvince().getId() : null,
                this.getProvince() != null ? this.getProvince().getName() : null,
                this.getDistrict() != null ? this.getDistrict().getId() : null,
                this.getDistrict() != null ? this.getDistrict().getName() : null,
                this.getDsDivision() != null ? this.getDsDivision().getId() : null,
                this.getDsDivision() != null ? this.getDsDivision().getName() : null,
                this.isAvailableForWork()
        );
    }

    public AuthenticatedUserResponse toAuthenticatedResponse() {
        AdministrativeScope administrativeScope = this.level();

        return new AuthenticatedUserResponse(
                this.getId(),
                this.getEmail(),
                this.getProfile() != null ? this.getProfile().getFullName() : null,
                this.getRole(),
                this.getStatus(),
                administrativeScope,
                this.getPermissions() != null ? this.getPermissions() : Collections.emptySet(),
                this.getGnDivision() != null ? this.getGnDivision().getId() : null,
                this.isTempPassword(),
                this.isHouseHolder(),
                this.getProvince() != null ? this.getProvince().getId() : null,
                this.getDistrict() != null ? this.getDistrict().getId() : null,
                this.getDsDivision() != null ? this.getDsDivision().getId() : null,
                this.isAvailableForWork(),
                this.getProvince() != null ? this.getProvince().getName() : null,
                this.getDistrict() != null ? this.getDistrict().getName() : null,
                this.getDsDivision() != null ? this.getDsDivision().getName() : null,
                this.getGnDivision() != null ? this.getGnDivision().getName() : null
        );
    }



}
