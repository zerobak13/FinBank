package com.finbank.backend.notice.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 연체 안내의 숫자 — {@link OverdueNoticeCalculator}가 만들고, 화면 카드·기본 문구·AI 입력이 모두 이 값만 쓴다.
 * 금액은 모두 원 단위다.
 *
 * @param overdueSince      가장 오래된 연체 회차의 납부기일 (연체 이력의 기산일과 같다)
 * @param installments      연체 회차, 회차 번호 오름차순 — 회차는 이 순서로만 낼 수 있다
 * @param normalizeAmount   밀린 회차를 모두 낼 때 금액 = 회차마다 (원리금 + 쌓인 연체이자)의 합
 * @param dailyIncrease     그대로 두면 하루에 더해지는 연체이자 — 가산 배치가 하루에 더하는 값과 같은 계산
 * @param firstPay          먼저 낼 회차 (가장 오래된 연체 회차)
 * @param linkedBalance     연결계좌 잔액 — 상환하면 이 계좌에서 빠진다
 * @param shortfallForFirst 먼저 낼 회차에 모자란 금액 (모자라지 않으면 0)
 * @param shortfallForAll   모두 낼 때 모자란 금액 (모자라지 않으면 0)
 */
public record OverdueFacts(Long loanId, LocalDate overdueSince, List<InstallmentDue> installments,
                           BigDecimal normalizeAmount, BigDecimal dailyIncrease, InstallmentDue firstPay,
                           BigDecimal linkedBalance, BigDecimal shortfallForFirst, BigDecimal shortfallForAll) {

    /**
     * 연체 회차 하나.
     *
     * @param amount  지금 이 회차를 내면 연결계좌에서 빠지는 금액 = 원리금 + 쌓인 연체이자 (회차 상환 API와 같다)
     * @param penalty 그중 쌓인 연체이자
     */
    public record InstallmentDue(int no, LocalDate dueDate, BigDecimal amount, BigDecimal penalty) {
    }

    /** 연체 회차 번호, 오름차순 */
    public List<Integer> installmentNos() {
        return installments.stream().map(InstallmentDue::no).toList();
    }
}
