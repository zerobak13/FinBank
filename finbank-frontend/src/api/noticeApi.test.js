// noticeApi.js 테스트 — 추가 의존성 없이 Node 내장 테스트로 돌린다: npm test
// 브라우저 대신 localStorage·window·fetch를 흉내 낸다 (client.test.js와 같은 방식).
import { test, beforeEach } from "node:test";
import assert from "node:assert/strict";

const store = new Map();
globalThis.localStorage = {
    getItem: (k) => (store.has(k) ? store.get(k) : null),
    setItem: (k, v) => store.set(k, String(v)),
    removeItem: (k) => store.delete(k),
};
globalThis.window = { location: { hostname: "localhost" }, dispatchEvent: () => true };
let calls = [];
let handler = null;
globalThis.fetch = async (url, init = {}) => { calls.push({ url, init }); return handler(url, init); };

// client.js가 window·localStorage·fetch를 쓰므로 흉내를 다 만든 뒤에 불러온다
const { noticeApi, badgeText, explanationLabel, monthDay } = await import("./noticeApi.js");
const { ApiError } = await import("./client.js");

const json = (status, body) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

beforeEach(() => {
    calls = [];
    store.clear();
    store.set("finbankAuth", JSON.stringify({ token: "A1", refreshToken: "R1", email: "u@x", name: "U" }));
});

test("확인할 일 목록은 GET /api/notices — 로그인 토큰을 붙인다", async () => {
    handler = () => json(200, [{ type: "OVERDUE", loanId: 12 }]);

    const list = await noticeApi.list();

    assert.equal(list.length, 1);
    assert.ok(calls[0].url.endsWith("/api/notices"));
    assert.equal(calls[0].init.method ?? "GET", "GET");
    assert.equal(calls[0].init.headers.Authorization, "Bearer A1");
});

test("쉬운 설명은 POST — 돈이 움직이지 않아 멱등키를 보내지 않는다", async () => {
    handler = () => json(200, { message: "3, 4회차가 밀려 있어요.", source: "AI" });

    const result = await noticeApi.explain(12);

    assert.equal(result.source, "AI");
    assert.ok(calls[0].url.endsWith("/api/notices/overdue/12/explanation"));
    assert.equal(calls[0].init.method, "POST");
    assert.equal(calls[0].init.headers["Idempotency-Key"], undefined);
});

test("연체가 끝난 대출의 설명은 409 — 상태와 에러 코드를 그대로 돌려준다", async () => {
    handler = () => json(409, { message: "연체 중인 대출이 아닙니다.", code: "INVALID_STATE" });

    await assert.rejects(noticeApi.explain(12),
        (e) => e instanceof ApiError && e.status === 409 && e.code === "INVALID_STATE");
});

test("메뉴 배지·설명 출처·날짜 표기", () => {
    assert.equal(badgeText(0), null);
    assert.equal(badgeText(3), "3");
    assert.equal(badgeText(12), "9+");
    assert.equal(explanationLabel({ source: "AI" }), "AI 설명 · 숫자 검사 통과");
    assert.equal(explanationLabel({ source: "TEMPLATE", reason: "AI_DISABLED" }), "기본 안내 (AI 꺼짐)");
    assert.equal(monthDay("2026-11-11"), "11월 11일");
    assert.equal(monthDay(null), "-");
});

test("검사에서 탈락하면 이유를 그대로 — 금액·조문 번호가 같은 문구로 뭉치지 않는다", () => {
    assert.equal(explanationLabel({ source: "TEMPLATE", reason: "UNKNOWN_AMOUNT" }), "기본 안내 (AI 문장의 금액이 계산과 다름)");
    assert.equal(explanationLabel({ source: "TEMPLATE", reason: "LAW_CITATION" }), "기본 안내 (AI가 조문 번호를 씀)");
    assert.equal(explanationLabel({ source: "TEMPLATE", reason: "TOO_LONG" }), "기본 안내 (AI 문장이 너무 김)");
    // 화면이 모르는 새 이유가 와도 깨지지 않는다
    assert.equal(explanationLabel({ source: "TEMPLATE", reason: "SOMETHING_NEW" }), "기본 안내 (AI 문장이 검사에서 탈락)");
    assert.equal(explanationLabel({ source: "TEMPLATE" }), "기본 안내");
});
