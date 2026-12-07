package com.finbank.backend.notice.service;

import com.finbank.backend.notice.config.NoticeAiProperties;
import com.finbank.backend.notice.content.OverdueNoticeRenderer;
import com.finbank.backend.notice.domain.OverdueFacts;
import com.finbank.backend.notice.dto.ExplanationResponse;
import com.finbank.backend.notice.explanation.ExplanationModel;
import com.finbank.backend.notice.explanation.ExplanationPrompt;
import com.finbank.backend.notice.explanation.ExplanationVerifier;
import com.finbank.backend.notice.explanation.FallbackReason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.SocketTimeoutException;

/**
 * "쉽게 설명 보기" — 계산 → AI → 검사 → 실패하면 기본 문구.
 *
 * <p><b>트랜잭션이 없다(의도적).</b> 숫자는 읽기 전용 트랜잭션({@link NoticeQueryService})에서 확정되고 그 트랜잭션은
 * AI를 부르기 전에 끝난다. AI가 느려도 DB 연결을 붙잡지 않는다. 화면이 보낸 숫자는 받지 않고 서버가 다시 계산한다.</p>
 *
 * <p>어떤 실패든 화면은 깨지지 않는다 — 꺼짐·시간 초과·한도 초과·오류·검사 탈락이면 기본 문구와 이유를 돌려준다.
 * 로그에는 결과와 이유, 걸린 시간만 남긴다(AI에 보낸 값·받은 문장·키는 남기지 않는다).</p>
 */
@Service
public class ExplanationService {

    private static final Logger log = LoggerFactory.getLogger(ExplanationService.class);

    private final NoticeQueryService noticeQueryService;
    private final OverdueNoticeRenderer renderer;
    private final ExplanationModel model;
    private final ExplanationVerifier verifier;
    private final NoticeAiProperties properties;

    public ExplanationService(NoticeQueryService noticeQueryService, OverdueNoticeRenderer renderer,
                              ExplanationModel model, ExplanationVerifier verifier, NoticeAiProperties properties) {
        this.noticeQueryService = noticeQueryService;
        this.renderer = renderer;
        this.model = model;
        this.verifier = verifier;
        this.properties = properties;
    }

    public ExplanationResponse explain(Long loanId) {
        OverdueFacts facts = noticeQueryService.overdueFacts(loanId);   // 소유자 확인·계산 — 트랜잭션은 여기서 끝난다
        String fallback = renderer.message(facts);
        if (!properties.ready()) {
            return ExplanationResponse.template(fallback, FallbackReason.AI_DISABLED);
        }

        long started = System.nanoTime();
        ExplanationResponse result = ask(ExplanationPrompt.from(facts), fallback);
        log.info("[연체 안내 설명] source={} reason={} {}ms", result.source(),
                result.reason() == null ? "-" : result.reason(), (System.nanoTime() - started) / 1_000_000);
        return result;
    }

    private ExplanationResponse ask(ExplanationPrompt prompt, String fallback) {
        try {
            String text = model.explain(prompt);
            ExplanationVerifier.Verdict verdict = verifier.verify(text, prompt);
            return verdict.passed()
                    ? ExplanationResponse.ai(text.strip())
                    : ExplanationResponse.template(fallback, verdict.reason());
        } catch (RestClientResponseException e) {   // 4xx·5xx
            int status = e.getStatusCode().value();
            if (status == 429) {
                return ExplanationResponse.template(fallback, FallbackReason.AI_RATE_LIMITED);
            }
            log.warn("[연체 안내 설명] AI가 오류로 응답함: HTTP {}", status);   // 400 모델 이름, 403 키 문제 등 — 본문은 남기지 않는다
            return ExplanationResponse.template(fallback, FallbackReason.AI_ERROR);
        } catch (RestClientException e) {
            // 시간 초과는 원인에 SocketTimeoutException이 있다 — 연결 시간 초과는 ResourceAccessException에, 응답 대기
            // 시간 초과는 응답을 읽다가 난 RestClientException에 감싸여 온다(HttpURLConnection은 상태 줄을 늦게 읽는다)
            if (causedBy(e, SocketTimeoutException.class)) {
                return ExplanationResponse.template(fallback, FallbackReason.AI_TIMEOUT);
            }
            log.warn("[연체 안내 설명] AI 호출 실패: {}", e.getClass().getSimpleName());   // 연결 거부·주소 오류·응답 읽기 실패 등
            return ExplanationResponse.template(fallback, FallbackReason.AI_ERROR);
        } catch (RuntimeException e) {
            log.warn("[연체 안내 설명] AI 응답을 쓸 수 없음: {}", e.getClass().getSimpleName());
            return ExplanationResponse.template(fallback, FallbackReason.AI_ERROR);
        }
    }

    private static boolean causedBy(Throwable e, Class<? extends Throwable> type) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }
}
