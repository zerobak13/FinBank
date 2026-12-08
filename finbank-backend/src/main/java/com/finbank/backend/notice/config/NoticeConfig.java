package com.finbank.backend.notice.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finbank.backend.loan.domain.calculator.OverdueInterestCalculator;
import com.finbank.backend.notice.content.OverdueNoticeContent;
import com.finbank.backend.notice.domain.OverdueNoticeCalculator;
import com.finbank.backend.notice.explanation.ExplanationModel;
import com.finbank.backend.notice.explanation.ExplanationVerifier;
import com.finbank.backend.notice.explanation.GeminiExplanationModel;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 연체 안내(확인할 일) 모듈 설정.
 *
 * <p>계산은 기존 연체이자 계산기 빈({@link OverdueInterestCalculator})을 그대로 쓴다. AI 호출은 Spring에 이미 들어 있는
 * {@link RestClient}로 한다 — 새 라이브러리가 없어 build.gradle(판정 기준)을 건드리지 않는다.</p>
 */
@Configuration
@EnableConfigurationProperties({NoticeAiProperties.class, OverdueNoticeContent.class})
public class NoticeConfig {

    @Bean
    public OverdueNoticeCalculator overdueNoticeCalculator(OverdueInterestCalculator overdueInterestCalculator) {
        return new OverdueNoticeCalculator(overdueInterestCalculator);
    }

    @Bean
    public ExplanationVerifier explanationVerifier() {
        return new ExplanationVerifier();
    }

    /** Gemini 호출 — 연결·응답 모두 timeoutMs 안에 끝나야 한다. 꺼져 있어도 빈은 만들고, 부를지는 서비스가 정한다 */
    @Bean
    public ExplanationModel explanationModel(NoticeAiProperties properties, ObjectMapper objectMapper) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.timeoutMs());
        requestFactory.setReadTimeout(properties.timeoutMs());
        RestClient restClient = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(requestFactory)
                .build();
        return new GeminiExplanationModel(restClient, properties, objectMapper);
    }
}
