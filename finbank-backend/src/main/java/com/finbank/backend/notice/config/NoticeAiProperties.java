package com.finbank.backend.notice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.StringUtils;

/**
 * 연체 안내 "쉽게 설명 보기"의 AI 설정 ({@code app.notice.ai}) — 기본은 꺼짐이라 CI·로컬은 키 없이 기본 문구로 돈다.
 *
 * <p>켜 둬도 모델 이름이나 키가 비어 있으면 부르지 않는다({@link #ready()}). 키는 환경변수로만 받고
 * {@link #toString()}에서도 가린다 — 설정 객체가 로그에 찍혀도 키가 새지 않게.</p>
 *
 * @param model           Google AI Studio 콘솔에서 복사한 모델 이름 (무료 모델은 자주 바뀌고 종료된다)
 * @param timeoutMs       연결·응답 대기 한도. 넘으면 기본 문구 (생각하는 모델이라 3초는 빠듯해서 5초)
 * @param thinkingLevel   생각 단계(low 등). 비우면 보내지 않고 모델 기본값을 쓴다
 * @param maxOutputTokens 생각에 쓰는 토큰도 여기에 들어간다 — 너무 작으면 빈 답이 온다
 */
@ConfigurationProperties(prefix = "app.notice.ai")
public record NoticeAiProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("https://generativelanguage.googleapis.com") String baseUrl,
        String model,
        String apiKey,
        @DefaultValue("5000") int timeoutMs,
        @DefaultValue("low") String thinkingLevel,
        @DefaultValue("1024") int maxOutputTokens) {

    /** 켜져 있고 모델 이름과 키가 모두 있을 때만 AI를 부른다 */
    public boolean ready() {
        return enabled && StringUtils.hasText(model) && StringUtils.hasText(apiKey);
    }

    @Override
    public String toString() {
        return "NoticeAiProperties[enabled=" + enabled + ", baseUrl=" + baseUrl + ", model=" + model
                + ", apiKey=" + (StringUtils.hasText(apiKey) ? "****" : "(없음)")
                + ", timeoutMs=" + timeoutMs + ", thinkingLevel=" + thinkingLevel
                + ", maxOutputTokens=" + maxOutputTokens + "]";
    }
}
