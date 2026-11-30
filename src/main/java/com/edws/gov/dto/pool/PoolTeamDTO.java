package com.edws.gov.dto.pool;

import com.edws.gov.enums.AdministrativeScope;

import java.util.List;

public record PoolTeamDTO(
        AdministrativeScope level,
        String areaId,
        String areaName,
        List<PoolMemberDTO> approvers,
        List<PoolMemberDTO> reviewers,
        List<PoolMemberDTO> creators,
        List<PoolTeamDTO> teamsBelow
) {
}
