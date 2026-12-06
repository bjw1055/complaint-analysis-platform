package com.complaintplatform.complaint.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * complaint 모듈 내부 전용. 다른 모듈은 이 저장소를 직접 쓰지 않는다.
 */
public interface ComplaintRepository extends JpaRepository<Complaint, Long> {

    /**
     * 분야(같은 값)와 검색어(제목 또는 내용에 포함)로 찾는다. null인 조건은 쓰지 않는다.
     * likePattern은 '!'를 이스케이프 문자로 쓴 LIKE 패턴이다 (ComplaintQueryService.toLikePattern).
     * ESCAPE를 직접 적어야 한다. 적지 않으면 Hibernate가 MySQL에 escape ''를 붙여 이스케이프가 꺼진다.
     */
    @Query("""
            select c from Complaint c
            where (:category is null or c.category = :category)
              and (:likePattern is null
                   or c.title like :likePattern escape '!'
                   or c.content like :likePattern escape '!')
            """)
    Page<Complaint> search(@Param("category") String category,
                           @Param("likePattern") String likePattern,
                           Pageable pageable);

    /** 지금까지 분류된 분야 이름 (가나다순). 분야 이름을 화면에 하드코딩하지 않기 위해 쓴다. */
    @Query("select distinct c.category from Complaint c where c.category is not null order by c.category")
    List<String> findCategories();

    /** 상태별 건수. 각 행은 [ComplaintStatus, Long]. 민원이 없는 상태는 행이 없다. */
    @Query("select c.status, count(c) from Complaint c group by c.status")
    List<Object[]> countByStatus();

    /** 분야별 건수. 각 행은 [String, Long]. 건수가 많은 순, 같으면 분야 이름 가나다순. */
    @Query("""
            select c.category, count(c) from Complaint c
            where c.category is not null
            group by c.category
            order by count(c) desc, c.category
            """)
    List<Object[]> countByCategory();

    /** from 이후(from 포함)에 등록된 민원 수. */
    long countByCreatedAtGreaterThanEqual(LocalDateTime from);
}
