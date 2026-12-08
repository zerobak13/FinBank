package com.finbank.backend.notice.content;

import com.finbank.backend.notice.domain.OverdueFacts;
import com.finbank.backend.notice.dto.OverdueNoticeResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 사람이 쓴 문구 틀에 계산값 넣기 — 조건에 맞는 피하는 방법만, 문구 파일이 틀리면 서버가 뜰 때 실패 */
class OverdueNoticeRendererTest {

    private static final OverdueNoticeContent CONTENT = new OverdueNoticeContent(
            "{installments}회차가 연체 중이에요({overdueSince} 납부분부터). 지금 {normalizeAmount}을 내면 정상으로 돌아가고, "
                    + "그대로 두면 연체이자가 하루 {dailyIncrease}씩 늘어나요.",
            List.of(
                    new OverdueNoticeContent.Action(null, "{firstPayInstallment}회차({firstPayAmount})를 먼저 납부하세요."),
                    new OverdueNoticeContent.Action(OverdueNoticeContent.Condition.SHORTFALL_FOR_FIRST,
                            "연결계좌에 {shortfallForFirst} 이상 입금해야 {firstPayInstallment}회차를 낼 수 있어요."),
                    new OverdueNoticeContent.Action(OverdueNoticeContent.Condition.MULTIPLE_INSTALLMENTS,
                            "밀린 회차를 모두 내면({normalizeAmount}) 연체이자가 더 늘지 않아요.")),
            List.of(new OverdueNoticeContent.Basis("TERMS-ORDER", "FinBank 대출 약관 제3조", "오래된 회차부터 내요.", null)));

    private static OverdueFacts.InstallmentDue due(int no, String date, String amount) {
        return new OverdueFacts.InstallmentDue(no, LocalDate.parse(date), new BigDecimal(amount), BigDecimal.ZERO);
    }

    /** 3·4회차 연체, 연결계좌 104,200원 → 3회차에 52,000원 부족 */
    private static final OverdueFacts TWO_WITH_SHORTFALL = new OverdueFacts(12L, LocalDate.parse("2026-11-11"),
            List.of(due(3, "2026-11-11", "156200"), due(4, "2026-12-11", "156200")),
            new BigDecimal("312400"), new BigDecimal("76"), due(3, "2026-11-11", "156200"),
            new BigDecimal("104200"), new BigDecimal("52000"), new BigDecimal("208200"));

    /** 3회차만 연체, 잔액 충분 */
    private static final OverdueFacts ONE_ENOUGH = new OverdueFacts(12L, LocalDate.parse("2026-11-11"),
            List.of(due(3, "2026-11-11", "156200")),
            new BigDecimal("156200"), new BigDecimal("38"), due(3, "2026-11-11", "156200"),
            new BigDecimal("500000"), BigDecimal.ZERO, BigDecimal.ZERO);

    private final OverdueNoticeRenderer renderer = new OverdueNoticeRenderer(CONTENT);

    @Test
    @DisplayName("기본 문구와 피하는 방법에 계산값이 들어간다 — 부족·여러 회차 조건이 맞으면 해당 줄까지")
    void render_fillsValuesAndConditionalActions() {
        OverdueNoticeResponse notice = renderer.render(TWO_WITH_SHORTFALL);

        assertThat(notice.message()).isEqualTo("3, 4회차가 연체 중이에요(11월 11일 납부분부터). 지금 312,400원을 내면 "
                + "정상으로 돌아가고, 그대로 두면 연체이자가 하루 76원씩 늘어나요.");
        assertThat(notice.actions()).containsExactly(
                "3회차(156,200원)를 먼저 납부하세요.",
                "연결계좌에 52,000원 이상 입금해야 3회차를 낼 수 있어요.",
                "밀린 회차를 모두 내면(312,400원) 연체이자가 더 늘지 않아요.");
        assertThat(notice.type()).isEqualTo(OverdueNoticeResponse.TYPE_OVERDUE);
        assertThat(notice.loanId()).isEqualTo(12L);
        assertThat(notice.bases()).extracting(OverdueNoticeResponse.Basis::id).containsExactly("TERMS-ORDER");
    }

    @Test
    @DisplayName("한 회차만 밀렸고 잔액이 충분하면 조건 없는 줄만")
    void render_skipsActionsWhoseConditionDoesNotHold() {
        assertThat(renderer.render(ONE_ENOUGH).actions()).containsExactly("3회차(156,200원)를 먼저 납부하세요.");
    }

    @Test
    @DisplayName("모르는 자리 이름({normalAmount} 오타)이 있으면 서버가 뜰 때 실패")
    void unknownPlaceholder_failsFast() {
        OverdueNoticeContent typo = new OverdueNoticeContent("{normalAmount}을 내세요.", CONTENT.actions(), CONTENT.bases());

        assertThatThrownBy(() -> new OverdueNoticeRenderer(typo))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("{normalAmount}");
    }

    @Test
    @DisplayName("피하는 방법이 없거나 근거 ID가 겹치면 서버가 뜰 때 실패")
    void emptyActionsOrDuplicateBases_failFast() {
        OverdueNoticeContent noActions = new OverdueNoticeContent(CONTENT.message(), List.of(), CONTENT.bases());
        OverdueNoticeContent duplicated = new OverdueNoticeContent(CONTENT.message(), CONTENT.actions(),
                List.of(CONTENT.bases().get(0), CONTENT.bases().get(0)));

        assertThatThrownBy(() -> new OverdueNoticeRenderer(noActions)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new OverdueNoticeRenderer(duplicated))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TERMS-ORDER");
    }
}
