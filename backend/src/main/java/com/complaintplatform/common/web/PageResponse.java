package com.complaintplatform.common.web;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * 목록 API의 공통 응답 형식. page는 0부터 센다.
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}
