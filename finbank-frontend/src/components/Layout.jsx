import React from "react";

const MENUS = [
    { key: "account", label: "계좌" },
    { key: "loan", label: "대출" },
    { key: "notice", label: "확인할 일" },
];

/** badges: 메뉴 key → 배지 글자 (없으면 표시하지 않음) — 확인할 일 건수 */
export default function Layout({ children, auth, menu, setMenu, handleLogout, badges = {} }) {
    return (
        <div className="min-h-screen bg-slate-950 text-slate-50 flex flex-col">
            <header className="border-b border-slate-800 bg-slate-950/80 backdrop-blur">
                <div className="max-w-6xl mx-auto px-6 py-4 flex items-center justify-between gap-4">
                    <div className="flex items-center gap-2">
                        <div className="h-8 w-8 rounded-xl bg-blue-500 flex items-center justify-center text-white font-bold text-lg">F</div>
                        <div>
                            <div className="text-lg font-semibold tracking-tight">FINBANK</div>
                            <div className="text-xs text-slate-400">Enterprise Internet Banking</div>
                        </div>

                        <nav className="ml-6 flex items-center gap-1">
                            {MENUS.map((m) => (
                                <button
                                    key={m.key}
                                    type="button"
                                    onClick={() => setMenu(m.key)}
                                    className={`px-3 py-1.5 rounded-lg text-sm transition
                                        ${menu === m.key
                                            ? "bg-blue-500/20 text-blue-300 border border-blue-500/40 font-semibold"
                                            : "text-slate-400 hover:text-slate-200 hover:bg-slate-800 border border-transparent"}`}
                                >
                                    {m.label}
                                    {badges[m.key] && (
                                        <span className="ml-1.5 inline-flex items-center justify-center min-w-[1.25rem] h-5 px-1 rounded-full bg-red-500 text-white text-[11px] font-bold align-middle">
                                            {badges[m.key]}
                                        </span>
                                    )}
                                </button>
                            ))}
                        </nav>
                    </div>

                    {/* 로그인 전에는 LoginPage가 따로 그려지므로 여기는 항상 로그인 상태 */}
                    <div className="flex items-center justify-end gap-2 text-xs">
                        <span className="hidden md:inline text-slate-400">{auth.name} ({auth.email})</span>
                        <button type="button" onClick={handleLogout} className="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 border border-slate-600">로그아웃</button>
                    </div>
                </div>
            </header>
            <main className="flex-1">{children}</main>
        </div>
    );
}
