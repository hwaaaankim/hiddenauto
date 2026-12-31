package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.repository;

import java.util.List;
import java.util.Optional;


import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.dev.HiddenBATHAuto.orderv2.model.auth.TeamCategory;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public interface V2OrderExcelTeamCategoryRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<TeamCategory> {
    List<TeamCategory> findByTeam_NameOrderByNameAsc(String teamName);
    List<TeamCategory> findByTeam_NameAndNameIgnoreCase(String teamName, String name);
    List<TeamCategory> findByTeam_IdAndNameIgnoreCase(Long teamId, String name);

    @Query(value = """
            select tc.*
            from tb_team_category tc
            join tb_team t on t.id = tc.team_id
            where t.name = :teamName
              and replace(coalesce(tc.name, ''), ' ', '') = :normalizedName
            order by tc.id asc
            """, nativeQuery = true)
    List<TeamCategory> findByTeamNameAndNameWithoutSpaces(@Param("teamName") String teamName, @Param("normalizedName") String normalizedName);

    Optional<TeamCategory> findByIdAndTeam_Name(Long id, String teamName);
}
