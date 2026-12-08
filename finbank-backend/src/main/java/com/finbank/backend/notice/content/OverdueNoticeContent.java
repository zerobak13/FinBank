package com.finbank.backend.notice.content;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * 연체 안내 문구 — {@code resources/notice/overdue.yml}(사람이 쓰는 파일, {@code app.notice.overdue}).
 *
 * <p>피하는 방법과 근거는 AI가 만들지 않는다. 틀리면 고객이 잘못 행동하거나 없는 규정을 믿게 되기 때문이다.
 * 문구 틀의 {중괄호} 자리에는 서버가 계산한 값이 들어간다({@link OverdueNoticeRenderer#PLACEHOLDERS}).</p>
 *
 * @param message 기본 안내 문구 — AI가 꺼졌거나 실패·검사 탈락일 때도 이 문구를 보여 준다
 */
@ConfigurationProperties(prefix = "app.notice.overdue")
public record OverdueNoticeContent(String message, List<Action> actions, List<Basis> bases) {

    /** 피하는 방법을 보여 줄 조건 — 없으면 항상 보여 준다 */
    public enum Condition {
        /** 먼저 낼 회차에 연결계좌 잔액이 모자랄 때 */
        SHORTFALL_FOR_FIRST,
        /** 연체 회차가 둘 이상일 때 */
        MULTIPLE_INSTALLMENTS
    }

    /** 피하는 방법 한 줄 */
    public record Action(Condition when, String text) {
    }

    /** 근거 — 약관·법령의 쉬운 요약(사람이 씀). url은 법령 조문처럼 링크가 있을 때만 */
    public record Basis(String id, String source, String summary, String url) {
    }
}
