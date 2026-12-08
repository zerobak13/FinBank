package com.finbank.backend.notice.explanation;

/**
 * AI 설명 대신 기본 문구를 보여 준 이유 — 로그와 응답에 남겨 "AI 문장이 검사에서 걸린 비율"을 셀 수 있게 한다.
 */
public enum FallbackReason {
    /** AI가 꺼져 있거나 모델 이름·키가 없다 (기본 설정) */
    AI_DISABLED,
    /** 연결 실패·응답 시간 초과 */
    AI_TIMEOUT,
    /** 요청 한도 초과 (HTTP 429) */
    AI_RATE_LIMITED,
    /** 그 밖의 오류 — 4xx·5xx, 응답 형식 이상, 안전 필터로 막힘, 생성이 끝까지 되지 않음 */
    AI_ERROR,

    // ── 검사기(ExplanationVerifier) 탈락 ──
    /** 빈 문장 */
    EMPTY,
    /** 300자 초과 */
    TOO_LONG,
    /** "제20조"처럼 조문·조항 번호를 썼다 — 근거는 화면이 사람이 쓴 파일에서 따로 보여 준다 */
    LAW_CITATION,
    /** "31만 원"처럼 단위를 바꿔 썼다 */
    KOREAN_UNIT,
    /** 보내지 않은 날짜 */
    UNKNOWN_DATE,
    /** 연체가 아닌 회차 */
    UNKNOWN_INSTALLMENT,
    /** 계산값에 없는 금액 */
    UNKNOWN_AMOUNT,
    /** 허용한 금액·회차·날짜를 지우고도 숫자가 남았다 */
    STRAY_NUMBER,
    /** 꼭 들어가야 할 정상화 금액이 없다 */
    MISSING_REQUIRED
}
