package com.complaintplatform.analysis.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * application.yml의 analysis.* 설정. model-service 주소는 분류와 같은 model-service.url을 쓴다.
 *
 * @param maxComplaints  분석에 쓰는 민원 수 상한 (최근 등록된 민원부터, 기본 1000, 1~2000).
 *                       model-service는 한 번에 2,000건까지 받는다.
 * @param connectTimeout model-service 연결 제한 시간 (기본 1초)
 * @param timeout        분석 호출 전체 제한 시간 (기본 30초, 최대 90초). 분류(3초)보다 오래 걸려서 따로 둔다.
 */
@ConfigurationProperties(prefix = "analysis")
public record AnalysisProperties(Integer maxComplaints, Duration connectTimeout, Duration timeout) {

    /** model-service(main.py)의 MAX_DOCUMENTS. 한 번에 받는 민원 수 상한이라 maxComplaints는 이보다 클 수 없다. */
    public static final int MODEL_SERVICE_MAX_DOCUMENTS = 2000;

    /**
     * timeout의 상한. 2분(AnalysisJobService.STALE_AFTER) 넘게 끝나지 않은 작업은 멈춘 것으로 보고 FAILED로 바꾸므로,
     * 호출 제한 시간은 그보다 넉넉히 짧아야 정상 작업이 멈춘 것으로 잘못 처리되지 않는다.
     */
    static final Duration MAX_TIMEOUT = Duration.ofSeconds(90);

    public AnalysisProperties {
        if (maxComplaints == null) {
            maxComplaints = 1000;
        }
        if (maxComplaints < 1 || maxComplaints > MODEL_SERVICE_MAX_DOCUMENTS) {
            throw new IllegalArgumentException(
                    "analysis.max-complaints는 1~" + MODEL_SERVICE_MAX_DOCUMENTS + " 사이여야 합니다: " + maxComplaints);
        }
        if (connectTimeout == null) {
            connectTimeout = Duration.ofSeconds(1);
        }
        if (timeout == null) {
            timeout = Duration.ofSeconds(30);
        }
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(MAX_TIMEOUT) > 0) {
            throw new IllegalArgumentException(
                    "analysis.timeout은 0초보다 길고 " + MAX_TIMEOUT.toSeconds() + "초 이하여야 합니다: " + timeout);
        }
    }
}
