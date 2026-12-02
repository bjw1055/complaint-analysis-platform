package com.complaintplatform.complaint.api;

import com.complaintplatform.common.security.CurrentUserId;
import com.complaintplatform.common.web.PageResponse;
import com.complaintplatform.complaint.application.ComplaintQueryService;
import com.complaintplatform.complaint.application.ComplaintRegistrationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 민원 등록·목록·상세. 파라미터 검증(@Min 등)은 Spring MVC가 직접 하므로 클래스에 @Validated를 붙이지 않는다.
 */
@RestController
@RequestMapping("/api/complaints")
public class ComplaintController {

    private final ComplaintRegistrationService registrationService;
    private final ComplaintQueryService queryService;

    public ComplaintController(ComplaintRegistrationService registrationService,
                               ComplaintQueryService queryService) {
        this.registrationService = registrationService;
        this.queryService = queryService;
    }

    /** 등록 → 분류 → 결과 저장. 분류가 실패해도 201이며 status가 FAILED다. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ComplaintResponse register(@CurrentUserId Long userId,
                                      @Valid @RequestBody RegisterComplaintRequest request) {
        return ComplaintResponse.from(registrationService.register(userId, request.title(), request.content()));
    }

    /** 최신순 목록. category는 같은 값, keyword는 제목·내용에 들어 있는 민원을 찾는다. page는 0부터 센다. */
    @GetMapping
    public PageResponse<ComplaintSummaryResponse> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false)
            @Size(max = 100, message = "검색어는 100자 이하여야 합니다.") String keyword,
            @RequestParam(defaultValue = "0")
            @Min(value = 0, message = "page는 0 이상이어야 합니다.")
            @Max(value = 10000, message = "page는 10000 이하여야 합니다.") int page,
            @RequestParam(defaultValue = "20")
            @Min(value = 1, message = "size는 1 이상이어야 합니다.")
            @Max(value = 100, message = "size는 100 이하여야 합니다.") int size) {
        return PageResponse.from(queryService.search(category, keyword, page, size)
                .map(ComplaintSummaryResponse::from));
    }

    /** 지금까지 분류된 분야 목록 (목록 화면의 분야 필터용). */
    @GetMapping("/categories")
    public List<String> categories() {
        return queryService.categories();
    }

    @GetMapping("/{id}")
    public ComplaintResponse get(@PathVariable Long id) {
        return ComplaintResponse.from(queryService.get(id));
    }
}
