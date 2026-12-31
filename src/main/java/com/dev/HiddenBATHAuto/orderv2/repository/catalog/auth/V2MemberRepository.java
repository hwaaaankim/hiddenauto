package com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.auth.MemberRole;

public interface V2MemberRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<Member> {

    List<Member> findByCompany_IdInAndRoleAndEnabledTrueOrderByNameAsc(
            Collection<Long> companyIds,
            MemberRole role
    );

	List<Member> findByTeam_NameAndEnabledTrueOrderByNameAsc(String teamName);

	List<Member> findByTeam_NameAndEnabledTrueOrderByNameAscUsernameAsc(String teamName);

    @Query("""
        select m from Member m
        where m.company.id = :companyId and m.role = :role and m.enabled = true
        order by m.createdAt, m.id
    """)
    List<Member> findTransferRepresentative(@Param("companyId") Long companyId, @Param("role") MemberRole role,
            Pageable pageable);

    @EntityGraph(attributePaths = "company")
    @Query("""
        select m
        from Member m
        where m.role = :role
          and m.company is not null
          and (
                :keyword is null or :keyword = ''
                or lower(coalesce(m.company.companyName, '')) like lower(concat('%', :keyword, '%'))
                or lower(coalesce(m.name, '')) like lower(concat('%', :keyword, '%'))
          )
        order by m.company.companyName asc, m.createdAt asc, m.id asc
    """)
    List<Member> searchCompanyRepresentativeMembers(
            @Param("role") MemberRole role,
            @Param("keyword") String keyword,
            Pageable pageable
    );

    @Query("""
        select m
        from Member m
        where m.company.id = :companyId
          and m.role = :role
        order by m.createdAt asc, m.id asc
    """)
    List<Member> findCompanyMembersByRole(
            @Param("companyId") Long companyId,
            @Param("role") MemberRole role,
            Pageable pageable
    );

    @Query("""
        select m
        from Member m
        where m.team.id = :teamId
          and (
                :keyword is null or :keyword = ''
                or lower(coalesce(m.name, '')) like lower(concat('%', :keyword, '%'))
                or lower(coalesce(m.username, '')) like lower(concat('%', :keyword, '%'))
                or lower(coalesce(m.phone, '')) like lower(concat('%', :keyword, '%'))
          )
        order by m.name asc, m.createdAt asc, m.id asc
    """)
    List<Member> searchMembersByTeamId(
            @Param("teamId") Long teamId,
            @Param("keyword") String keyword,
            Pageable pageable
    );

    Optional<Member> findByIdAndTeam_Id(Long id, Long teamId);

    List<Member> findByTeam_NameAndTeamCategory_IdAndEnabledTrueOrderByNameAscIdAsc(
            String teamName,
            Long teamCategoryId
    );

	Optional<Member> findByUsername(String username);

	@Query("SELECT m FROM Member m WHERE m.team.name = :teamName")
	List<Member> findByTeamName(@Param("teamName") String teamName);

	List<Member> findByCompany_Id(Long companyId);
}
