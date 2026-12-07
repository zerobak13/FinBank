package com.finbank.backend.notice.domain;

import com.finbank.backend.loan.domain.calculator.OverdueInterestCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 연체 안내 계산기 — 기존 상환·가산 배치와 같은 식인지 (DB 없음) */
class OverdueNoticeCalculatorTest {

    private static final BigDecimal RATE = new BigDecimal("0.059");
    private static final BigDecimal EXTRA = new BigDecimal("0.03");

    private final OverdueInterestCalculator interest = new OverdueInterestCalculator();
    private final OverdueNoticeCalculator calculator = new OverdueNoticeCalculator(interest);

    /** 연체 이력이 하나 열린 회차 — 연체 원리금 = 회차 원리금 (감지 배치가 이력을 열 때와 같다) */
    private static OverdueInstallmentInput overdue(int no, String dueDate, String scheduled, String penaltyAccrued) {
        return new OverdueInstallmentInput(no, LocalDate.parse(dueDate), new BigDecimal(scheduled),
                List.of(new OverdueInstallmentInput.OpenHistory(new BigDecimal(scheduled), new BigDecimal(penaltyAccrued))));
    }

    private OverdueFacts calculate(String balance, OverdueInstallmentInput... installments) {
        return calculator.calculate(12L, RATE, EXTRA, new BigDecimal(balance), List.of(installments));
    }

    @Test
    @DisplayName("회차 납부액 = 원리금 + 쌓인 연체이자(원 미만 절사), 정상화 금액은 그 합 — 회차 상환이 빼 가는 금액과 같은 식")
    void normalizeAmount_isSumOfInstallmentAndPenalty() {
        OverdueFacts f = calculate("5000000",
                overdue(3, "2026-11-11", "156200", "1180.5000"),
                overdue(4, "2026-12-11", "156200", "0"));

        assertThat(f.installments().get(0).amount()).isEqualByComparingTo("157380");
        assertThat(f.installments().get(0).penalty()).isEqualByComparingTo("1180");
        assertThat(f.installments().get(1).amount()).isEqualByComparingTo("156200");
        assertThat(f.normalizeAmount()).isEqualByComparingTo("313580");
    }

    @Test
    @DisplayName("하루 증가분 = 이력마다 연체이자 계산기(…, 1일)의 합 — 가산 배치가 하루에 더하는 값")
    void dailyIncrease_isOneDayOfEachOpenHistory() {
        OverdueFacts f = calculate("0",
                overdue(3, "2026-11-11", "156200", "0"),
                overdue(4, "2026-12-11", "156200", "0"));

        BigDecimal oneDay = interest.calculate(new BigDecimal("156200"), RATE, EXTRA, 1);
        assertThat(oneDay).isEqualByComparingTo("38");   // 156,200 × 8.9% ÷ 365 = 38.08… → 38
        assertThat(f.dailyIncrease()).isEqualByComparingTo(oneDay.add(oneDay));
    }

    @Test
    @DisplayName("연체이자율 20% 상한도 기존 계산기를 그대로 따른다 (19% + 3% → 20%)")
    void dailyIncrease_followsLegalCap() {
        OverdueFacts f = calculator.calculate(12L, new BigDecimal("0.19"), EXTRA, BigDecimal.ZERO,
                List.of(overdue(1, "2026-11-11", "156200", "0")));

        assertThat(f.dailyIncrease()).isEqualByComparingTo("85");   // 156,200 × 20% ÷ 365 = 85.58… → 85
    }

    @Test
    @DisplayName("회차 순서가 뒤섞여 들어와도 오래된 회차부터 — 먼저 낼 회차와 연체 시작일은 가장 오래된 회차")
    void ordersByInstallment_firstPayIsOldest() {
        OverdueFacts f = calculate("0",
                overdue(4, "2026-12-11", "156200", "0"),
                overdue(3, "2026-11-11", "156200", "500"));

        assertThat(f.installmentNos()).containsExactly(3, 4);
        assertThat(f.firstPay().no()).isEqualTo(3);
        assertThat(f.firstPay().amount()).isEqualByComparingTo("156700");
        assertThat(f.overdueSince()).isEqualTo(LocalDate.parse("2026-11-11"));
    }

    @Test
    @DisplayName("부족액 — 잔액이 먼저 낼 회차보다 적으면 그 차이, 딱 맞거나 많으면 0")
    void shortfall_boundaries() {
        OverdueInstallmentInput third = overdue(3, "2026-11-11", "156200", "0");
        OverdueInstallmentInput fourth = overdue(4, "2026-12-11", "156200", "0");

        OverdueFacts low = calculate("104200", third, fourth);
        assertThat(low.shortfallForFirst()).isEqualByComparingTo("52000");
        assertThat(low.shortfallForAll()).isEqualByComparingTo("208200");

        OverdueFacts exact = calculate("156200", third, fourth);
        assertThat(exact.shortfallForFirst()).isEqualByComparingTo("0");
        assertThat(exact.shortfallForAll()).isEqualByComparingTo("156200");

        OverdueFacts enough = calculate("400000", third, fourth);
        assertThat(enough.shortfallForFirst()).isEqualByComparingTo("0");
        assertThat(enough.shortfallForAll()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("열린 연체 이력이 없는 회차는 연체이자 0원, 하루 증가분에도 넣지 않는다 (배치는 열린 이력에만 더한다)")
    void installmentWithoutHistory_addsNoPenalty() {
        OverdueFacts f = calculate("0",
                new OverdueInstallmentInput(3, LocalDate.parse("2026-11-11"), new BigDecimal("156200"), List.of()));

        assertThat(f.installments().get(0).amount()).isEqualByComparingTo("156200");
        assertThat(f.dailyIncrease()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("연체 회차가 없으면 안내를 만들지 않는다")
    void noOverdue_isRejected() {
        assertThatThrownBy(() -> calculate("0"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
