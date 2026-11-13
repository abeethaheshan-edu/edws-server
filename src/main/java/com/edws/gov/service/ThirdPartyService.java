package com.edws.gov.service;

import com.edws.gov.dto.impact.ThirdPartyDTO;
import com.edws.gov.dto.impact.ThirdPartyRequest;
import com.edws.gov.entity.District;
import com.edws.gov.entity.ThirdParty;
import com.edws.gov.entity.User;
import com.edws.gov.enums.ThirdPartyType;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.repo.DistrictRepository;
import com.edws.gov.repo.ThirdPartyRepository;
import com.edws.gov.security.AccountChain;
import com.edws.gov.security.AccountChain.Area;
import com.edws.gov.security.SessionContext;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ThirdPartyService {

    private final ThirdPartyRepository thirdPartyRepository;
    private final DistrictRepository districtRepository;
    private final MongoTemplate mongoTemplate;
    private final SessionContext session;

    public ThirdPartyService(ThirdPartyRepository thirdPartyRepository,
                             DistrictRepository districtRepository,
                             MongoTemplate mongoTemplate,
                             SessionContext session) {
        this.thirdPartyRepository = thirdPartyRepository;
        this.districtRepository = districtRepository;
        this.mongoTemplate = mongoTemplate;
        this.session = session;
    }

    public List<ThirdPartyDTO> find(String districtId, ThirdPartyType type) {
        Query query = Query.query(Criteria.where("active").is(true)).with(Sort.by("name"));
        if (districtId != null && !districtId.isBlank()) {
            query.addCriteria(Criteria.where("districtId").is(districtId.trim()));
        }
        if (type != null) {
            query.addCriteria(Criteria.where("type").is(type));
        }
        return mongoTemplate.find(query, ThirdParty.class).stream()
                .map(party -> ThirdPartyDTO.of(party, false))
                .toList();
    }

    public ThirdPartyDTO register(ThirdPartyRequest request) {
        User officer = session.getCurrentUser();
        ThirdParty party = new ThirdParty();
        party.setRegisteredById(officer.getId());
        apply(party, request, officer);
        return ThirdPartyDTO.of(thirdPartyRepository.save(party), false);
    }

    public ThirdPartyDTO update(String thirdPartyId, ThirdPartyRequest request) {
        User officer = session.getCurrentUser();
        ThirdParty party = loadInOwnArea(thirdPartyId, officer);
        apply(party, request, officer);
        return ThirdPartyDTO.of(thirdPartyRepository.save(party), false);
    }

    public void deactivate(String thirdPartyId) {
        ThirdParty party = loadInOwnArea(thirdPartyId, session.getCurrentUser());
        party.setActive(false);
        thirdPartyRepository.save(party);
    }

    private void apply(ThirdParty party, ThirdPartyRequest request, User officer) {
        District district = districtRepository.findById(request.districtId().trim())
                .orElseThrow(() -> new ApiException(ErrorCode.AREA_NOT_FOUND, "Unknown district: " + request.districtId()));
        assertInOwnArea(officer, district.getProvinceId(), district.getId());

        party.setName(request.name().trim());
        party.setType(request.type());
        party.setContactPerson(request.contactPerson());
        party.setPhone(request.phone());
        party.setSecondaryPhone(request.secondaryPhone());
        party.setEmail(request.email() == null ? null : request.email().trim().toLowerCase());
        party.setAddress(request.address());
        party.setLocation(new GeoJsonPoint(request.longitude(), request.latitude()));
        party.setDistrictId(district.getId());
        party.setProvinceId(district.getProvinceId());
    }

    private ThirdParty loadInOwnArea(String thirdPartyId, User officer) {
        ThirdParty party = thirdPartyRepository.findById(thirdPartyId)
                .orElseThrow(() -> new ApiException(ErrorCode.PATH_NOT_FOUND, "Third party not found"));
        assertInOwnArea(officer, party.getProvinceId(), party.getDistrictId());
        return party;
    }

    private void assertInOwnArea(User officer, String provinceId, String districtId) {
        if (!AccountChain.inArea(officer, new Area(provinceId, districtId, null, null))) {
            throw new ApiException(ErrorCode.OUT_OF_ADMINISTRATIVE_SCOPE);
        }
    }
}
