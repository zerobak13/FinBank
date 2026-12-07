package com.finbank.backend.notice.content;

import com.finbank.backend.common.MoneyPolicy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** 안내 문구와 AI 입력에 쓰는 표기 — 화면 문구와 AI에 보내는 값이 같은 모양이어야 검사기가 대조할 수 있다 */
public final class NoticeFormat {

    private NoticeFormat() {
    }

    /** 1051150 → "1,051,150원" */
    public static String won(BigDecimal amount) {
        return String.format(Locale.KOREA, "%,d원", MoneyPolicy.toWon(amount).toBigInteger());
    }

    /** 2026-11-11 → "11월 11일" */
    public static String monthDay(LocalDate date) {
        return date.getMonthValue() + "월 " + date.getDayOfMonth() + "일";
    }

    /** [3, 4] → "3, 4" */
    public static String installments(List<Integer> installmentNos) {
        return installmentNos.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }
}
