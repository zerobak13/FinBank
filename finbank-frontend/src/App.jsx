import React, { useState, useEffect, useRef } from "react";
import Layout from "./components/Layout";
import AccountList from "./components/AccountList";
import AccountDetail from "./components/AccountDetail";
import TransactionHistory from "./components/TransactionHistory";
import { useAuth } from "./hooks/useAuth";
import { useAccount } from "./hooks/useAccount";
import { authApi } from "./api/authApi";
import { accountApi } from "./api/accountApi";
import { createKeyRing } from "./api/idempotency";
import { SESSION_EXPIRED_EVENT, readAuth } from "./api/client";
import { parseWon } from "./utils/formatter";
import LoanPage from "./pages/LoanPage";
import LoginPage from "./pages/LoginPage";
import NoticePage from "./pages/NoticePage";
import { noticeApi, badgeText } from "./api/noticeApi";

const AMOUNT_RULE = "금액은 1원 이상, 원 단위 정수로 입력해 주세요.";

export default function App() {
  const [msg, setMsg] = useState("");
  const [msgType, setMsgType] = useState("info");
  const [menu, setMenu] = useState("account"); // account | loan | notice
  // 확인할 일의 "납부하러 가기"로 대출 화면을 열 때 고를 대출 — 메뉴를 직접 누르면 지운다
  const [loanFocus, setLoanFocus] = useState(null);
  const goMenu = (key) => { setLoanFocus(null); setMenu(key); };
  const notify = (m, type = "info") => { setMsg(m); setMsgType(type); };

  const { auth, saveAuth } = useAuth();
  // 돈이 움직이는 행동별 멱등키 — 응답을 못 받고 다시 눌러도 같은 키가 나간다 (api/idempotency.js)
  const keys = useRef(createKeyRing()).current;
  const clearSession = (message, type = "info") => {
    keys.clear();
    saveAuth(null);
    setAccounts([]);
    setSelected(null);
    setNotices([]);
    setNoticesLoaded(false);
    setLoanFocus(null);
    notify(message, type);
  };
  const handleLogout = () => {
    // 서버의 Refresh Token도 폐기한다 (실패해도 화면은 로그아웃).
    // 재발급으로 바뀌었을 수 있으니 React 상태가 아니라 저장소의 최신 값을 보낸다
    const refreshToken = readAuth()?.refreshToken;
    if (refreshToken) authApi.logout(refreshToken).catch(() => {});
    clearSession("로그아웃되었습니다.");
  };

  const {
    accounts, selected, loading, setAccounts, setSelected,
    setLoading, loadAccounts, selectAccount, refreshAfterTransaction, refreshSilently
  } = useAccount(auth, notify);

  // 토큰이 만료되고 재발급도 실패하면 client가 알려 준다 — 어느 화면(계좌·대출)에서든 로그아웃
  useEffect(() => {
    const onExpired = () => clearSession("로그인이 만료되었습니다. 다시 로그인해 주세요.", "error");
    window.addEventListener(SESSION_EXPIRED_EVENT, onExpired);
    return () => window.removeEventListener(SESSION_EXPIRED_EVENT, onExpired);
  }, []);

  const [initialDeposit, setInitialDeposit] = useState("");

  // 확인할 일(연체 안내) — 메뉴를 바꿀 때마다 다시 불러 배지를 맞춘다(대출 화면에서 상환하고 돌아오면 줄어든다).
  // 배지는 부가 정보라 실패해도 다른 화면을 막지 않는다 — 확인할 일 화면을 보고 있을 때만 오류를 알린다
  const [notices, setNotices] = useState([]);
  const [noticesLoaded, setNoticesLoaded] = useState(false);
  const loadNotices = async () => {
    try {
      setNotices(await noticeApi.list());
    } catch (e) {
      if (menu === "notice") notify(e.message, "error");
    } finally {
      setNoticesLoaded(true);
    }
  };
  useEffect(() => { if (auth?.token) loadNotices(); }, [auth?.token, menu]);

  useEffect(() => { if (auth?.token) loadAccounts(); }, [auth?.token]);

  // 창 포커스 복귀 + 20초 주기로 조용히 갱신 — 다른 계좌에서 이체를 받은 경우
  // 수신자 화면은 스스로 알 수 없으므로 폴링으로 따라잡는다. (실서비스라면 WebSocket/SSE)
  useEffect(() => {
    if (!auth?.token) return;
    const onFocus = () => refreshSilently();
    window.addEventListener("focus", onFocus);
    const timer = setInterval(refreshSilently, 20000);
    return () => { window.removeEventListener("focus", onFocus); clearInterval(timer); };
  }, [auth?.token, selected?.account?.id]);
  useEffect(() => { if (!msg) return; const t = setTimeout(() => setMsg(""), 4000); return () => clearTimeout(t); }, [msg]);

  // 로그인·가입 성공 — LoginPage가 받은 토큰을 저장하면 auth가 생겨 메인 화면으로 바뀐다
  const handleAuthenticated = (data, welcome) => {
    saveAuth({ token: data.accessToken, refreshToken: data.refreshToken, email: data.email, name: data.name });
    setMenu("account");
    notify(welcome, "success");
  };

  // 입금·출금·이체는 성공하면 true — 실패하면 입력값을 지우지 않아 고쳐서 다시 보낼 수 있다.
  // 다시 보낼 때도 결과가 확정되기 전이면 같은 멱등키가 나가서, 첫 요청이 사실 처리됐어도 돈은 한 번만 움직인다
  const deposit = async (val) => {
    if (!selected) return false;
    const amount = parseWon(val);
    if (amount === null) { notify(AMOUNT_RULE, "error"); return false; }
    const id = selected.account.id;
    try {
      setLoading(true);
      await keys.run(`deposit:${id}`, (key) => accountApi.deposit(id, amount, key));
      notify("입금 완료", "success");
      await refreshAfterTransaction(id);
      return true;
    } catch (e) { notify(e.message, "error"); return false; } finally { setLoading(false); }
  };

  const withdraw = async (val) => {
    if (!selected) return false;
    const amount = parseWon(val);
    if (amount === null) { notify(AMOUNT_RULE, "error"); return false; }
    const id = selected.account.id;
    try {
      setLoading(true);
      await keys.run(`withdraw:${id}`, (key) => accountApi.withdraw(id, amount, key));
      notify("출금 완료", "success");
      await refreshAfterTransaction(id);
      return true;
    } catch (e) { notify(e.message, "error"); return false; } finally { setLoading(false); }
  };

  const transfer = async (to, amt) => {
    if (!selected) return false;
    const amount = parseWon(amt);
    if (amount === null) { notify(AMOUNT_RULE, "error"); return false; }
    const fromAccountId = selected.account.id;
    try {
      setLoading(true);
      await keys.run(`transfer:${fromAccountId}`,
          (key) => accountApi.transfer({ fromAccountId, toAccountNumber: to, amount }, key));
      notify("이체 완료", "success");
      await refreshAfterTransaction(fromAccountId);
      return true;
    } catch (e) { notify(e.message, "error"); return false; } finally { setLoading(false); }
  };

  const createAccount = async (e) => {
    e.preventDefault();
    const amount = parseWon(initialDeposit || "0", { allowZero: true });
    if (amount === null) return notify("초기 입금액은 0원 이상, 원 단위 정수로 입력해 주세요.", "error");
    try {
      setLoading(true);
      await keys.run("open-account", (key) => accountApi.createAccount(amount, key));
      setInitialDeposit("");
      notify("계좌 생성 완료", "success");
      await loadAccounts();
    } catch (e) { notify(e.message, "error"); } finally { setLoading(false); }
  };

  // 알림 메시지와 "작업 중" 표시 — 로그인 화면과 메인 화면이 같이 쓴다
  const feedback = (
      <>
        {msg && (
            <div className={`fixed bottom-4 left-1/2 -translate-x-1/2 px-4 py-2 rounded-full text-sm shadow-lg border ${msgType === 'error' ? 'bg-red-500/90 border-red-400' : 'bg-emerald-500/90 border-emerald-400'} text-white`}>
              {msg}
            </div>
        )}
        {loading && (
            <div className="fixed inset-0 bg-black/30 flex items-center justify-center pointer-events-none">
              <div className="px-4 py-2 rounded-full bg-slate-900/90 border border-slate-700 text-xs text-slate-300 flex items-center gap-2">
                <span className="h-2 w-2 rounded-full bg-blue-400 animate-ping" /> 작업 중...
              </div>
            </div>
        )}
      </>
  );

  // 로그인 전에는 로그인 화면만 보여 준다. 로그아웃·만료로 auth가 사라지면 자동으로 여기로 돌아온다
  if (!auth) {
    return (
        <>
          <LoginPage onAuthenticated={handleAuthenticated} loading={loading} setLoading={setLoading} notify={notify} />
          {feedback}
        </>
    );
  }

  return (
      <Layout auth={auth} menu={menu} setMenu={goMenu} handleLogout={handleLogout}
              badges={{ notice: badgeText(notices.length) }}>
        {menu === "loan" ? (
            // 사용자가 바뀌면 대출 화면을 새로 그린다 — 앞 사용자가 고른 대출이 남아 있으면 남의 대출을 조회해 403이 난다
            <LoanPage key={auth?.email ?? "guest"}
                      auth={auth} accounts={accounts} loading={loading} setLoading={setLoading} notify={notify}
                      onBalanceChanged={refreshSilently} focusLoanId={loanFocus} />
        ) : menu === "notice" ? (
            <NoticePage notices={notices} loaded={noticesLoaded} onReload={loadNotices}
                        onGoLoan={(loanId) => { setLoanFocus(loanId); setMenu("loan"); }} notify={notify} />
        ) : (
        <div className="max-w-6xl mx-auto px-6 py-6 grid grid-cols-12 gap-6">
          <aside className="col-span-3 space-y-4">
            <AccountList accounts={accounts} selected={selected} selectAccount={selectAccount} auth={auth} />
          </aside>

          <section className="col-span-6 space-y-4">
            <AccountDetail selected={selected} loading={loading} deposit={deposit} withdraw={withdraw} transfer={transfer} />
            <TransactionHistory transactions={selected?.transactions} />
          </section>

          <aside className="col-span-3 space-y-4">
            <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 shadow-lg">
              <h2 className="text-sm font-semibold mb-2">새 계좌 개설</h2>
              <form onSubmit={createAccount}>
                <input type="number" step="1" min="0" value={initialDeposit} onChange={e => setInitialDeposit(e.target.value)} className="w-full bg-slate-950 border border-slate-700 rounded p-2 mb-2 text-sm" placeholder="초기 입금액" />
                <button type="submit" disabled={loading} className="w-full bg-emerald-500 py-2 rounded text-sm font-bold">개설하기</button>
              </form>
            </div>
          </aside>
        </div>
        )}

        {feedback}
      </Layout>
  );
}