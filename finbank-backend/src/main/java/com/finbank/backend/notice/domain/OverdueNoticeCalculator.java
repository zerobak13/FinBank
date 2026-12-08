package com.finbank.backend.notice.domain;

import com.finbank.backend.common.MoneyPolicy;
import com.finbank.backend.loan.domain.calculator.OverdueInterestCalculator;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 연체 안내 계산기 (순수 자바 — DB도 AI도 모른다).
 *
 * <p><b>새 계산 규칙을 만들지 않는다.</b> 안내한 금액이 실제와 다르면 안내가 오히려 해가 되므로, 이미 돈을 움직이는
 * 코드와 같은 식을 쓴다.</p>
 * <ul>
 *   <li>회차 납부액 = 원리금 + 쌓인 연체이자(원 미만 절사) — 회차 상환({@code LoanRepaymentProcessor.repay})이
 *       연결계좌에서 빼 가는 금액과 같다</li>
 *   <li>하루 증가분 = 열린 연체 이력마다 {@link OverdueInterestCalculator#calculate}(연체 원리금, 약정금리, 가산율, 1일)의 합
 *       — 연체이자 가산 배치는 이력마다 하루치를 원 미만 절사해 더한다(연 20% 상한도 같은 계산기에 있다)</li>
 * </ul>
 */
public class OverdueNoticeCalculator {

    private final OverdueInterestCalculator overdueInterestCalculator;

    public OverdueNoticeCalculator(OverdueInterestCalculator overdueInterestCalculator) {
        this.overdueInterestCalculator = overdueInterestCalculator;
    }

    /**
     * @param overdue 연체(OVERDUE) 회차 — 하나 이상
     * @throws IllegalArgumentException 연체 회차가 없을 때
     */
    public OverdueFacts calculate(Long loanId, BigDecimal interestRate, BigDecimal overdueExtraRate,
                                  BigDecimal linkedBalance, List<OverdueInstallmentInput> overdue) {
        if (overdue == null || overdue.isEmpty()) {
            throw new IllegalArgumentException("연체 회차가 없습니다.");
        }
        List<OverdueInstallmentInput> ordered = overdue.stream()
                .sorted(Comparator.comparingInt(OverdueInstallmentInput::installmentNo))
                .toList();

        List<OverdueFacts.InstallmentDue> installments = new ArrayList<>();
        BigDecimal normalizeAmount = BigDecimal.ZERO;
        BigDecimal dailyIncrease = BigDecimal.ZERO;
        for (OverdueInstallmentInput in : ordered) {
            BigDecimal penaltyAccrued = BigDecimal.ZERO;
            for (OverdueInstallmentInput.OpenHistory history : in.openHistories()) {
                penaltyAccrued = penaltyAccrued.add(history.penaltyAccrued());
                dailyIncrease = dailyIncrease.add(overdueInterestCalculator.calculate(
                        history.overdueAmount(), interestRate, overdueExtraRate, 1));
            }
            BigDecimal penalty = MoneyPolicy.toWon(penaltyAccrued);
            BigDecimal amount = MoneyPolicy.toWon(in.scheduledAmount()).add(penalty);
            installments.add(new OverdueFacts.InstallmentDue(in.installmentNo(), in.dueDate(), amount, penalty));
            normalizeAmount = normalizeAmount.add(amount);
        }

        OverdueFacts.InstallmentDue firstPay = installments.get(0);
        BigDecimal balance = MoneyPolicy.toWon(linkedBalance);
        return new OverdueFacts(loanId, firstPay.dueDate(), List.copyOf(installments),
                normalizeAmount, dailyIncrease, firstPay, balance,
                shortfall(firstPay.amount(), balance), shortfall(normalizeAmount, balance));
    }

    private static BigDecimal shortfall(BigDecimal needed, BigDecimal balance) {
        BigDecimal gap = needed.subtract(balance);
        return gap.signum() > 0 ? gap : BigDecimal.ZERO;
    }
}
