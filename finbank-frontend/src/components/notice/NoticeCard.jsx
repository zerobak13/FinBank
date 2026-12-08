import React, { useEffect, useState } from "react";
import { noticeApi, explanationLabel, monthDay } from "../../api/noticeApi";
import { formatCurrency } from "../../utils/formatter";

/**
 * 연체 안내 한 장 — 숫자는 서버가 계산한 값을 그대로 보여 준다(화면에서 계산하지 않는다).
 * "쉽게 설명 보기"를 누를 때만 AI를 부르고, 숫자 검사를 통과했는지(또는 왜 기본 안내인지) 함께 보여 준다.
 * 통과한 설명이 나오면 버튼을 감춘다 — 같은 숫자면 서버도 기억한 설명을 돌려줄 뿐이다.
 */
export default function NoticeCard({ notice, onGoLoan, notify }) {
    const [explanation, setExplanation] = useState(null);
    const [explaining, setExplaining] = useState(false);
    const [showBases, setShowBases] = useState(false);

    // 금액이 바뀌면(새벽 연체이자 가산, 일부 상환) 예전 숫자로 만든 설명은 지운다
    useEffect(() => { setExplanation(null); }, [notice.normalizeAmount, notice.dailyIncrease]);

    const explain = async () => {
        try {
            setExplaining(true);
            setExplanation(await noticeApi.explain(notice.loanId));
        } catch (e) {
            notify(e.message, "error");
        } finally {
            setExplaining(false);
        }
    };

    const installments = notice.installments.map((i) => i.no).join(", ");

    return (
        <article className="bg-slate-900 border border-red-500/30 rounded-2xl p-5 shadow-lg space-y-4">
            <header className="flex items-center justify-between gap-3">
                <div className="flex items-center gap-2 text-sm">
                    <span className="px-2 py-0.5 rounded-full bg-red-500/15 text-red-300 border border-red-500/40 text-xs font-semibold">연체 중</span>
                    <span className="font-semibold">대출 #{notice.loanId}</span>
                    <span className="text-slate-400">· {installments}회차</span>
                </div>
                <span className="text-xs text-slate-400">{monthDay(notice.overdueSince)} 납부분부터</span>
            </header>

            <div className="grid grid-cols-2 gap-3">
                <div className="rounded-xl bg-slate-950 border border-slate-800 p-3">
                    <div className="text-xs text-slate-400">정상화 금액</div>
                    <div className="text-xl font-bold mt-1">{formatCurrency(notice.normalizeAmount)}</div>
                    <div className="text-[11px] text-slate-500 mt-1">밀린 회차의 원리금 + 쌓인 연체이자</div>
                </div>
                <div className="rounded-xl bg-slate-950 border border-slate-800 p-3">
                    <div className="text-xs text-slate-400">그대로 두면 하루에</div>
                    <div className="text-xl font-bold mt-1 text-red-300">+{formatCurrency(notice.dailyIncrease)}</div>
                    <div className="text-[11px] text-slate-500 mt-1">연체이자가 매일 새벽 더해져요</div>
                </div>
            </div>

            <section>
                <h3 className="text-xs font-semibold text-slate-300 mb-2">피하는 방법</h3>
                <ol className="space-y-1.5 text-sm text-slate-200">
                    {notice.actions.map((action, i) => (
                        <li key={i} className="flex gap-2">
                            <span className="text-blue-300 font-semibold">{i + 1}.</span>
                            <span>{action}</span>
                        </li>
                    ))}
                </ol>
            </section>

            {explanation && (
                <section className="rounded-xl bg-blue-500/10 border border-blue-500/30 p-3 text-sm leading-relaxed">
                    <div className="text-[11px] text-blue-300 mb-1">{explanationLabel(explanation)}</div>
                    {explanation.message}
                </section>
            )}

            <div className="flex flex-wrap items-center gap-2">
                {explanation?.source !== "AI" && (
                    <button type="button" onClick={explain} disabled={explaining}
                            className="px-3 py-1.5 rounded-lg text-sm bg-blue-500 hover:bg-blue-600 disabled:opacity-60 font-semibold">
                        {explaining ? "설명을 만드는 중..." : explanation ? "다시 설명 보기" : "쉽게 설명 보기"}
                    </button>
                )}
                <button type="button" onClick={() => onGoLoan(notice.loanId)}
                        className="px-3 py-1.5 rounded-lg text-sm border border-slate-600 hover:bg-slate-800">
                    납부하러 가기 →
                </button>
            </div>

            <div>
                <button type="button" onClick={() => setShowBases((v) => !v)} className="text-xs text-slate-400 hover:text-slate-200">
                    {showBases ? "▾ 근거 접기" : "▸ 근거 보기"}
                </button>
                {showBases && (
                    <ul className="mt-2 space-y-2">
                        {notice.bases.map((basis) => (
                            <li key={basis.id} className="text-xs text-slate-300 rounded-lg border border-slate-800 p-2">
                                <div className="font-semibold text-slate-200">{basis.source}</div>
                                <div className="mt-0.5">{basis.summary}</div>
                                {basis.url && (
                                    <a href={basis.url} target="_blank" rel="noreferrer" className="text-blue-300 underline">조문 보기</a>
                                )}
                            </li>
                        ))}
                    </ul>
                )}
            </div>
        </article>
    );
}
