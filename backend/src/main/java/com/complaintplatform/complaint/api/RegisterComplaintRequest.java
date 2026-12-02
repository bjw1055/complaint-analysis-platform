package com.complaintplatform.complaint.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterComplaintRequest(
        @NotBlank(message = "제목을 입력하세요.")
        @Size(max = 200, message = "제목은 200자 이하여야 합니다.")
        String title,

        @NotBlank(message = "내용을 입력하세요.")
        @Size(max = 5000, message = "내용은 5,000자 이하여야 합니다.")
        String content
) {
}
