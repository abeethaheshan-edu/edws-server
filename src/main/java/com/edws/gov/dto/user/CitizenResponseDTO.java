package com.edws.gov.dto.user;

import com.edws.gov.entity.Address;
import com.edws.gov.entity.FamilyMember;
import com.edws.gov.entity.User;
import com.edws.gov.enums.UserStatus;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record CitizenResponseDTO(
        String id,
        String email,
        UserStatus status,
        boolean signedIn,
        String fullName,
        String nic,
        String phone,
        String secondaryPhone,
        AddressDto address,
        List<AddressDto> properties,
        List<CitizenMemberDTO> members,
        int memberCount,
        int propertyCount,
        String gnDivisionId,
        String gnDivisionName,
        String districtName,
        String provinceName,
        Instant createdAt,
        Instant updatedAt
) {

    public static CitizenResponseDTO of(User user) {
        var profile = user.getProfile();
        List<AddressDto> properties = user.getProperties() == null ? List.of()
                : user.getProperties().stream().filter(Objects::nonNull).map(p -> address(p, false)).toList();
        List<CitizenMemberDTO> members = user.getMembers() == null ? List.of()
                : user.getMembers().stream().filter(Objects::nonNull).map(CitizenResponseDTO::member).toList();
        int linkedMembers = user.getFamilyMembers() == null ? 0 : user.getFamilyMembers().size();
        Address home = profile == null ? null : profile.getAddress();

        return new CitizenResponseDTO(
                user.getId(),
                user.getEmail(),
                user.getStatus(),
                !user.isTempPassword(),
                profile == null ? null : profile.getFullName(),
                profile == null ? null : profile.getNic(),
                profile == null ? null : profile.getPhone(),
                profile == null ? null : profile.getSecondaryPhone(),
                home == null ? null : address(home, true),
                properties,
                members,
                members.size() + linkedMembers,
                (home == null ? 0 : 1) + properties.size(),
                user.getGnDivision() == null ? null : user.getGnDivision().getId(),
                user.getGnDivision() == null ? null : user.getGnDivision().getName(),
                user.getDistrict() == null ? null : user.getDistrict().getName(),
                user.getProvince() == null ? null : user.getProvince().getName(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }

    private static AddressDto address(Address address, boolean primary) {
        return new AddressDto(
                address.getHouseName(),
                address.getHouseNo(),
                address.getStreetAddress1(),
                address.getStreetAddress2(),
                address.getZipCode(),
                address.getCity(),
                address.getGnDivision(),
                address.getLocation() == null ? null : address.getLocation().getY(),
                address.getLocation() == null ? null : address.getLocation().getX(),
                address.getCategory(),
                address.getCategoryOther(),
                address.getProvince(),
                address.getDistrict(),
                primary
        );
    }

    private static CitizenMemberDTO member(FamilyMember member) {
        return new CitizenMemberDTO(member.getName(), member.getNic(), member.getPhone(), member.getEmail());
    }
}
