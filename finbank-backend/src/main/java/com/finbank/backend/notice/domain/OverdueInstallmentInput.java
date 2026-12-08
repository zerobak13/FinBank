package com.finbank.backend.notice.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 계산기 입력 — 연체(OVERDUE) 회차 하나와 그 회차의 열린 연체 이력.
 *
 * @param scheduledAmount 회차 원리금 ({@code RepaymentSchedule.totalAmount})
 * @param openHistories   해소되지 않은 연체 이력 (보통 하나). 연체이자는 이력에 쌓이고, 가산 배치는 이력마다 하루치를 더한다
 */
public record OverdueInstallmentInput(int installmentNo, LocalDate dueDate, BigDecimal scheduledAmount,
                                      List<OpenHistory> openHistories) {

    public OverdueInstallmentInput {
        openHistories = (openHistories == null) ? List.of() : List.copyOf(openHistories);
    }

    /**
     * 연체 이력 하나.
     *
     * @param overdueAmount  연체 원리금 — 가산 배치가 연체이자를 매기는 기준
     * @param penaltyAccrued 지금까지 쌓인 연체이자
     */
    public record OpenHistory(BigDecimal overdueAmount, BigDecimal penaltyAccrued) {
    }
}
