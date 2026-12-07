import React from "react";
import NoticeCard from "../components/notice/NoticeCard";

/**
 * 확인할 일 — 불이익이 커지기 전에 먼저 보여 준다(지금은 연체 안내).
 * 먼저 보내는 알림은 없고, 이 화면을 열 때마다 서버가 그 자리에서 다시 계산한다.
 */
export default function NoticePage({ notices, loaded, onReload, onGoLoan, notify }) {
    const count = notices.length;
    const title = !loaded ? "확인할 일을 불러오는 중이에요"
        : count > 0 ? `지금 확인이 필요한 일 ${count}건` : "지금 확인할 일이 없어요";

    return (
        <div className="max-w-3xl mx-auto px-6 py-6 space-y-4">
            <section className="bg-slate-900 border border-slate-800 rounded-2xl p-5 shadow-lg flex items-center justify-between gap-4">
                <div>
                    <h1 className="text-lg font-semibold">{title}</h1>
                    <p className="text-xs text-slate-400 mt-1">
                        {count > 0
                            ? "그대로 두면 불이익이 커질 수 있어요. 피하는 방법과 근거를 함께 보여 드려요."
                            : "연체가 생기면 여기에서 정상화 금액과 피하는 방법을 알려 드려요."}
                    </p>
                </div>
                <button type="button" onClick={onReload}
                        className="shrink-0 px-3 py-1.5 rounded-lg text-xs border border-slate-600 hover:bg-slate-800">
                    새로고침
                </button>
            </section>

            {notices.map((notice) => (
                <NoticeCard key={`${notice.type}-${notice.loanId}`} notice={notice} onGoLoan={onGoLoan} notify={notify} />
            ))}

            <p className="text-[11px] text-slate-500 text-center leading-relaxed">
                ※ 법률 자문이 아닌 안내예요. 금액은 지금 기준이고, 매일 새벽 연체이자가 더해지면 바뀌어요.
            </p>
        </div>
    );
}
