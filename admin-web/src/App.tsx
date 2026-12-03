import {
  Activity,
  AlertTriangle,
  Banknote,
  CheckCircle2,
  Database,
  KeyRound,
  Lock,
  LogOut,
  Radio,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  Sliders,
  Users,
  XCircle,
} from 'lucide-react';
import { useCallback, useEffect, useState } from 'react';
import {
  approveWithdrawal,
  decideKyc,
  fetchOverview,
  loginAdmin,
  rejectWithdrawal,
  resolveFraudAlert,
  subscribeAdminEvents,
  toggleUserFreeze,
  updateRates,
} from './api';
import { AdminOverview, PlatformRates } from './types';

type Tab = 'payouts' | 'stream' | 'rates' | 'kyc' | 'fraud';

const STORAGE_API_KEY = 'datavault_admin_api_url';
const STORAGE_TOKEN_KEY = 'datavault_admin_session_token';

export function App() {
  const [apiBase, setApiBase] = useState(
    () => localStorage.getItem(STORAGE_API_KEY) || 'http://127.0.0.1:4000',
  );
  const [adminSecret, setAdminSecret] = useState('');
  const [token, setToken] = useState<string | null>(() =>
    localStorage.getItem(STORAGE_TOKEN_KEY),
  );
  const [data, setData] = useState<AdminOverview | null>(null);
  const [ratesDraft, setRatesDraft] = useState<PlatformRates | null>(null);
  const [tab, setTab] = useState<Tab>('payouts');
  const [filter, setFilter] = useState<
    'all' | 'pending' | 'settled' | 'rejected'
  >('all');
  const [sseLive, setSseLive] = useState(false);
  const [banner, setBanner] = useState<{
    text: string;
    isError?: boolean;
  } | null>(null);
  const [loading, setLoading] = useState(false);

  // Real UTR / rejection inputs per withdrawal ID
  const [utrInputs, setUtrInputs] = useState<Record<string, string>>({});
  const [rejectInputs, setRejectInputs] = useState<Record<string, string>>({});
  const [activeApproveId, setActiveApproveId] = useState<string | null>(null);
  const [activeRejectId, setActiveRejectId] = useState<string | null>(null);

  const loadData = useCallback(
    async (activeUrl: string, activeToken: string) => {
      setLoading(true);
      try {
        const ov = await fetchOverview(activeUrl, activeToken);
        setData(ov);
        setRatesDraft((prev) => prev ?? ov.rates);
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Connection failed';
        setBanner({ text: msg, isError: true });
        if (msg.toLowerCase().includes('admin')) {
          localStorage.removeItem(STORAGE_TOKEN_KEY);
          setToken(null);
          setData(null);
        }
      } finally {
        setLoading(false);
      }
    },
    [],
  );

  useEffect(() => {
    if (!token) return;
    void loadData(apiBase, token);
    const unsubscribe = subscribeAdminEvents(
      apiBase,
      token,
      (eventName) => {
        setBanner({ text: `Live update received: ${eventName}` });
        void loadData(apiBase, token);
      },
      setSseLive,
    );
    return unsubscribe;
  }, [apiBase, token, loadData]);

  async function handleLogin(e: React.FormEvent) {
    e.preventDefault();
    setLoading(true);
    setBanner(null);
    try {
      const cleanUrl = apiBase.trim().replace(/\/+$/, '');
      const tok = await loginAdmin(cleanUrl, adminSecret);
      localStorage.setItem(STORAGE_API_KEY, cleanUrl);
      localStorage.setItem(STORAGE_TOKEN_KEY, tok);
      setApiBase(cleanUrl);
      setToken(tok);
      setAdminSecret('');
    } catch (err) {
      setBanner({
        text: err instanceof Error ? err.message : 'Unable to connect to backend',
        isError: true,
      });
    } finally {
      setLoading(false);
    }
  }

  function handleLogout() {
    localStorage.removeItem(STORAGE_TOKEN_KEY);
    setToken(null);
    setData(null);
    setSseLive(false);
  }

  async function handleApprove(id: string) {
    const utr = (utrInputs[id] ?? '').trim();
    if (utr.length < 6) {
      setBanner({
        text: 'Enter the actual UPI/IMPS/NEFT UTR reference number (6+ chars)',
        isError: true,
      });
      return;
    }
    try {
      await approveWithdrawal(apiBase, token!, id, utr);
      setActiveApproveId(null);
      await loadData(apiBase, token!);
      setBanner({ text: `Settled ${id} with UTR ${utr}` });
    } catch (err) {
      setBanner({
        text: err instanceof Error ? err.message : 'Failed to approve',
        isError: true,
      });
    }
  }

  async function handleReject(id: string) {
    const reason = (rejectInputs[id] ?? '').trim();
    if (reason.length < 3) {
      setBanner({
        text: 'Enter a clear rejection reason before refunding',
        isError: true,
      });
      return;
    }
    try {
      await rejectWithdrawal(apiBase, token!, id, reason);
      setActiveRejectId(null);
      await loadData(apiBase, token!);
      setBanner({ text: `Rejected ${id} and refunded user wallet` });
    } catch (err) {
      setBanner({
        text: err instanceof Error ? err.message : 'Failed to reject',
        isError: true,
      });
    }
  }

  async function handleSaveRates() {
    if (!ratesDraft) return;
    try {
      await updateRates(apiBase, token!, ratesDraft);
      await loadData(apiBase, token!);
      setBanner({ text: 'Updated live ₹/GB rates in SQLite & pushed to devices' });
    } catch (err) {
      setBanner({
        text: err instanceof Error ? err.message : 'Rate save failed',
        isError: true,
      });
    }
  }

  async function handleKyc(userId: string, decision: 'approve' | 'reject') {
    await decideKyc(apiBase, token!, userId, decision);
    await loadData(apiBase, token!);
  }

  async function handleFreeze(userId: string, frozen: boolean) {
    await toggleUserFreeze(apiBase, token!, userId, frozen);
    await loadData(apiBase, token!);
  }

  async function handleResolveAlert(alertId: string) {
    await resolveFraudAlert(apiBase, token!, alertId);
    await loadData(apiBase, token!);
  }

  if (!token || !data) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-[#070B12] p-5 text-slate-100">
        <div className="w-full max-w-md rounded-2xl border border-slate-800 bg-[#0D1422] p-6 shadow-2xl">
          <div className="flex items-center gap-3">
            <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-gradient-to-br from-emerald-400 to-cyan-500 text-slate-950">
              <Database className="h-6 w-6" />
            </div>
            <div>
              <h1 className="text-lg font-bold text-white">
                DataVault Pro Web Admin
              </h1>
              <p className="text-xs text-slate-400">
                Real-Time Operations &amp; Payout Settlement Console
              </p>
            </div>
          </div>

          {banner && (
            <div
              className={`mt-4 rounded-xl border px-3.5 py-2.5 text-xs ${
                banner.isError
                  ? 'border-rose-500/40 bg-rose-500/10 text-rose-300'
                  : 'border-emerald-500/40 bg-emerald-500/10 text-emerald-300'
              }`}
            >
              {banner.text}
            </div>
          )}

          <form onSubmit={handleLogin} className="mt-5 space-y-4">
            <label className="block">
              <span className="text-xs font-medium text-slate-400">
                Live Backend API URL (HTTPS or localhost)
              </span>
              <input
                type="url"
                required
                value={apiBase}
                onChange={(e) => setApiBase(e.target.value)}
                placeholder="https://your-backend.onrender.com"
                className="mt-1.5 w-full rounded-xl border border-slate-700 bg-slate-950 px-3.5 py-2.5 text-sm text-white outline-none focus:border-emerald-500"
              />
            </label>

            <label className="block">
              <span className="text-xs font-medium text-slate-400">
                Admin Secret Key (`ADMIN_SECRET`)
              </span>
              <div className="relative mt-1.5">
                <KeyRound className="pointer-events-none absolute left-3 top-3 h-4 w-4 text-slate-500" />
                <input
                  type="password"
                  required
                  value={adminSecret}
                  onChange={(e) => setAdminSecret(e.target.value)}
                  placeholder="Enter ADMIN_SECRET"
                  className="w-full rounded-xl border border-slate-700 bg-slate-950 py-2.5 pl-10 pr-3.5 text-sm text-white outline-none focus:border-emerald-500"
                />
              </div>
            </label>

            <button
              type="submit"
              disabled={loading}
              className="w-full rounded-xl bg-emerald-500 py-2.5 text-sm font-bold text-slate-950 transition hover:bg-emerald-400 disabled:opacity-60"
            >
              {loading ? 'Connecting Live...' : 'Connect & Sign In'}
            </button>
          </form>

          <p className="mt-4 text-xs leading-relaxed text-slate-500">
            Zero simulated/demo data. All users, bandwidth logs, KYC files, and
            UPI/Bank withdrawal requests stream live from your SQLite backend.
          </p>
        </div>
      </div>
    );
  }

  const filteredWithdrawals = data.withdrawals.filter((w) =>
    filter === 'all' ? true : w.status === filter,
  );
  const currentRates = ratesDraft ?? data.rates;

  return (
    <div className="min-h-screen bg-[#070B12] text-slate-100">
      <header className="sticky top-0 z-20 border-b border-slate-800/80 bg-[#0A101B]/90 backdrop-blur-xl">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-gradient-to-br from-emerald-400 to-cyan-500 text-slate-950">
              <Database className="h-5 w-5" />
            </div>
            <div>
              <h1 className="text-lg font-bold tracking-tight text-white">
                DataVault Pro{' '}
                <span className="text-emerald-400">GitHub Web Admin</span>
              </h1>
              <p className="text-xs text-slate-400">{apiBase}</p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <span
              className={`inline-flex items-center gap-1.5 rounded-full border px-3 py-1 text-xs font-semibold ${
                sseLive
                  ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-300'
                  : 'border-amber-500/40 bg-amber-500/10 text-amber-300'
              }`}
            >
              <Radio className={`h-3.5 w-3.5 ${sseLive ? 'animate-pulse' : ''}`} />
              {sseLive ? 'REAL-TIME SSE LIVE' : 'Reconnecting SSE...'}
            </span>
            <button
              onClick={() => void loadData(apiBase, token)}
              disabled={loading}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-semibold text-slate-200 hover:bg-slate-800"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
              Refresh
            </button>
            <button
              onClick={handleLogout}
              className="inline-flex items-center gap-1.5 rounded-lg bg-rose-500/15 px-3 py-1.5 text-xs font-semibold text-rose-300 hover:bg-rose-500/25"
            >
              <LogOut className="h-3.5 w-3.5" />
              Sign Out
            </button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-7xl space-y-6 px-5 py-6">
        {banner && (
          <div
            className={`flex items-center justify-between rounded-xl border px-4 py-2.5 text-sm ${
              banner.isError
                ? 'border-rose-500/40 bg-rose-500/10 text-rose-200'
                : 'border-emerald-500/30 bg-emerald-500/10 text-emerald-200'
            }`}
          >
            <span>{banner.text}</span>
            <button
              onClick={() => setBanner(null)}
              className="text-xs opacity-75 hover:opacity-100"
            >
              Dismiss
            </button>
          </div>
        )}

        <section className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <KpiCard
            title="Live Bandwidth Sold"
            value={`${data.stats.totalGbSold.toFixed(3)} GB`}
            sub={`${data.stats.totalUsers} registered sellers`}
            icon={<Activity className="h-5 w-5 text-cyan-400" />}
          />
          <KpiCard
            title="Pending Payout Queue"
            value={`₹${data.stats.pendingPayoutAmount.toFixed(2)}`}
            sub={`${data.stats.pendingPayoutCount} awaiting UTR settlement`}
            icon={<Banknote className="h-5 w-5 text-amber-400" />}
          />
          <KpiCard
            title="Settled Payouts"
            value={`₹${data.stats.totalSettledOut.toFixed(2)}`}
            sub={`TDS Deducted: ₹${data.stats.totalTdsDeducted.toFixed(2)}`}
            icon={<ShieldCheck className="h-5 w-5 text-emerald-400" />}
          />
          <KpiCard
            title="Base Rate Config"
            value={`₹${data.rates.baseRatePerGb}/GB`}
            sub={`5G Boost: ${data.rates.cellularBonusFactor}x • Ref: ${data.rates.referralPercent}%`}
            icon={<Sliders className="h-5 w-5 text-purple-400" />}
          />
        </section>

        <nav className="flex flex-wrap gap-2 border-b border-slate-800 pb-3">
          {[
            { id: 'payouts', label: 'UPI & Bank Payouts', icon: Banknote },
            { id: 'stream', label: 'Live Bandwidth Feed', icon: Activity },
            { id: 'rates', label: 'Rate & Fee Engine', icon: Sliders },
            { id: 'kyc', label: 'Users & KYC', icon: Users },
            { id: 'fraud', label: 'Anti-Fraud Alerts', icon: ShieldAlert },
          ].map((item) => {
            const Icon = item.icon;
            const active = tab === item.id;
            return (
              <button
                key={item.id}
                onClick={() => setTab(item.id as Tab)}
                className={`inline-flex items-center gap-2 rounded-xl px-4 py-2 text-sm font-medium transition ${
                  active
                    ? 'bg-emerald-500 text-slate-950 shadow-lg shadow-emerald-500/20'
                    : 'bg-slate-900/80 text-slate-300 hover:bg-slate-800'
                }`}
              >
                <Icon className="h-4 w-4" />
                {item.label}
              </button>
            );
          })}
        </nav>

        {tab === 'payouts' && (
          <section className="rounded-2xl border border-slate-800 bg-[#0D1422] p-5">
            <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
              <h2 className="text-base font-semibold text-white">
                Real-Time Withdrawal Approval &amp; UTR Settlement
              </h2>
              <div className="flex gap-2">
                {(['all', 'pending', 'settled', 'rejected'] as const).map((f) => (
                  <button
                    key={f}
                    onClick={() => setFilter(f)}
                    className={`rounded-lg px-3 py-1 text-xs font-medium capitalize ${
                      filter === f
                        ? 'bg-cyan-500/20 text-cyan-300 ring-1 ring-cyan-500/50'
                        : 'bg-slate-900 text-slate-400 hover:text-white'
                    }`}
                  >
                    {f}
                  </button>
                ))}
              </div>
            </div>

            {filteredWithdrawals.length === 0 ? (
              <p className="py-10 text-center text-sm text-slate-500">
                No withdrawal requests recorded yet.
              </p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="border-b border-slate-800 text-xs uppercase text-slate-400">
                    <tr>
                      <th className="py-3 pr-4">User</th>
                      <th className="py-3 pr-4">Rail &amp; Destination</th>
                      <th className="py-3 pr-4">Gross / Net</th>
                      <th className="py-3 pr-4">Status / UTR</th>
                      <th className="py-3 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/60">
                    {filteredWithdrawals.map((w) => (
                      <tr key={w.id} className="hover:bg-slate-900/40">
                        <td className="py-3.5 pr-4">
                          <div className="font-medium text-white">
                            {w.user_name ?? w.user_id}
                          </div>
                          <div className="text-xs text-slate-400">
                            {w.user_phone} • KYC: {w.user_kyc_status ?? 'unverified'}
                          </div>
                        </td>
                        <td className="py-3.5 pr-4">
                          <div className="flex items-center gap-2">
                            <span className="rounded bg-slate-800 px-2 py-0.5 text-xs font-semibold text-cyan-300">
                              {w.rail}
                            </span>
                            <span className="font-medium text-slate-200">
                              {w.destination_label}
                            </span>
                          </div>
                          <div className="text-xs text-slate-400">
                            {w.destination_sub}
                          </div>
                        </td>
                        <td className="py-3.5 pr-4">
                          <div className="font-semibold text-white">
                            ₹{w.net_amount.toFixed(2)}
                          </div>
                          <div className="text-xs text-slate-400">
                            Gross ₹{w.gross_amount} • Fee ₹{w.platform_fee} • TDS ₹
                            {w.tds_amount}
                          </div>
                        </td>
                        <td className="py-3.5 pr-4">
                          <span
                            className={`inline-flex rounded-full px-2.5 py-0.5 text-xs font-semibold capitalize ${
                              w.status === 'settled'
                                ? 'bg-emerald-500/15 text-emerald-300'
                                : w.status === 'pending' ||
                                    w.status === 'processing'
                                  ? 'bg-amber-500/15 text-amber-300'
                                  : 'bg-rose-500/15 text-rose-300'
                            }`}
                          >
                            {w.status}
                          </span>
                          {w.utr_number && (
                            <div className="mt-1 font-mono text-xs text-slate-400">
                              UTR: {w.utr_number}
                            </div>
                          )}
                          {w.rejection_reason && (
                            <div className="mt-1 text-xs text-rose-300">
                              {w.rejection_reason}
                            </div>
                          )}
                        </td>
                        <td className="py-3.5 text-right">
                          {(w.status === 'pending' ||
                            w.status === 'processing') && (
                            <div className="space-y-2">
                              <div className="inline-flex gap-2">
                                <button
                                  onClick={() => {
                                    setActiveRejectId(null);
                                    setActiveApproveId(
                                      activeApproveId === w.id ? null : w.id,
                                    );
                                  }}
                                  className="inline-flex items-center gap-1 rounded-lg bg-emerald-500/20 px-2.5 py-1.5 text-xs font-semibold text-emerald-300 hover:bg-emerald-500/30"
                                >
                                  <CheckCircle2 className="h-3.5 w-3.5" />
                                  Settle (UTR)
                                </button>
                                <button
                                  onClick={() => {
                                    setActiveApproveId(null);
                                    setActiveRejectId(
                                      activeRejectId === w.id ? null : w.id,
                                    );
                                  }}
                                  className="inline-flex items-center gap-1 rounded-lg bg-rose-500/20 px-2.5 py-1.5 text-xs font-semibold text-rose-300 hover:bg-rose-500/30"
                                >
                                  <XCircle className="h-3.5 w-3.5" />
                                  Reject
                                </button>
                              </div>

                              {activeApproveId === w.id && (
                                <div className="flex items-center justify-end gap-2">
                                  <input
                                    value={utrInputs[w.id] ?? ''}
                                    onChange={(e) =>
                                      setUtrInputs((prev) => ({
                                        ...prev,
                                        [w.id]: e.target.value,
                                      }))
                                    }
                                    placeholder="Actual Bank/UPI UTR"
                                    className="w-44 rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1 text-xs text-white"
                                  />
                                  <button
                                    onClick={() => void handleApprove(w.id)}
                                    className="rounded-lg bg-emerald-500 px-2.5 py-1 text-xs font-bold text-slate-950"
                                  >
                                    Confirm
                                  </button>
                                </div>
                              )}

                              {activeRejectId === w.id && (
                                <div className="flex items-center justify-end gap-2">
                                  <input
                                    value={rejectInputs[w.id] ?? ''}
                                    onChange={(e) =>
                                      setRejectInputs((prev) => ({
                                        ...prev,
                                        [w.id]: e.target.value,
                                      }))
                                    }
                                    placeholder="Reason for refund"
                                    className="w-44 rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1 text-xs text-white"
                                  />
                                  <button
                                    onClick={() => void handleReject(w.id)}
                                    className="rounded-lg bg-rose-500 px-2.5 py-1 text-xs font-bold text-white"
                                  >
                                    Refund
                                  </button>
                                </div>
                              )}
                            </div>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        )}

        {tab === 'stream' && (
          <section className="rounded-2xl border border-slate-800 bg-[#0D1422] p-5">
            <h2 className="mb-4 text-base font-semibold text-white">
              Real-Time Bandwidth Logs (Device Telemetry)
            </h2>
            {data.recentBandwidth.length === 0 ? (
              <p className="py-10 text-center text-sm text-slate-500">
                Waiting for Android nodes to transmit real bandwidth data...
              </p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="border-b border-slate-800 text-xs uppercase text-slate-400">
                    <tr>
                      <th className="py-3 pr-4">Seller</th>
                      <th className="py-3 pr-4">Network</th>
                      <th className="py-3 pr-4">Volume Shared</th>
                      <th className="py-3 pr-4">Rate (₹/GB)</th>
                      <th className="py-3 pr-4">Credited</th>
                      <th className="py-3">Time</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/60">
                    {data.recentBandwidth.map((log) => (
                      <tr key={log.id}>
                        <td className="py-3 pr-4 font-medium text-white">
                          {log.user_name ?? log.user_id}
                        </td>
                        <td className="py-3 pr-4 text-xs text-cyan-300">
                          {log.network_type} • Bat {log.device_battery_pct}%
                        </td>
                        <td className="py-3 pr-4">
                          {log.mb_shared.toFixed(2)} MB
                        </td>
                        <td className="py-3 pr-4">
                          ₹{log.effective_rate.toFixed(2)}
                        </td>
                        <td className="py-3 pr-4 font-semibold text-emerald-400">
                          +₹{log.earned_inr.toFixed(2)}
                        </td>
                        <td className="py-3 text-xs text-slate-400">
                          {new Date(log.created_at).toLocaleString()}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        )}

        {tab === 'rates' && (
          <section className="rounded-2xl border border-slate-800 bg-[#0D1422] p-6">
            <h2 className="mb-4 text-base font-semibold text-white">
              Dynamic Bandwidth Pricing &amp; Withdrawal Rules
            </h2>
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {(
                [
                  ['baseRatePerGb', 'Base Rate (₹ / GB)'],
                  ['cellularBonusFactor', '5G/4G Cellular Multiplier'],
                  ['minUpiWithdrawal', 'Min UPI Withdrawal (₹)'],
                  ['minBankWithdrawal', 'Min Bank Withdrawal (₹)'],
                  ['impsBaseFee', 'IMPS Fee (Bronze/Silver ₹)'],
                  ['tdsRatePercent', 'TDS Tax Rate (%)'],
                  ['tdsThresholdAnnual', 'Annual TDS Exemption (₹)'],
                  ['referralPercent', 'Lifetime Referral Share (%)'],
                ] as const
              ).map(([key, label]) => (
                <label
                  key={key}
                  className="block rounded-xl border border-slate-800 bg-slate-900/60 p-3.5"
                >
                  <span className="block text-xs font-medium text-slate-400">
                    {label}
                  </span>
                  <input
                    type="number"
                    step="0.05"
                    value={currentRates[key]}
                    onChange={(e) =>
                      setRatesDraft({
                        ...currentRates,
                        [key]: Number(e.target.value),
                      })
                    }
                    className="mt-1.5 w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm font-semibold text-white outline-none focus:border-emerald-500"
                  />
                </label>
              ))}
            </div>
            <button
              onClick={() => void handleSaveRates()}
              className="mt-5 rounded-xl bg-emerald-500 px-5 py-2.5 text-sm font-semibold text-slate-950 hover:bg-emerald-400"
            >
              Save &amp; Push Live Rules
            </button>
          </section>
        )}

        {tab === 'kyc' && (
          <section className="grid gap-4 md:grid-cols-2">
            {data.users.length === 0 ? (
              <div className="col-span-2 rounded-2xl border border-slate-800 bg-[#0D1422] p-10 text-center text-sm text-slate-500">
                No registered users yet.
              </div>
            ) : (
              data.users.map((u) => (
                <div
                  key={u.id}
                  className="rounded-2xl border border-slate-800 bg-[#0D1422] p-5"
                >
                  <div className="flex items-start justify-between">
                    <div>
                      <div className="flex items-center gap-2">
                        <h3 className="font-semibold text-white">{u.name}</h3>
                        <span className="rounded-full bg-purple-500/15 px-2.5 py-0.5 text-xs font-medium text-purple-300">
                          {u.vipTier}
                        </span>
                      </div>
                      <p className="text-xs text-slate-400">
                        {u.phone} • {u.totalGbSold.toFixed(3)} GB sold
                      </p>
                    </div>
                    <span
                      className={`rounded-full px-2.5 py-0.5 text-xs font-semibold capitalize ${
                        u.kycStatus === 'verified'
                          ? 'bg-emerald-500/15 text-emerald-300'
                          : u.kycStatus === 'pending'
                            ? 'bg-amber-500/15 text-amber-300'
                            : 'bg-rose-500/15 text-rose-300'
                      }`}
                    >
                      KYC: {u.kycStatus}
                    </span>
                  </div>
                  <div className="mt-3 grid grid-cols-3 gap-2 rounded-xl bg-slate-900/80 p-3 text-xs">
                    <div>
                      <div className="text-slate-400">Wallet</div>
                      <div className="font-semibold text-emerald-400">
                        ₹{u.balanceInr.toFixed(2)}
                      </div>
                    </div>
                    <div>
                      <div className="text-slate-400">PAN / Aadhaar</div>
                      <div className="font-semibold text-slate-200">
                        {u.kycPanMasked ?? '—'} / ••••{u.kycAadhaarLast4 ?? '—'}
                      </div>
                    </div>
                    <div>
                      <div className="text-slate-400">Trust Score</div>
                      <div className="font-semibold text-cyan-300">
                        {u.trustScore}/100
                      </div>
                    </div>
                  </div>
                  <div className="mt-4 flex flex-wrap gap-2">
                    {u.kycStatus !== 'verified' && (
                      <button
                        onClick={() => void handleKyc(u.id, 'approve')}
                        className="rounded-lg bg-emerald-500/20 px-3 py-1.5 text-xs font-semibold text-emerald-300 hover:bg-emerald-500/30"
                      >
                        Approve KYC
                      </button>
                    )}
                    {u.kycStatus === 'pending' && (
                      <button
                        onClick={() => void handleKyc(u.id, 'reject')}
                        className="rounded-lg bg-rose-500/20 px-3 py-1.5 text-xs font-semibold text-rose-300"
                      >
                        Reject KYC
                      </button>
                    )}
                    <button
                      onClick={() => void handleFreeze(u.id, !u.isFrozen)}
                      className={`inline-flex items-center gap-1 rounded-lg px-3 py-1.5 text-xs font-semibold ${
                        u.isFrozen
                          ? 'bg-cyan-500/20 text-cyan-300'
                          : 'bg-rose-500/20 text-rose-300'
                      }`}
                    >
                      <Lock className="h-3.5 w-3.5" />
                      {u.isFrozen ? 'Unfreeze Account' : 'Freeze Node'}
                    </button>
                  </div>
                </div>
              ))
            )}
          </section>
        )}

        {tab === 'fraud' && (
          <section className="space-y-3">
            {data.fraudAlerts.length === 0 ? (
              <div className="rounded-2xl border border-slate-800 bg-[#0D1422] p-10 text-center text-sm text-slate-500">
                No security or anti-fraud alerts recorded.
              </div>
            ) : (
              data.fraudAlerts.map((alert) => (
                <div
                  key={alert.id}
                  className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-800 bg-[#0D1422] p-4"
                >
                  <div className="flex items-start gap-3">
                    <div className="mt-0.5 rounded-xl bg-amber-500/15 p-2 text-amber-400">
                      <AlertTriangle className="h-5 w-5" />
                    </div>
                    <div>
                      <div className="flex items-center gap-2">
                        <span className="font-semibold text-white">
                          {alert.user_name ?? alert.user_id}
                        </span>
                        <span className="rounded bg-amber-500/20 px-2 py-0.5 text-xs font-semibold uppercase text-amber-300">
                          {alert.severity} • {alert.category}
                        </span>
                      </div>
                      <p className="mt-1 text-sm text-slate-300">
                        {alert.message}
                      </p>
                    </div>
                  </div>
                  {alert.resolved ? (
                    <span className="rounded-full bg-emerald-500/15 px-3 py-1 text-xs font-medium text-emerald-300">
                      Resolved
                    </span>
                  ) : (
                    <button
                      onClick={() => void handleResolveAlert(alert.id)}
                      className="rounded-lg bg-slate-800 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-700"
                    >
                      Mark Resolved
                    </button>
                  )}
                </div>
              ))
            )}
          </section>
        )}
      </main>
    </div>
  );
}

function KpiCard(props: {
  title: string;
  value: string;
  sub: string;
  icon: React.ReactNode;
}) {
  return (
    <div className="rounded-2xl border border-slate-800/90 bg-[#0D1422] p-5 shadow-lg shadow-black/30">
      <div className="flex items-center justify-between">
        <span className="text-xs font-medium text-slate-400">{props.title}</span>
        <div className="rounded-xl bg-slate-900 p-2">{props.icon}</div>
      </div>
      <div className="mt-3 text-2xl font-bold tracking-tight text-white">
        {props.value}
      </div>
      <div className="mt-1 text-xs text-slate-400">{props.sub}</div>
    </div>
  );
}
