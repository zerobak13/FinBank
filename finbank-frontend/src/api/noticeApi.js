import { client } from "./client.js";

/**
 * 확인할 일(연체 안내) API — 돈이 움직이지 않는 요청이라 멱등키가 없다.
 * 숫자는 모두 서버가 계산해서 내려 준다. 화면은 계산하지 않고 보여 주기만 한다.
 */
export const noticeApi = {
    /** 연체 중인 내 대출마다 안내 한 장 (없으면 빈 배열) */
    list: () => client("/api/notices"),
    /** 쉬운 설명 — 서버가 숫자를 다시 계산해 AI에 보내고, 금액 검사를 통과한 문장만 돌려준다(아니면 기본 문구) */
    explain: (loanId) => client(`/api/notices/overdue/${loanId}/explanation`, { method: "POST" }),
};

/** 메뉴 배지 — 0건이면 표시하지 않고, 10건 이상은 9+ */
export const badgeText = (count) => (!count ? null : count > 9 ? "9+" : String(count));

const FALLBACK_REASON = {
    AI_DISABLED: "AI 꺼짐",
    AI_TIMEOUT: "AI 응답 지연",
    AI_RATE_LIMITED: "AI 요청 한도 초과",
    AI_ERROR: "AI 응답 오류",
    // AI 문장이 숫자 검사에서 탈락한 이유 (서버 ExplanationVerifier)
    UNKNOWN_AMOUNT: "AI 문장의 금액이 계산과 다름",
    KOREAN_UNIT: "AI가 금액 단위를 바꿈",
    MISSING_REQUIRED: "AI 문장에 정상화 금액이 없음",
    UNKNOWN_INSTALLMENT: "AI 문장의 회차가 다름",
    UNKNOWN_DATE: "AI 문장의 날짜가 다름",
    STRAY_NUMBER: "AI 문장에 모르는 숫자가 있음",
    LAW_CITATION: "AI가 조문 번호를 씀",
    TOO_LONG: "AI 문장이 너무 김",
    EMPTY: "AI 문장이 비어 있음",
};

/** 설명 출처 표시 — AI 문장이 숫자 검사(금액·회차·날짜)를 통과했는지, 아니면 왜 기본 안내로 바뀌었는지 */
export const explanationLabel = (result) => {
    if (result?.source === "AI") return "AI 설명 · 숫자 검사 통과";
    const why = FALLBACK_REASON[result?.reason] ?? (result?.reason ? "AI 문장이 검사에서 탈락" : null);
    return why ? `기본 안내 (${why})` : "기본 안내";
};

/** "2026-11-11" → "11월 11일" */
export const monthDay = (isoDate) => {
    if (!isoDate) return "-";
    const [, month, day] = String(isoDate).split("-");
    return `${Number(month)}월 ${Number(day)}일`;
};
