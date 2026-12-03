import {
  Activity,
  AlertTriangle,
  Banknote,
  CheckCircle2,
  Database,
  Lock,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  Sliders,
  Users,
  XCircle,
} from 'lucide-react';
import { useEffect, useState } from 'react';
import {
  approveWithdrawal,
  decideKyc,
  DEMO_OVERVIEW,
  fetchOverview,
  loginAdminDemo,
  rejectWithdrawal,
  resolveFraudAlert,
  toggleUserFreeze,
  updateRates,
} from './api';
import { AdminOverview, PlatformRates } from './types';

type Tab = 'payouts' | 'rates' | 'kyc' | 'fraud';

export function App() {
  const [apiBase, setApiBase] = useState('http://127.0.0.1:4000');
  const [token, setToken] = useState<string | null>(null);
  const [isDemoMode, setIsDemoMode] = useState(true);
  const [data, setData] = useState<AdminOverview>(DEMO_OVERVIEW);
  const [ratesDraft, setRatesDraft] = useState<PlatformRates>(DEMO_OVERVIEW.rates);
  const [tab, setTab] = useState<Tab>('payouts');
  const [filter, setFilter] = useState<'all' | 'pending' | 'settled' | 'rejected'>('all');
  const [banner, setBanner] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  async function connectLive(baseUrl = apiBase) {
    setLoading(true);
    try {
      const tok = await loginAdminDemo(baseUrl);
      const ov = await fetchOverview(baseUrl, tok);
      setToken(tok);
      setData(ov);
      setRatesDraft(ov.rates);
      setIsDemoMode(false);
      setBanner('Connected to live DataVault SQLite backend');
    } catch {
      setIsDemoMode(true);
      setBanner('Backend not running locally — Interactive Demo Simulation active');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void connectLive(apiBase);
  }, []);

  async function refresh() {
    if (!token || isDemoMode) return;
    const ov = await fetchOverview(apiBase, token);
    setData(ov);
    setRatesDraft(ov.rates);
  }

  async function handleApprove(id: string) {
    if (isDemoMode) {
      setData((prev) => ({
        ...prev,
        withdrawals: prev.withdrawals.map((w) =>
          w.id === id
            ? {
                ...w,
                status: 'settled',
                utr_number: `${w.rail}${Date.now().toString().slice(-8)}129`,
              }
            : w,
        ),
      }));
      setBanner(`Approved ${id} & generated UTR receipt`);
      return;
    }
    await approveWithdrawal(apiBase, token!, id);
    await refresh();
    setBanner(`Settled withdrawal ${id}`);
  }

  async function handleReject(id: string) {
    const reason = 'Manual compliance review rejected — balance refunded';
    if (isDemoMode) {
      setData((prev) => ({
        ...prev,
        withdrawals: prev.withdrawals.map((w) =>
          w.id === id ? { ...w, status: 'rejected', rejection_reason: reason } : w,
        ),
      }));
      setBanner(`Rejected ${id} and refunded user wallet`);
      return;
    }
    await rejectWithdrawal(apiBase, token!, id, reason);
    await refresh();
    setBanner(`Rejected ${id} & auto-refunded wallet`);
  }

  async function handleSaveRates() {
    if (isDemoMode) {
      setData((prev) => ({ ...prev, rates: ratesDraft }));
      setBanner('Updated live ₹/GB rates & withdrawal fee rules');
      return;
    }
    await updateRates(apiBase, token!, ratesDraft);
    await refresh();
    setBanner('Saved new platform rates to SQLite DB');
  }

  async function handleKyc(userId: string, decision: 'approve' | 'reject') {
    if (isDemoMode) {
      setData((prev) => ({
        ...prev,
        users: prev.users.map((u) =>
          u.id === userId
            ? { ...u, kycStatus: decision === 'approve' ? 'verified' : 'rejected' }
            : u,
        ),
      }));
      setBanner(`KYC ${decision}d for ${userId}`);
      return;
    }
    await decideKyc(apiBase, token!, userId, decision);
    await refresh();
  }

  async function handleFreeze(userId: string, frozen: boolean) {
    if (isDemoMode) {
      setData((prev) => ({
        ...prev,
        users: prev.users.map((u) => (u.id === userId ? { ...u, isFrozen: frozen } : u)),
      }));
      return;
    }
    await toggleUserFreeze(apiBase, token!, userId, frozen);
    await refresh();
  }

  async function handleResolveAlert(alertId: string) {
    if (isDemoMode) {
      setData((prev) => ({
        ...prev,
        fraudAlerts: prev.fraudAlerts.map((a) =>
          a.id === alertId ? { ...a, resolved: 1 } : a,
        ),
      }));
      return;
    }
    await resolveFraudAlert(apiBase, token!, alertId);
    await refresh();
  }

  const filteredWithdrawals = data.withdrawals.filter((w) =>
    filter === 'all' ? true : w.status === filter,
  );

  return (
    <div className="min-h-screen bg-[#070B12] text-slate-100">
      <header className="sticky top-0 z-20 border-b border-slate-800/80 bg-[#0A101B]/90 backdrop-blur-xl">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-gradient-to-br from-emerald-400 to-cyan-500 text-slate-950 shadow-lg shadow-emerald-500/20">
              <Database className="h-5 w-5" />
            </div>
            <div>
              <h1 className="text-lg font-bold tracking-tight text-white">
                DataVault Pro <span className="text-emerald-400">Ops Console</span>
              </h1>
              <p className="text-xs text-slate-400">
                UPI &amp; Bank Payout Engine • Dynamic Rate Controller • KYC &amp; Risk
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <span
              className={`inline-flex items-center gap-1.5 rounded-full border px-3 py-1 text-xs font-medium ${
                isDemoMode
                  ? 'border-amber-500/40 bg-amber-500/10 text-amber-300'
                  : 'border-emerald-500/40 bg-emerald-500/10 text-emerald-300'
              }`}
            >
              <span className="h-2 w-2 rounded-full bg-current" />
              {isDemoMode ? 'Interactive Demo' : 'Live SQLite API'}
            </span>
            <input
              value={apiBase}
              onChange={(e) => setApiBase(e.target.value)}
              className="rounded-lg border border-slate-700 bg-slate-900/90 px-3 py-1.5 text-xs text-slate-200 outline-none focus:border-emerald-500"
              placeholder="Backend URL"
            />
            <button
              onClick={() => void connectLive(apiBase)}
              disabled={loading}
              className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-500 px-3 py-1.5 text-xs font-semibold text-slate-950 transition hover:bg-emerald-400"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
              Sync
            </button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-7xl space-y-6 px-5 py-6">
        {banner && (
          <div className="flex items-center justify-between rounded-xl border border-emerald-500/30 bg-emerald-500/10 px-4 py-2.5 text-sm text-emerald-200">
            <span>{banner}</span>
            <button onClick={() => setBanner(null)} className="text-xs text-emerald-400">
              Dismiss
            </button>
          </div>
        )}

        {/* KPI Cards */}
        <section className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <KpiCard
            title="Total Bandwidth Bought"
            value={`${data.stats.totalGbSold.toFixed(1)} GB`}
            sub={`${data.stats.totalUsers} active data nodes`}
            icon={<Activity className="h-5 w-5 text-cyan-400" />}
          />
          <KpiCard
            title="Pending Payout Queue"
            value={`₹${data.stats.pendingPayoutAmount.toLocaleString('en-IN')}`}
            sub={`${data.stats.pendingPayoutCount} awaiting compliance`}
            icon={<Banknote className="h-5 w-5 text-amber-400" />}
          />
          <KpiCard
            title="Settled via UPI / Bank"
            value={`₹${data.stats.totalSettledOut.toLocaleString('en-IN')}`}
            sub="IMPS / NEFT / NPCI UPI"
            icon={<ShieldCheck className="h-5 w-5 text-emerald-400" />}
          />
          <KpiCard
            title="Current Base Rate"
            value={`₹${data.rates.baseRatePerGb}/GB`}
            sub={`5G Boost: ${data.rates.cellularBonusFactor}x • Ref: ${data.rates.referralPercent}%`}
            icon={<Sliders className="h-5 w-5 text-purple-400" />}
          />
        </section>

        {/* Navigation Tabs */}
        <nav className="flex flex-wrap gap-2 border-b border-slate-800 pb-3">
          {[
            { id: 'payouts', label: 'UPI & Bank Payouts', icon: Banknote },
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
                Withdrawal Approval &amp; Settlement Queue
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

            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-800 text-xs uppercase text-slate-400">
                  <tr>
                    <th className="py-3 pr-4">User</th>
                    <th className="py-3 pr-4">Rail &amp; Destination</th>
                    <th className="py-3 pr-4">Gross / Net</th>
                    <th className="py-3 pr-4">Risk</th>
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
                          KYC: {w.user_kyc_status ?? 'verified'}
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
                        <div className="text-xs text-slate-400">{w.destination_sub}</div>
                      </td>
                      <td className="py-3.5 pr-4">
                        <div className="font-semibold text-white">
                          ₹{w.net_amount.toFixed(2)}
                        </div>
                        <div className="text-xs text-slate-400">
                          Gross ₹{w.gross_amount} • Fee ₹{w.platform_fee} • TDS ₹{w.tds_amount}
                        </div>
                      </td>
                      <td className="py-3.5 pr-4">
                        <span
                          className={`rounded-full px-2.5 py-0.5 text-xs font-medium ${
                            w.risk_score >= 30
                              ? 'bg-amber-500/15 text-amber-300'
                              : 'bg-emerald-500/15 text-emerald-300'
                          }`}
                        >
                          Score {w.risk_score}
                        </span>
                      </td>
                      <td className="py-3.5 pr-4">
                        <span
                          className={`inline-flex rounded-full px-2.5 py-0.5 text-xs font-semibold capitalize ${
                            w.status === 'settled'
                              ? 'bg-emerald-500/15 text-emerald-300'
                              : w.status === 'pending' || w.status === 'processing'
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
                      </td>
                      <td className="py-3.5 text-right">
                        {(w.status === 'pending' || w.status === 'processing') && (
                          <div className="inline-flex gap-2">
                            <button
                              onClick={() => void handleApprove(w.id)}
                              className="inline-flex items-center gap-1 rounded-lg bg-emerald-500/20 px-2.5 py-1.5 text-xs font-semibold text-emerald-300 hover:bg-emerald-500/30"
                            >
                              <CheckCircle2 className="h-3.5 w-3.5" />
                              Approve
                            </button>
                            <button
                              onClick={() => void handleReject(w.id)}
                              className="inline-flex items-center gap-1 rounded-lg bg-rose-500/20 px-2.5 py-1.5 text-xs font-semibold text-rose-300 hover:bg-rose-500/30"
                            >
                              <XCircle className="h-3.5 w-3.5" />
                              Reject
                            </button>
                          </div>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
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
                    value={ratesDraft[key]}
                    onChange={(e) =>
                      setRatesDraft((prev) => ({
                        ...prev,
                        [key]: Number(e.target.value),
                      }))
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
              Apply Live Rate Rules
            </button>
          </section>
        )}

        {tab === 'kyc' && (
          <section className="grid gap-4 md:grid-cols-2">
            {data.users.map((u) => (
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
                      {u.phone} • {u.totalGbSold.toFixed(1)} GB sold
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
                    <div className="font-semibold text-cyan-300">{u.trustScore}/100</div>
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
            ))}
          </section>
        )}

        {tab === 'fraud' && (
          <section className="space-y-3">
            {data.fraudAlerts.map((alert) => (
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
                    <p className="mt-1 text-sm text-slate-300">{alert.message}</p>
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
            ))}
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
