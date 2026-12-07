package com.complaintplatform.complaint;

/**
 * 분석(analysis 모듈)에 넘기는 민원 글. Complaint 엔티티 대신 이것을 쓴다.
 * 제목과 내용은 개인정보(전화번호·주민등록번호)를 가린 뒤 저장한 값이다.
 */
public record ComplaintText(Long id, String title, String content) {
}
