import React, { useState } from "react";
import { authApi } from "../api/authApi";

const INPUT = "w-full bg-slate-950 border border-slate-700 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-1 focus:ring-blue-500";

// 로그인 전 화면 — 가운데 카드 하나에서 로그인과 회원가입을 바꿔 가며 쓴다.
// 성공하면 onAuthenticated로 토큰을 넘기고, 화면 전환은 App이 auth 상태를 보고 한다
export default function LoginPage({ onAuthenticated, loading, setLoading, notify }) {
    const [isRegisterMode, setIsRegisterMode] = useState(false);
    const [email, setEmail] = useState("");
    const [name, setName] = useState("");
    const [password, setPassword] = useState("");

    const toggleMode = () => {
        setIsRegisterMode((v) => !v);
        setPassword("");
    };

    const handleSubmit = async (e) => {
        e.preventDefault();
        try {
            setLoading(true);
            // 가입 응답에도 토큰이 함께 오므로 가입하면 바로 로그인 상태가 된다
            const data = isRegisterMode
                ? await authApi.register(email, name, password)
                : await authApi.login(email, password);
            setPassword("");
            onAuthenticated(data, isRegisterMode
                ? `가입을 환영합니다, ${data.name}님.`
                : `${data.name}님 환영합니다.`);
        } catch (err) {
            notify(err.message, "error");
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="min-h-screen bg-slate-950 text-slate-50 flex items-center justify-center px-6">
            <div className="w-full max-w-sm">
                <div className="flex flex-col items-center gap-3 mb-8">
                    <div className="h-12 w-12 rounded-2xl bg-blue-500 flex items-center justify-center text-white font-bold text-2xl">F</div>
                    <div className="text-center">
                        <div className="text-2xl font-semibold tracking-tight">FINBANK</div>
                        <div className="text-xs text-slate-400">Enterprise Internet Banking</div>
                    </div>
                </div>

                <div className="bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-lg">
                    <h1 className="text-lg font-semibold mb-1">{isRegisterMode ? "회원가입" : "로그인"}</h1>
                    <p className="text-xs text-slate-400 mb-5">
                        {isRegisterMode ? "이메일과 이름, 비밀번호를 입력해 주세요." : "이메일과 비밀번호로 로그인해 주세요."}
                    </p>

                    <form onSubmit={handleSubmit} className="space-y-3">
                        <label className="block">
                            <span className="block text-xs text-slate-400 mb-1">이메일</span>
                            <input className={INPUT} type="email" required autoComplete="email" autoFocus
                                   value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@example.com" />
                        </label>

                        {isRegisterMode && (
                            <label className="block">
                                <span className="block text-xs text-slate-400 mb-1">이름</span>
                                <input className={INPUT} required autoComplete="name"
                                       value={name} onChange={(e) => setName(e.target.value)} placeholder="홍길동" />
                            </label>
                        )}

                        <label className="block">
                            <span className="block text-xs text-slate-400 mb-1">비밀번호</span>
                            <input className={INPUT} type="password" required
                                   minLength={isRegisterMode ? 8 : undefined}
                                   autoComplete={isRegisterMode ? "new-password" : "current-password"}
                                   value={password} onChange={(e) => setPassword(e.target.value)}
                                   placeholder={isRegisterMode ? "8자 이상" : ""} />
                        </label>

                        <button type="submit" disabled={loading}
                                className="w-full mt-2 py-2.5 rounded-lg bg-blue-500 hover:bg-blue-600 disabled:opacity-60 text-sm font-semibold">
                            {isRegisterMode ? "가입하고 시작하기" : "로그인"}
                        </button>
                    </form>

                    <div className="mt-5 pt-4 border-t border-slate-800 text-center text-xs text-slate-400">
                        {isRegisterMode ? "이미 계정이 있으세요?" : "처음이세요?"}{" "}
                        <button type="button" onClick={toggleMode} className="text-blue-300 hover:text-blue-200 font-semibold">
                            {isRegisterMode ? "로그인" : "회원가입"}
                        </button>
                    </div>
                </div>
            </div>
        </div>
    );
}
