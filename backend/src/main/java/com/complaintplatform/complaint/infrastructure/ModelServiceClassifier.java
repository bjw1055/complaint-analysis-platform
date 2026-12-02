package com.complaintplatform.complaint.infrastructure;

import com.complaintplatform.complaint.application.Classification;
import com.complaintplatform.complaint.application.ComplaintClassifier;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * model-service의 POST /predict로 민원을 분류한다 (요청·응답 형식은 docs/design/API_SPEC.md).
 * 어떤 이유로 실패하든 예외를 밖으로 던지지 않고 빈 값을 돌려준다. 그래야 민원 등록이 실패하지 않는다.
 *
 * <p>로그에는 실패 종류와 상태 코드만 남긴다. 예외 메시지에는 응답 본문이 들어갈 수 있고,
 * model-service의 422 응답은 요청(민원 내용)을 그대로 담고 있기 때문이다.
 */
public class ModelServiceClassifier implements ComplaintClassifier {

    private static final Logger log = LoggerFactory.getLogger(ModelServiceClassifier.class);

    /** complaints 테이블 컬럼 크기: category VARCHAR(50), model_version VARCHAR(30), confidence DECIMAL(5,4) */
    private static final int MAX_CATEGORY_LENGTH = 50;
    private static final int MAX_MODEL_VERSION_LENGTH = 30;
    private static final int CONFIDENCE_SCALE = 4;

    private final RestClient restClient;

    public ModelServiceClassifier(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public Optional<Classification> classify(String title, String content) {
        PredictResponse response;
        try {
            response = restClient.post()
                    .uri("/predict")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new PredictRequest(title, content))
                    .retrieve()
                    .body(PredictResponse.class);
        } catch (RestClientResponseException e) {
            log.warn("model-service 분류 실패: HTTP {}", e.getStatusCode().value());
            return Optional.empty();
        } catch (RuntimeException e) {
            // 연결 거부, 제한 시간 초과, 응답 형식 오류 등
            Throwable cause = e.getCause();
            log.warn("model-service 분류 실패: {}{}", e.getClass().getSimpleName(),
                    cause != null ? " (" + cause.getClass().getSimpleName() + ")" : "");
            return Optional.empty();
        }
        return toClassification(response);
    }

    /** 응답이 비었거나 DB에 넣을 수 없는 값이면 분류 실패로 본다. 확신도는 소수 넷째 자리로 맞춘다. */
    private static Optional<Classification> toClassification(PredictResponse response) {
        if (response == null
                || !StringUtils.hasText(response.category())
                || response.category().length() > MAX_CATEGORY_LENGTH
                || !StringUtils.hasText(response.modelVersion())
                || response.modelVersion().length() > MAX_MODEL_VERSION_LENGTH
                || response.confidence() == null
                || response.confidence().compareTo(BigDecimal.ZERO) < 0
                || response.confidence().compareTo(BigDecimal.ONE) > 0) {
            log.warn("model-service 분류 실패: 응답이 비었거나 값이 올바르지 않음");
            return Optional.empty();
        }
        return Optional.of(new Classification(
                response.category(),
                response.confidence().setScale(CONFIDENCE_SCALE, RoundingMode.HALF_UP),
                response.modelVersion()));
    }

    /** POST /predict 요청 */
    record PredictRequest(String title, String content) {
    }

    /** POST /predict 응답 */
    record PredictResponse(String category, BigDecimal confidence,
                           @JsonProperty("model_version") String modelVersion) {
    }
}
