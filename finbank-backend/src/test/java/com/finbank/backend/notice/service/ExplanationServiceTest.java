package com.finbank.backend.notice.service;

import com.finbank.backend.notice.config.NoticeAiProperties;
import com.finbank.backend.notice.content.OverdueNoticeContent;
import com.finbank.backend.notice.content.OverdueNoticeRenderer;
import com.finbank.backend.notice.domain.OverdueFacts;
import com.finbank.backend.notice.dto.ExplanationResponse;
import com.finbank.backend.notice.explanation.ExplanationModel;
import com.finbank.backend.notice.explanation.ExplanationModelException;
import com.finbank.backend.notice.explanation.ExplanationVerifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/** 쉬운 설명 — AI가 꺼졌거나 실패·느림·한도 초과·틀린 숫자면 기본 문구와 이유. 화면은 깨지지 않는다 (가짜 모델) */
class ExplanationServiceTest {

    private static OverdueFacts.InstallmentDue due(int no, String date) {
        return new OverdueFacts.InstallmentDue(no, LocalDate.parse(date), new BigDecimal("156200"), BigDecimal.ZERO);
    }

    /** 3·4회차 연체, 모두 312,400원, 하루 76원, 3회차에 52,000원 부족 */
    private static final OverdueFacts FACTS = new OverdueFacts(12L, LocalDate.parse("2026-11-11"),
            List.of(due(3, "2026-11-11"), due(4, "2026-12-11")),
            new BigDecimal("312400"), new BigDecimal("76"), due(3, "2026-11-11"),
            new BigDecimal("104200"), new BigDecimal("52000"), new BigDecimal("208200"));

    private static final OverdueNoticeRenderer RENDERER = new OverdueNoticeRenderer(new OverdueNoticeContent(
            "{installments}회차가 연체 중이에요. 지금 {normalizeAmount}을 내면 정상으로 돌아가요.",
            List.of(new OverdueNoticeContent.Action(null, "{firstPayInstallment}회차부터 내세요.")),
            List.of(new OverdueNoticeContent.Basis("TERMS-ORDER", "FinBank 대출 약관 제3조", "오래된 회차부터 내요.", null))));

    private static final String FALLBACK = "3, 4회차가 연체 중이에요. 지금 312,400원을 내면 정상으로 돌아가요.";

    /** DB 없이 — 계산값을 바로 돌려주는 조회 서비스 */
    private static final NoticeQueryService QUERY = new NoticeQueryService(null, null, null, null, null) {
        @Override
        public OverdueFacts overdueFacts(Long loanId) {
            return FACTS;
        }
    };

    private static NoticeAiProperties ai(boolean enabled, String apiKey) {
        return new NoticeAiProperties(enabled, "https://gemini.test", "test-model", apiKey, 5000, "low", 1024);
    }

    private static ExplanationResponse explain(NoticeAiProperties properties, ExplanationModel model) {
        return new ExplanationService(QUERY, RENDERER, model, new ExplanationVerifier(), properties).explain(12L);
    }

    private static void assertFallback(ExplanationResponse response, String reason) {
        assertThat(response.source()).isEqualTo(ExplanationResponse.SOURCE_TEMPLATE);
        assertThat(response.reason()).isEqualTo(reason);
        assertThat(response.message()).isEqualTo(FALLBACK);
    }

    @Test
    @DisplayName("검사를 통과한 AI 문장은 그대로")
    void honestModel_returnsAiText() {
        ExplanationResponse response = explain(ai(true, "test-key"),
                prompt -> "3, 4회차가 밀려 있어요. 지금 312,400원을 내면 정상으로 돌아가요.");

        assertThat(response.source()).isEqualTo(ExplanationResponse.SOURCE_AI);
        assertThat(response.reason()).isNull();
        assertThat(response.message()).isEqualTo("3, 4회차가 밀려 있어요. 지금 312,400원을 내면 정상으로 돌아가요.");
    }

    @Test
    @DisplayName("AI가 금액을 틀리면 기본 문구 — 틀린 금액은 고객에게 나가지 않는다")
    void wrongAmount_fallsBack() {
        assertFallback(explain(ai(true, "test-key"), prompt -> "지금 312,500원을 내면 정상으로 돌아가요."), "UNKNOWN_AMOUNT");
    }

    @Test
    @DisplayName("꺼져 있거나 키가 없으면 AI를 부르지 않는다")
    void disabledOrNoKey_doesNotCallModel() {
        ExplanationModel mustNotBeCalled = prompt -> fail("AI를 부르면 안 된다");

        assertFallback(explain(ai(false, "test-key"), mustNotBeCalled), "AI_DISABLED");
        assertFallback(explain(ai(true, " "), mustNotBeCalled), "AI_DISABLED");
    }

    @Test
    @DisplayName("응답 대기·연결 시간 초과는 AI_TIMEOUT, 연결 거부는 AI_ERROR")
    void timeout_or_connectionFailure_fallsBack() {
        assertFallback(explain(ai(true, "test-key"), prompt -> {
            throw new RestClientException("Error while extracting response", new SocketTimeoutException("Read timed out"));
        }), "AI_TIMEOUT");
        assertFallback(explain(ai(true, "test-key"), prompt -> {
            throw new ResourceAccessException("I/O error: Connect timed out", new SocketTimeoutException("Connect timed out"));
        }), "AI_TIMEOUT");
        assertFallback(explain(ai(true, "test-key"), prompt -> {
            throw new ResourceAccessException("I/O error: Connection refused", new ConnectException("Connection refused"));
        }), "AI_ERROR");
    }

    @Test
    @DisplayName("같은 숫자로 통과한 설명은 기억한다 — 다시 눌러도 AI를 다시 부르지 않고, 탈락했거나 숫자가 바뀌면 다시 부른다")
    void passedExplanation_isRemembered() {
        AtomicReference<OverdueFacts> current = new AtomicReference<>(FACTS);
        NoticeQueryService query = new NoticeQueryService(null, null, null, null, null) {
            @Override
            public OverdueFacts overdueFacts(Long loanId) {
                return current.get();
            }
        };
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> answer = new AtomicReference<>("지금 312,500원을 내면 정상으로 돌아가요.");   // 처음엔 금액이 틀린 문장
        ExplanationService service = new ExplanationService(query, RENDERER, prompt -> {
            calls.incrementAndGet();
            return answer.get();
        }, new ExplanationVerifier(), ai(true, "test-key"));

        assertFallback(service.explain(12L), "UNKNOWN_AMOUNT");   // 탈락은 기억하지 않는다
        answer.set("3, 4회차가 밀려 있어요. 지금 312,400원을 내면 정상으로 돌아가요.");
        assertThat(service.explain(12L).source()).isEqualTo(ExplanationResponse.SOURCE_AI);
        assertThat(service.explain(12L).message()).isEqualTo("3, 4회차가 밀려 있어요. 지금 312,400원을 내면 정상으로 돌아가요.");
        assertThat(calls.get()).isEqualTo(2);   // 세 번째는 기억한 설명 — AI를 부르지 않았다

        // 하루가 지나 연체이자가 쌓이면 하루 증가분이 바뀐다 → 다른 숫자라 다시 부른다
        current.set(new OverdueFacts(12L, LocalDate.parse("2026-11-11"),
                List.of(due(3, "2026-11-11"), due(4, "2026-12-11")),
                new BigDecimal("312400"), new BigDecimal("77"), due(3, "2026-11-11"),
                new BigDecimal("104200"), new BigDecimal("52000"), new BigDecimal("208200")));
        assertThat(service.explain(12L).source()).isEqualTo(ExplanationResponse.SOURCE_AI);
        assertThat(calls.get()).isEqualTo(3);
    }

    @Test
    @DisplayName("한도 초과(429)는 AI_RATE_LIMITED, 서버 오류·응답 이상은 AI_ERROR")
    void rateLimitedOrError_fallsBack() {
        assertFallback(explain(ai(true, "test-key"), prompt -> {
            throw HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests", HttpHeaders.EMPTY, new byte[0], null);
        }), "AI_RATE_LIMITED");
        assertFallback(explain(ai(true, "test-key"), prompt -> {
            throw HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "error", HttpHeaders.EMPTY, new byte[0], null);
        }), "AI_ERROR");
        assertFallback(explain(ai(true, "test-key"), prompt -> {
            throw new ExplanationModelException("응답에 글이 없습니다.");
        }), "AI_ERROR");
    }
}
