package com.complaintplatform.complaint.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

/**
 * application.yml의 model-service.* 설정.
 *
 * @param url            model-service 주소. 도커에서는 환경변수 MODEL_SERVICE_URL
 * @param connectTimeout 연결 제한 시간 (기본 1초). 꺼져 있으면 보통 바로 연결 거부가 난다.
 * @param timeout        호출 전체 제한 시간 (기본 3초). 연결, 응답 헤더, 응답 본문을 모두 포함한다.
 */
@ConfigurationProperties(prefix = "model-service")
public record ModelServiceProperties(URI url, Duration connectTimeout, Duration timeout) {

    public ModelServiceProperties {
        if (url == null) {
            url = URI.create("http://localhost:8000");
        }
        if (connectTimeout == null) {
            connectTimeout = Duration.ofSeconds(1);
        }
        if (timeout == null) {
            timeout = Duration.ofSeconds(3);
        }
    }
}
