package com.finbank.backend.notice.service;

import com.finbank.backend.exception.BusinessException;
import com.finbank.backend.exception.ErrorCode;
import com.finbank.backend.exception.ForbiddenException;
import com.finbank.backend.exception.NotFoundException;
import com.finbank.backend.loan.domain.LoanAccount;
import com.finbank.backend.loan.domain.LoanAccountStatus;
import com.finbank.backend.loan.domain.OverdueHistory;
import com.finbank.backend.loan.domain.RepaymentSchedule;
import com.finbank.backend.loan.domain.ScheduleStatus;
import com.finbank.backend.loan.repository.LoanAccountRepository;
import com.finbank.backend.loan.repository.OverdueHistoryRepository;
import com.finbank.backend.loan.repository.RepaymentScheduleRepository;
import com.finbank.backend.member.domain.Member;
import com.finbank.backend.member.service.CurrentMemberProvider;
import com.finbank.backend.notice.domain.OverdueFacts;
import com.finbank.backend.notice.domain.OverdueInstallmentInput;
import com.finbank.backend.notice.domain.OverdueNoticeCalculator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 연체 안내에 필요한 값을 <b>읽기만</b> 한다 — 대출·회차·연체 이력·연결계좌 잔액. 상태는 바꾸지 않는다.
 *
 * <p>기존 리포지토리의 조회 메서드만 쓰고 락도 걸지 않는다(일반 조회 = 잠그지 않는 스냅샷 읽기). 그래서 상환·배치가
 * 잡는 락과 엇갈리지 않는다. 한 트랜잭션 안에서 읽으므로 카드 한 장의 숫자는 같은 시점의 값이다.</p>
 *
 * <p>소유자 확인은 기존 대출 조회와 같다 — 없는 대출 404, 남의 대출 403.</p>
 */
@Service
@Transactional(readOnly = true)
public class NoticeQueryService {

    private final LoanAccountRepository loanAccountRepository;
    private final RepaymentScheduleRepository repaymentScheduleRepository;
    private final OverdueHistoryRepository overdueHistoryRepository;
    private final CurrentMemberProvider currentMember;
    private final OverdueNoticeCalculator calculator;

    public NoticeQueryService(LoanAccountRepository loanAccountRepository,
                              RepaymentScheduleRepository repaymentScheduleRepository,
                              OverdueHistoryRepository overdueHistoryRepository,
                              CurrentMemberProvider currentMember,
                              OverdueNoticeCalculator calculator) {
        this.loanAccountRepository = loanAccountRepository;
        this.repaymentScheduleRepository = repaymentScheduleRepository;
        this.overdueHistoryRepository = overdueHistoryRepository;
        this.currentMember = currentMember;
        this.calculator = calculator;
    }

    /** 내 대출 중 연체 중인 것마다 하나 — 오래 밀린 것부터 */
    public List<OverdueFacts> myOverdueFacts() {
        Member member = currentMember.current();
        return loanAccountRepository.findByMemberIdOrderByIdDesc(member.getId()).stream()
                .map(this::factsOf)
                .flatMap(Optional::stream)
                .sorted(Comparator.comparing(OverdueFacts::overdueSince).thenComparing(OverdueFacts::loanId))
                .toList();
    }

    /**
     * 대출 하나의 연체 안내 값.
     *
     * @throws BusinessException INVALID_STATE(409) — 연체 중인 대출이 아니다
     */
    public OverdueFacts overdueFacts(Long loanId) {
        LoanAccount loan = getOwnLoan(loanId);
        return factsOf(loan).orElseThrow(() ->
                new BusinessException(ErrorCode.INVALID_STATE, "연체 중인 대출이 아닙니다."));
    }

    /**
     * 연체 중인 대출이 아니면 빈 값 — 목록과 단건이 같은 기준을 쓴다. 대출이 OVERDUE여도 연체(OVERDUE) 회차가 없으면
     * 빈 값이다(대출 상태와 회차 상태가 어긋나 있어도 안내를 지어내지 않는다).
     */
    private Optional<OverdueFacts> factsOf(LoanAccount loan) {
        if (loan.getStatus() != LoanAccountStatus.OVERDUE) {
            return Optional.empty();
        }
        List<RepaymentSchedule> overdue = repaymentScheduleRepository.findByLoanAccountOrderByInstallmentNoAsc(loan).stream()
                .filter(schedule -> schedule.getStatus() == ScheduleStatus.OVERDUE)
                .toList();
        if (overdue.isEmpty()) {
            return Optional.empty();
        }
        Map<Long, List<OverdueHistory>> openBySchedule = overdueHistoryRepository.findByLoanAccountAndResolvedAtIsNull(loan)
                .stream()
                .collect(Collectors.groupingBy(history -> history.getSchedule().getId()));

        List<OverdueInstallmentInput> inputs = overdue.stream()
                .map(schedule -> new OverdueInstallmentInput(
                        schedule.getInstallmentNo(),
                        schedule.getDueDate(),
                        schedule.getTotalAmount(),
                        openBySchedule.getOrDefault(schedule.getId(), List.of()).stream()
                                .map(h -> new OverdueInstallmentInput.OpenHistory(h.getOverdueAmount(), h.getPenaltyAccrued()))
                                .toList()))
                .toList();

        return Optional.of(calculator.calculate(loan.getId(), loan.getInterestRate(), loan.getOverdueExtraRate(),
                loan.getLinkedAccount().getBalance(), inputs));
    }

    private LoanAccount getOwnLoan(Long loanId) {
        Member member = currentMember.current();
        LoanAccount loan = loanAccountRepository.findById(loanId)
                .orElseThrow(() -> new NotFoundException("대출을 찾을 수 없습니다: " + loanId));
        if (!loan.getMember().getId().equals(member.getId())) {
            throw new ForbiddenException("본인의 대출만 조회할 수 있습니다.");
        }
        return loan;
    }
}
