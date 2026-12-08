package com.finbank.backend.notice.explanation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 문장 검사 — 보낸 숫자만 돌아와야 통과한다. 하나라도 어긋나면 기본 문구로 바뀐다.
 * (나중에 판정 기준 — 사람만 수정 — 으로 올릴 후보)
 */
class ExplanationVerifierTest {

    /** AI에 보낸 값: 3·4회차 연체, 먼저 낼 3회차 156,200원, 모두 312,400원, 하루 76원, 52,000원 부족, 11월 11일부터 */
    private static final ExplanationPrompt PROMPT = new ExplanationPrompt(
            List.of(3, 4), 3, "156,200원", "312,400원", "76원", "52,000원", "11월 11일");

    private final ExplanationVerifier verifier = new ExplanationVerifier();

    private FallbackReason rejectReason(String text) {
        ExplanationVerifier.Verdict verdict = verifier.verify(text, PROMPT);
        assertThat(verdict.passed()).as("탈락해야 하는 문장: %s", text).isFalse();
        return verdict.reason();
    }

    @Test
    @DisplayName("보낸 금액·회차만 쓴 문장은 통과")
    void honestText_passes() {
        ExplanationVerifier.Verdict verdict = verifier.verify(
                "3회차와 4회차 납부가 밀려 있어요. 지금 312,400원을 내면 바로 정상으로 돌아가요. "
                        + "그대로 두면 연체이자가 하루 76원씩 늘어나요.", PROMPT);

        assertThat(verdict.passed()).isTrue();
        assertThat(verdict.reason()).isNull();
    }

    @Test
    @DisplayName("쉼표 없는 금액, 회차 목록(3, 4회차), 보낸 날짜도 통과")
    void plainDigitsListAndDate_pass() {
        ExplanationVerifier.Verdict verdict = verifier.verify(
                "11월 11일 납부분부터 3, 4회차가 밀려 있어요. 먼저 3회차 156200원을 내고, 모두 내려면 312400원이 필요해요. "
                        + "연결계좌에 52,000원이 모자라요.", PROMPT);

        assertThat(verdict.passed()).isTrue();
    }

    @Test
    @DisplayName("금액 한 자리만 바뀌어도 탈락 (312,400원 → 312,500원)")
    void changedAmount_isRejected() {
        assertThat(rejectReason("지금 312,500원을 내면 정상으로 돌아가요.")).isEqualTo(FallbackReason.UNKNOWN_AMOUNT);
    }

    @Test
    @DisplayName("보내지 않은 부족액은 금액이 맞아 보여도 탈락 — 부족하지 않으면 보내지 않는다")
    void amountNotSent_isRejected() {
        ExplanationPrompt noShortfall = new ExplanationPrompt(
                List.of(3, 4), 3, "156,200원", "312,400원", "76원", null, "11월 11일");

        ExplanationVerifier.Verdict verdict = verifier.verify(
                "지금 312,400원을 내면 돼요. 연결계좌에 52,000원을 더 넣으세요.", noShortfall);

        assertThat(verdict.passed()).isFalse();
        assertThat(verdict.reason()).isEqualTo(FallbackReason.UNKNOWN_AMOUNT);
    }

    @Test
    @DisplayName("연체가 아닌 회차는 탈락")
    void unknownInstallment_isRejected() {
        assertThat(rejectReason("5회차까지 밀려 있어요. 지금 312,400원을 내면 돼요.")).isEqualTo(FallbackReason.UNKNOWN_INSTALLMENT);
    }

    @Test
    @DisplayName("보내지 않은 날짜는 탈락 — 다른 날짜, 2026-11-11 같은 숫자 날짜")
    void unknownDate_isRejected() {
        assertThat(rejectReason("12월 11일부터 밀렸어요. 지금 312,400원을 내면 돼요.")).isEqualTo(FallbackReason.UNKNOWN_DATE);
        assertThat(rejectReason("2026-11-11부터 밀렸어요. 지금 312,400원을 내면 돼요.")).isEqualTo(FallbackReason.UNKNOWN_DATE);
    }

    @Test
    @DisplayName("허용한 표기를 지우고도 숫자가 남으면 탈락 (30일이면…)")
    void strayNumber_isRejected() {
        assertThat(rejectReason("지금 312,400원을 내면 돼요. 30일이 지나면 더 늘어나요.")).isEqualTo(FallbackReason.STRAY_NUMBER);
    }

    @Test
    @DisplayName("단위를 바꿔 쓰면 탈락 (31만 원)")
    void koreanUnit_isRejected() {
        assertThat(rejectReason("지금 약 31만 원을 내면 돼요. 정확히는 312,400원이에요.")).isEqualTo(FallbackReason.KOREAN_UNIT);
    }

    @Test
    @DisplayName("조문 번호를 지어내면 탈락 (제20조)")
    void lawCitation_isRejected() {
        assertThat(rejectReason("금융소비자보호법 제20조에 따라 312,400원을 내야 해요.")).isEqualTo(FallbackReason.LAW_CITATION);
    }

    @Test
    @DisplayName("정상화 금액이 빠지면 탈락 — 다른 숫자가 모두 맞아도")
    void missingNormalizeAmount_isRejected() {
        assertThat(rejectReason("3회차(156,200원)부터 차례대로 내면 돼요.")).isEqualTo(FallbackReason.MISSING_REQUIRED);
    }

    @Test
    @DisplayName("빈 문장, 300자 넘는 문장은 탈락")
    void emptyOrTooLong_isRejected() {
        assertThat(rejectReason("   ")).isEqualTo(FallbackReason.EMPTY);
        assertThat(rejectReason("가".repeat(ExplanationVerifier.MAX_LENGTH + 1))).isEqualTo(FallbackReason.TOO_LONG);
    }
}
