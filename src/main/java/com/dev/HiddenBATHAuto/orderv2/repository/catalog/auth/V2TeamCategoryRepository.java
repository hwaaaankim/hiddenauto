package com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.dev.HiddenBATHAuto.orderv2.model.auth.TeamCategory;

public interface V2TeamCategoryRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<TeamCategory> {

	Optional<TeamCategory> findByName(String name);

	@Query("SELECT tc FROM TeamCategory tc WHERE tc.team.name = :teamName")
	List<TeamCategory> findByTeamName(@Param("teamName") String teamName);

	List<TeamCategory> findByTeam_IdOrderByNameAsc(Long teamId);

	List<TeamCategory> findByTeam_IdAndNameContainingIgnoreCaseOrderByNameAsc(Long teamId, String keyword);

	Optional<TeamCategory> findByIdAndTeam_Id(Long id, Long teamId);

	Optional<TeamCategory> findFirstByTeam_IdAndNameIgnoreCase(Long teamId, String name);
}
