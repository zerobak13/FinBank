package com.finbank.backend.notice.explanation;

import java.math.BigInteger;
import java.time.DateTimeException;
import java.time.MonthDay;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 문장 검사 — 문장 속 금액·회차·날짜가 AI에 보낸 값({@link ExplanationPrompt})과 같은지 코드가 다시 본다.
 * 하나라도 어긋나면 그 문장은 고객에게 나가지 않고 기본 문구로 바뀐다. 금액을 틀리게 안내하는 것은 그 자체로 사고라서다.
 *
 * <p>순서: 길이 → 조문 번호 → 한글 단위 → 날짜 → 회차 → 금액 → 남은 숫자 → 필수 금액.
 * 허용한 표기를 지운 뒤에도 숫자가 남으면 탈락이다 — AI가 지어낸 숫자를 "모르는 숫자"로 한 번에 막는다.</p>
 */
public class ExplanationVerifier {

    public static final int MAX_LENGTH = 300;

    /** "제20조", "제 3 조" */
    private static final Pattern LAW_CITATION = Pattern.compile("제\\s*\\d+\\s*조");
    /** "31만 원", "3천원", "1.5억" — 숫자 바로 뒤의 한글 단위 */
    private static final Pattern KOREAN_UNIT = Pattern.compile("\\d[\\d,.]*\\s*[만천억]");
    /** "2026-11-11", "2026.11.11" — 이런 모양의 날짜는 보내지 않는다 */
    private static final Pattern NUMERIC_DATE = Pattern.compile("\\d{4}\\s*[-./]\\s*\\d{1,2}\\s*[-./]\\s*\\d{1,2}");
    /** "11월 11일" */
    private static final Pattern MONTH_DAY = Pattern.compile("(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일");
    /** "3회차", "3, 4회차", "3·4회차", "3~4회차" — 목록이면 숫자마다 본다 */
    private static final Pattern INSTALLMENTS = Pattern.compile("((?:\\d+\\s*(?:,|·|와|과|및|~|-)\\s*)*\\d+)\\s*회차");
    /** "156,200원", "156200원", "184 원" */
    private static final Pattern AMOUNT = Pattern.compile("(\\d{1,3}(?:,\\d{3})+|\\d+)\\s*원");
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    /** 검사 결과 — 통과면 reason은 null */
    public record Verdict(boolean passed, FallbackReason reason) {

        static Verdict pass() {
            return new Verdict(true, null);
        }

        static Verdict fail(FallbackReason reason) {
            return new Verdict(false, reason);
        }
    }

    public Verdict verify(String text, ExplanationPrompt prompt) {
        if (text == null || text.isBlank()) {
            return Verdict.fail(FallbackReason.EMPTY);
        }
        if (text.length() > MAX_LENGTH) {
            return Verdict.fail(FallbackReason.TOO_LONG);
        }
        if (LAW_CITATION.matcher(text).find()) {
            return Verdict.fail(FallbackReason.LAW_CITATION);
        }
        if (KOREAN_UNIT.matcher(text).find()) {
            return Verdict.fail(FallbackReason.KOREAN_UNIT);
        }
        if (NUMERIC_DATE.matcher(text).find()) {
            return Verdict.fail(FallbackReason.UNKNOWN_DATE);
        }

        // 날짜 — 보낸 날짜(가장 오래된 연체 회차의 납부기일)만
        Set<MonthDay> allowedDates = new HashSet<>();
        Matcher sent = MONTH_DAY.matcher(prompt.overdueSince());
        if (sent.find()) {
            allowedDates.add(monthDay(sent.group(1), sent.group(2)));
        }
        Matcher dates = MONTH_DAY.matcher(text);
        while (dates.find()) {
            if (!allowedDates.contains(monthDay(dates.group(1), dates.group(2)))) {
                return Verdict.fail(FallbackReason.UNKNOWN_DATE);
            }
        }
        String rest = MONTH_DAY.matcher(text).replaceAll(" ");

        // 회차 — 연체 회차만
        Set<Integer> allowedInstallments = new HashSet<>(prompt.overdueInstallments());
        Matcher installments = INSTALLMENTS.matcher(rest);
        while (installments.find()) {
            Matcher numbers = NUMBER.matcher(installments.group(1));
            while (numbers.find()) {
                if (!allowedInstallments.contains(toInt(numbers.group()))) {
                    return Verdict.fail(FallbackReason.UNKNOWN_INSTALLMENT);
                }
            }
        }
        rest = INSTALLMENTS.matcher(rest).replaceAll(" ");

        // 금액 — 보낸 금액만, 정상화 금액은 꼭 있어야 한다
        Set<BigInteger> allowedAmounts = new HashSet<>();
        allowedAmounts.add(amountOf(prompt.firstPayAmount()));
        allowedAmounts.add(amountOf(prompt.normalizeAmount()));
        allowedAmounts.add(amountOf(prompt.dailyIncrease()));
        if (prompt.shortfallForFirst() != null) {
            allowedAmounts.add(amountOf(prompt.shortfallForFirst()));
        }
        BigInteger required = amountOf(prompt.normalizeAmount());
        boolean requiredSeen = false;
        Matcher amounts = AMOUNT.matcher(rest);
        while (amounts.find()) {
            BigInteger amount = new BigInteger(amounts.group(1).replace(",", ""));
            if (!allowedAmounts.contains(amount)) {
                return Verdict.fail(FallbackReason.UNKNOWN_AMOUNT);
            }
            requiredSeen |= amount.equals(required);
        }
        rest = AMOUNT.matcher(rest).replaceAll(" ");

        if (NUMBER.matcher(rest).find()) {
            return Verdict.fail(FallbackReason.STRAY_NUMBER);
        }
        if (!requiredSeen) {
            return Verdict.fail(FallbackReason.MISSING_REQUIRED);
        }
        return Verdict.pass();
    }

    /** "1,055,000원" → 1055000 */
    private static BigInteger amountOf(String formatted) {
        return new BigInteger(formatted.replaceAll("[^0-9]", ""));
    }

    /** 잘못된 날짜(13월 40일 등)는 null — 허용 목록에 없으니 탈락 */
    private static MonthDay monthDay(String month, String day) {
        try {
            return MonthDay.of(Integer.parseInt(month), Integer.parseInt(day));
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** 너무 긴 숫자는 null — 허용 목록에 없으니 탈락 */
    private static Integer toInt(String digits) {
        return digits.length() > 9 ? null : Integer.valueOf(digits);
    }
}
