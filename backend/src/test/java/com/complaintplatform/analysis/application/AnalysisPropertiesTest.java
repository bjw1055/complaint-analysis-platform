package com.complaintplatform.analysis.application;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalysisPropertiesTest {

    @Test
    void 값을_주지_않으면_기본값을_쓴다() {
        AnalysisProperties properties = new AnalysisProperties(null, null, null);

        assertThat(properties.maxComplaints()).isEqualTo(1000);
        assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(1));
        assertThat(properties.timeout()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void 분석_민원_수는_model_service가_한_번에_받는_2000건까지다() {
        assertThat(new AnalysisProperties(2000, null, null).maxComplaints()).isEqualTo(2000);
        assertThatThrownBy(() -> new AnalysisProperties(2001, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1~2000");
        assertThatThrownBy(() -> new AnalysisProperties(0, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 호출_제한_시간은_멈춘_작업으로_보는_2분보다_짧은_90초까지다() {
        assertThat(new AnalysisProperties(null, null, Duration.ofSeconds(90)).timeout()).isEqualTo(Duration.ofSeconds(90));
        assertThatThrownBy(() -> new AnalysisProperties(null, null, Duration.ofSeconds(91)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("90초 이하");
        assertThatThrownBy(() -> new AnalysisProperties(null, null, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
