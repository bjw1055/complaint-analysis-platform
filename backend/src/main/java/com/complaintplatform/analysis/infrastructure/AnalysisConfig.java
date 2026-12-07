package com.complaintplatform.analysis.infrastructure;

import com.complaintplatform.analysis.application.AnalysisProperties;
import com.complaintplatform.analysis.application.ComplaintAnalyzer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;

/**
 * 분석 설정.
 * <ul>
 *   <li>@EnableAsync: AnalysisRunner.run()을 별도 스레드에서 돌린다 (Spring Boot가 만드는 기본 작업 스레드 풀).</li>
 *   <li>model-service 호출: 주소는 분류와 같은 model-service.url이지만, 제한 시간은 분석용(analysis.timeout)을 따로 쓴다.
 *       RestClient를 직접 만드는 이유와 HTTP/1.1 고정은 complaint 모듈의 ModelServiceConfig와 같다.
 *       모듈끼리 내부 클래스를 나눠 쓰지 않으려고 따로 만든다.</li>
 * </ul>
 */
@Configuration
@EnableAsync
@EnableConfigurationProperties(AnalysisProperties.class)
public class AnalysisConfig {

    @Bean
    ComplaintAnalyzer complaintAnalyzer(@Value("${model-service.url:http://localhost:8000}") URI modelServiceUrl,
                                        AnalysisProperties properties, JsonMapper jsonMapper) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.timeout());
        RestClient restClient = RestClient.builder()
                .baseUrl(modelServiceUrl.toString())
                .requestFactory(requestFactory)
                .build();
        return new ModelServiceAnalyzer(restClient, jsonMapper, properties.timeout());
    }
}
