package com.complaintplatform.complaint.infrastructure;

import com.complaintplatform.complaint.application.ComplaintClassifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;

/**
 * model-service 호출 설정. 새 라이브러리 없이 Spring에 들어 있는 RestClient를 쓴다.
 * Spring Boot 4에는 RestClient.Builder 빈이 없으므로(spring-boot-restclient 모듈을 쓰지 않음) 여기서 직접 만든다.
 */
@Configuration
@EnableConfigurationProperties(ModelServiceProperties.class)
public class ModelServiceConfig {

    @Bean
    ComplaintClassifier complaintClassifier(ModelServiceProperties properties) {
        RestClient restClient = RestClient.builder()
                .baseUrl(properties.url().toString())
                .requestFactory(requestFactory(properties))
                .build();
        return new ModelServiceClassifier(restClient);
    }

    /**
     * 연결 제한 시간은 HttpClient에 걸고, 전체 제한 시간(연결·응답 헤더·본문 포함)은 setReadTimeout으로 건다.
     * HTTP/1.1로 고정한다. 기본값(HTTP/2)이면 요청마다 h2c 업그레이드를 시도해서 uvicorn이 경고 로그를 남긴다.
     */
    static ClientHttpRequestFactory requestFactory(ModelServiceProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(properties.timeout());
        return factory;
    }
}
