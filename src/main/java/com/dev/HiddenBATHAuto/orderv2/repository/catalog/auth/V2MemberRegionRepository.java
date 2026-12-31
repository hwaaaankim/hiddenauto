package com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth;

import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.dev.HiddenBATHAuto.orderv2.model.auth.MemberRegion;

public interface V2MemberRegionRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<MemberRegion> {

    /**
     * 배송담당자 자동배정용 지역 매칭.
     *
     * 매칭 우선순위는 Repository가 아니라 Service에서 처리합니다.
     *
     * 조회 대상:
     * 1) province만 등록된 담당자
     *    - 예: 경기도 전체, 서울특별시 전체
     *
     * 2) province + city 등록, district null
     *    - 예: 경기도 의정부시 전체
     *    - 예: 경기도 용인시 전체
     *
     * 3) province + district 등록 또는 province + city + district 등록
     *    - 예: 서울특별시 강남구
     *    - 예: 경기도 용인시 수지구
     */
    @Query("""
        select mr
          from MemberRegion mr
          join mr.member m
          join m.team t
         where m.enabled = true
           and t.name = :teamName
           and mr.province.id = :provinceId
           and (
                   (mr.city is null and mr.district is null)
                or (:cityId is not null
                    and mr.city is not null
                    and mr.city.id = :cityId
                    and mr.district is null)
                or (:districtId is not null
                    and mr.district is not null
                    and mr.district.id = :districtId)
           )
    """)
    List<MemberRegion> findDeliveryRegionMatches(
            @Param("teamName") String teamName,
            @Param("provinceId") Long provinceId,
            @Param("cityId") Long cityId,
            @Param("districtId") Long districtId
    );
}
