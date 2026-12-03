import { AdminOverview, PlatformRates } from './types';

function cleanBase(apiBase: string): string {
  return apiBase.trim().replace(/\/+$/, '');
}

async function parseJsonOrThrow<T>(res: Response): Promise<T> {
  const data = (await res.json().catch(() => ({}))) as { error?: string };
  if (!res.ok) {
    throw new Error(data.error ?? `Request failed (${res.status})`);
  }
  return data as T;
}

export async function loginAdmin(
  apiBase: string,
  adminSecret: string,
): Promise<string> {
  const res = await fetch(`${cleanBase(apiBase)}/api/admin/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ adminSecret }),
  });
  const data = await parseJsonOrThrow<{ token: string }>(res);
  return data.token;
}

export async function fetchOverview(
  apiBase: string,
  token: string,
): Promise<AdminOverview> {
  const res = await fetch(`${cleanBase(apiBase)}/api/admin/overview`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  return parseJsonOrThrow<AdminOverview>(res);
}

export function subscribeAdminEvents(
  apiBase: string,
  token: string,
  onAnyEvent: (eventName: string) => void,
  onConnectionChange: (connected: boolean) => void,
): () => void {
  const url = `${cleanBase(apiBase)}/api/admin/events?token=${encodeURIComponent(token)}`;
  const es = new EventSource(url);

  const eventNames = [
    'connected',
    'user_registered',
    'user_updated',
    'bandwidth_recorded',
    'withdrawal_created',
    'withdrawal_updated',
    'rates_updated',
    'kyc_submitted',
    'fraud_alert',
    'fraud_resolved',
  ];

  es.onopen = () => onConnectionChange(true);
  es.onerror = () => onConnectionChange(false);

  for (const name of eventNames) {
    es.addEventListener(name, () => {
      onConnectionChange(true);
      if (name !== 'connected') {
        onAnyEvent(name);
      }
    });
  }

  return () => {
    es.close();
    onConnectionChange(false);
  };
}

export async function approveWithdrawal(
  apiBase: string,
  token: string,
  id: string,
  utrNumber: string,
) {
  const res = await fetch(
    `${cleanBase(apiBase)}/api/admin/withdrawals/${id}/approve`,
    {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ utrNumber }),
    },
  );
  return parseJsonOrThrow(res);
}

export async function rejectWithdrawal(
  apiBase: string,
  token: string,
  id: string,
  reason: string,
) {
  const res = await fetch(
    `${cleanBase(apiBase)}/api/admin/withdrawals/${id}/reject`,
    {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ reason }),
    },
  );
  return parseJsonOrThrow(res);
}

export async function updateRates(
  apiBase: string,
  token: string,
  rates: PlatformRates,
) {
  const res = await fetch(`${cleanBase(apiBase)}/api/admin/rates`, {
    method: 'PUT',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(rates),
  });
  return parseJsonOrThrow(res);
}

export async function decideKyc(
  apiBase: string,
  token: string,
  userId: string,
  decision: 'approve' | 'reject',
) {
  const res = await fetch(
    `${cleanBase(apiBase)}/api/admin/kyc/${userId}/decision`,
    {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ decision }),
    },
  );
  return parseJsonOrThrow(res);
}

export async function toggleUserFreeze(
  apiBase: string,
  token: string,
  userId: string,
  frozen: boolean,
) {
  const res = await fetch(
    `${cleanBase(apiBase)}/api/admin/users/${userId}/freeze`,
    {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ frozen }),
    },
  );
  return parseJsonOrThrow(res);
}

export async function resolveFraudAlert(
  apiBase: string,
  token: string,
  alertId: string,
) {
  const res = await fetch(
    `${cleanBase(apiBase)}/api/admin/fraud/${alertId}/resolve`,
    {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
    },
  );
  return parseJsonOrThrow(res);
}
