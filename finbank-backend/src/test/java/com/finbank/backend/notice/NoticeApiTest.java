package com.finbank.backend.notice;

import com.finbank.backend.account.domain.Account;
import com.finbank.backend.account.repository.AccountRepository;
import com.finbank.backend.exception.BusinessException;
import com.finbank.backend.exception.ErrorCode;
import com.finbank.backend.exception.ForbiddenException;
import com.finbank.backend.exception.NotFoundException;
import com.finbank.backend.loan.domain.LoanAccount;
import com.finbank.backend.loan.domain.LoanProduct;
import com.finbank.backend.loan.domain.ProductStatus;
import com.finbank.backend.loan.domain.RepaymentSchedule;
import com.finbank.backend.loan.domain.calculator.OverdueInterestCalculator;
import com.finbank.backend.loan.dto.RepaymentResponse;
import com.finbank.backend.loan.repository.LoanProductRepository;
import com.finbank.backend.loan.repository.RepaymentScheduleRepository;
import com.finbank.backend.loan.service.LoanQueryService;
import com.finbank.backend.loan.service.LoanRepaymentService;
import com.finbank.backend.member.domain.Member;
import com.finbank.backend.member.repository.MemberRepository;
import com.finbank.backend.notice.controller.NoticeController;
import com.finbank.backend.notice.dev.DevBatchController;
import com.finbank.backend.notice.dto.ExplanationResponse;
import com.finbank.backend.notice.dto.OverdueNoticeResponse;
import com.finbank.backend.support.DatabaseCleaner;
import com.finbank.backend.support.OverdueFixture;
import com.finbank.backend.support.PastLoanFixture;
import com.finbank.backend.support.TestAccountNumbers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 확인할 일(연체 안내) — 실제 MySQL에서.
 *
 * <p>핵심은 "안내한 금액 = 실제로 빠지는 금액"이다. 안내의 정상화 금액은 스케줄 조회의 연체 회차 금액 합과,
 * 먼저 낼 회차 금액은 회차 상환이 실제로 출금하는 금액과 같아야 한다.</p>
 */
@SpringBootTest
class NoticeApiTest {

    @Autowired MemberRepository memberRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired LoanProductRepository loanProductRepository;
    @Autowired RepaymentScheduleRepository repaymentScheduleRepository;
    @Autowired PastLoanFixture pastLoanFixture;
    @Autowired OverdueFixture overdueFixture;
    @Autowired NoticeController noticeController;
    @Autowired LoanQueryService loanQueryService;
    @Autowired LoanRepaymentService loanRepaymentService;
    @Autowired OverdueInterestCalculator overdueInterestCalculator;
    @Autowired ApplicationContext context;
    @Autowired DatabaseCleaner cleaner;

    private static final String EMAIL = "notice@test.com";
    private static final BigDecimal PRINCIPAL = new BigDecimal("12000000");
    private static final BigDecimal INSTALLMENT_INTEREST = new BigDecimal("50000");   // 회차 원리금 1,050,000원

    private LoanProduct product;

    @BeforeEach
    void setUp() {
        cleaner.clean();
        product = loanProductRepository.findByStatus(ProductStatus.ON_SALE).get(0);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Member member(String email) {
        return memberRepository.saveAndFlush(new Member(email, "안내테스터", "password"));
    }

    private Account account(Member member, String balance) {
        return accountRepository.saveAndFlush(new Account(member, TestAccountNumbers.next(), new BigDecimal(balance)));
    }

    private void login(String email) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(email, null, Collections.emptyList()));
    }

    /** 12개월 대출을 70일 전에 실행 — 1·2회차는 납부기일이 지났다. 둘을 연체로 만들고 연체이자 5,000원·1,200원을 쌓아 둔다 */
    private LoanAccount overdueLoan(Member member, Account account) {
        LoanAccount loan = pastLoanFixture.executed(member, account, product, PRINCIPAL, 12,
                LocalDate.now().minusDays(70), INSTALLMENT_INTEREST);
        List<RepaymentSchedule> schedules = repaymentScheduleRepository.findByLoanAccountOrderByInstallmentNoAsc(loan);
        RepaymentSchedule first = schedules.get(0);
        RepaymentSchedule second = schedules.get(1);
        overdueFixture.markScheduleOverdue(first.getId());
        overdueFixture.markScheduleOverdue(second.getId());
        overdueFixture.markLoanOverdue(loan.getId());
        overdueFixture.openHistory(first, first.getDueDate(), new BigDecimal("5000"), LocalDate.now());
        overdueFixture.openHistory(second, second.getDueDate(), new BigDecimal("1200"), LocalDate.now());
        return loan;
    }

    @Test
    @DisplayName("연체 대출 안내 — 정상화 금액은 스케줄 조회의 연체 회차 금액 합, 하루 증가분은 가산 배치의 하루치, 부족액까지")
    void notice_amountsMatchSchedules() {
        Member member = member(EMAIL);
        LoanAccount loan = overdueLoan(member, account(member, "100000"));
        login(EMAIL);

        List<OverdueNoticeResponse> notices = noticeController.myNotices();

        assertThat(notices).hasSize(1);
        OverdueNoticeResponse notice = notices.get(0);
        assertThat(notice.loanId()).isEqualTo(loan.getId());
        assertThat(notice.installments()).extracting(OverdueNoticeResponse.Installment::no).containsExactly(1, 2);
        assertThat(notice.installments().get(0).amount()).isEqualByComparingTo("1055000");
        assertThat(notice.installments().get(1).amount()).isEqualByComparingTo("1051200");
        assertThat(notice.normalizeAmount()).isEqualByComparingTo("2106200");

        BigDecimal overdueInSchedules = loanQueryService.getSchedules(loan.getId()).stream()
                .filter(s -> "OVERDUE".equals(s.status()))
                .map(s -> s.totalAmount().add(s.penaltyAccrued()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(notice.normalizeAmount()).isEqualByComparingTo(overdueInSchedules);

        BigDecimal oneDay = overdueInterestCalculator.calculate(
                new BigDecimal("1050000"), loan.getInterestRate(), loan.getOverdueExtraRate(), 1);
        assertThat(notice.dailyIncrease()).isEqualByComparingTo(oneDay.add(oneDay));

        assertThat(notice.firstPay().no()).isEqualTo(1);
        assertThat(notice.shortfallForFirst()).isEqualByComparingTo("955000");
        assertThat(notice.message()).contains("1, 2회차", "2,106,200원").doesNotContain("{");
        assertThat(notice.actions()).hasSize(3).noneMatch(action -> action.contains("{"));
        assertThat(notice.actions().get(1)).contains("955,000원");
        assertThat(notice.bases()).extracting(OverdueNoticeResponse.Basis::id).containsExactly("TERMS-ORDER", "TERMS-PENALTY");
    }

    @Test
    @DisplayName("안내한 금액이 실제로 빠진다 — 먼저 낼 회차 금액 = 회차 상환 출금액, 다 내면 안내가 사라진다")
    void noticeAmount_equalsActualRepayment() {
        Member member = member(EMAIL);
        LoanAccount loan = overdueLoan(member, account(member, "5000000"));
        login(EMAIL);

        OverdueNoticeResponse before = noticeController.myNotices().get(0);
        assertThat(before.shortfallForFirst()).isEqualByComparingTo("0");
        RepaymentResponse first = loanRepaymentService.repay(loan.getId(), 1, UUID.randomUUID().toString());
        assertThat(first.totalPaid()).isEqualByComparingTo(before.firstPay().amount());

        OverdueNoticeResponse after = noticeController.myNotices().get(0);
        assertThat(after.installments()).extracting(OverdueNoticeResponse.Installment::no).containsExactly(2);
        assertThat(after.normalizeAmount()).isEqualByComparingTo("1051200");
        RepaymentResponse second = loanRepaymentService.repay(loan.getId(), 2, UUID.randomUUID().toString());
        assertThat(second.totalPaid()).isEqualByComparingTo(after.firstPay().amount());

        assertThat(noticeController.myNotices()).isEmpty();
    }

    @Test
    @DisplayName("쉬운 설명 — AI는 기본 꺼짐이라 기본 문구와 이유(AI_DISABLED), 문구는 안내 카드와 같다")
    void explanation_aiDisabledByDefault_returnsTemplate() {
        Member member = member(EMAIL);
        LoanAccount loan = overdueLoan(member, account(member, "100000"));
        login(EMAIL);

        ExplanationResponse explanation = noticeController.explain(loan.getId());

        assertThat(explanation.source()).isEqualTo(ExplanationResponse.SOURCE_TEMPLATE);
        assertThat(explanation.reason()).isEqualTo("AI_DISABLED");
        assertThat(explanation.message()).isEqualTo(noticeController.myNotices().get(0).message());
    }

    @Test
    @DisplayName("연체가 없으면 빈 목록, 연체 아닌 대출의 설명은 409, 남의 대출 403, 없는 대출 404")
    void ownershipAndState() {
        Member owner = member("owner@test.com");
        LoanAccount othersLoan = overdueLoan(owner, account(owner, "100000"));
        Member member = member(EMAIL);
        LoanAccount activeLoan = pastLoanFixture.executed(member, account(member, "100000"), product, PRINCIPAL, 12,
                LocalDate.now().minusDays(10), INSTALLMENT_INTEREST);
        login(EMAIL);

        assertThat(noticeController.myNotices()).isEmpty();
        assertThatThrownBy(() -> noticeController.explain(activeLoan.getId()))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_STATE);
        assertThatThrownBy(() -> noticeController.explain(othersLoan.getId())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> noticeController.explain(999_999L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    @DisplayName("데모용 배치 API는 기본 설정에서 등록되지 않는다 (app.dev.demo-enabled=false)")
    void devBatchEndpoint_isNotRegisteredByDefault() {
        assertThat(context.getBeanNamesForType(DevBatchController.class)).isEmpty();
    }
}
