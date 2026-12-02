package com.complaintplatform.complaint.application;

import java.util.Optional;

/**
 * 민원 분야 분류. 구현은 model-service의 /predict를 호출한다 (infrastructure.ModelServiceClassifier).
 * 분류에 실패해도 민원 등록은 성공해야 하므로 예외를 던지지 않고 빈 값을 돌려준다.
 */
public interface ComplaintClassifier {

    /**
     * @return 분류 결과. model-service가 꺼져 있거나, 제한 시간을 넘기거나, 오류나 잘못된 값을 돌려주면 빈 값
     */
    Optional<Classification> classify(String title, String content);
}
