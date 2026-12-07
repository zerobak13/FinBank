package com.finbank.backend.notice.dto;

import com.finbank.backend.notice.domain.OverdueFacts;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 확인할 일 — 연체 중인 대출 하나에 안내 한 장. 숫자는 서버가 계산하고, 화면은 계산하지 않고 보여 주기만 한다 */
@Schema(description = "확인할 일 — 연체 안내 한 장")
public record OverdueNoticeResponse(
        @Schema(description = "안내 종류", example = "OVERDUE") String type,
        @Schema(description = "대출 ID", example = "12") Long loanId,
        @Schema(description = "가장 오래된 연체 회차의 납부기일", example = "2026-11-11") LocalDate overdueSince,
        @Schema(description = "연체 회차 — 오래된 순, 이 순서로만 낼 수 있다") List<Installment> installments,
        @Schema(description = "밀린 회차를 모두 낼 때 금액 (원리금 + 쌓인 연체이자, 원)", example = "312400") BigDecimal normalizeAmount,
        @Schema(description = "그대로 두면 하루에 더해지는 연체이자 (원)", example = "184") BigDecimal dailyIncrease,
        @Schema(description = "먼저 낼 회차") Installment firstPay,
        @Schema(description = "연결계좌 잔액 (원)", example = "104200") BigDecimal linkedBalance,
        @Schema(description = "먼저 낼 회차에 모자란 금액 (모자라지 않으면 0)", example = "52000") BigDecimal shortfallForFirst,
        @Schema(description = "기본 안내 문구") String message,
        @Schema(description = "피하는 방법") List<String> actions,
        @Schema(description = "근거 — 약관·법령의 쉬운 요약") List<Basis> bases) {

    public static final String TYPE_OVERDUE = "OVERDUE";

    /** 연체 회차 — amount는 지금 내면 연결계좌에서 빠지는 금액(원리금 + 쌓인 연체이자) */
    public record Installment(int no, LocalDate dueDate, BigDecimal amount, BigDecimal penalty) {

        static Installment from(OverdueFacts.InstallmentDue due) {
            return new Installment(due.no(), due.dueDate(), due.amount(), due.penalty());
        }
    }

    public record Basis(String id, String source, String summary, String url) {
    }

    public static OverdueNoticeResponse of(OverdueFacts facts, String message, List<String> actions, List<Basis> bases) {
        return new OverdueNoticeResponse(
                TYPE_OVERDUE,
                facts.loanId(),
                facts.overdueSince(),
                facts.installments().stream().map(Installment::from).toList(),
                facts.normalizeAmount(),
                facts.dailyIncrease(),
                Installment.from(facts.firstPay()),
                facts.linkedBalance(),
                facts.shortfallForFirst(),
                message,
                List.copyOf(actions),
                List.copyOf(bases));
    }
}
