package com.finbank.backend.notice.explanation;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.finbank.backend.notice.content.NoticeFormat;
import com.finbank.backend.notice.domain.OverdueFacts;

import java.util.List;

/**
 * AI에 보내는 값의 전부 — 계산된 숫자·날짜·회차만 있다.
 *
 * <p>이름·이메일·계좌번호·대출 번호는 넣지 않는다. 무료 등급은 보낸 내용이 제공자의 제품 개선에 쓰일 수 있어서다.
 * AI에 보낼 값을 만드는 곳은 {@link #from} 하나뿐이고, 검사기({@link ExplanationVerifier})도 여기 있는 숫자만 허용한다
 * — "AI에게 준 숫자만 돌아와야 한다".</p>
 *
 * <p>금액은 서버가 "156,200원" 모양으로 만들어 보낸다. 모델이 단위를 바꿔 쓰지 않게.</p>
 *
 * @param shortfallForFirst 먼저 낼 회차에 모자란 금액 — 모자라지 않으면 보내지 않는다(null)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExplanationPrompt(List<Integer> overdueInstallments, int firstPayInstallment, String firstPayAmount,
                                String normalizeAmount, String dailyIncrease, String shortfallForFirst,
                                String overdueSince) {

    public ExplanationPrompt {
        overdueInstallments = List.copyOf(overdueInstallments);
    }

    public static ExplanationPrompt from(OverdueFacts facts) {
        return new ExplanationPrompt(
                facts.installmentNos(),
                facts.firstPay().no(),
                NoticeFormat.won(facts.firstPay().amount()),
                NoticeFormat.won(facts.normalizeAmount()),
                NoticeFormat.won(facts.dailyIncrease()),
                facts.shortfallForFirst().signum() > 0 ? NoticeFormat.won(facts.shortfallForFirst()) : null,
                NoticeFormat.monthDay(facts.overdueSince()));
    }
}
