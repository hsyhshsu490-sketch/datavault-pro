import { isValidIfsc } from '../utils/financial.js';

export interface IfscDetails {
  ifsc: string;
  bank: string;
  branch: string;
  address: string;
  city: string;
  state: string;
  imps: boolean;
  neft: boolean;
  rtgs: boolean;
  upi: boolean;
  source: 'razorpay_ifsc_live';
}

export type FetchLike = (url: string, init?: RequestInit) => Promise<Response>;

export async function lookupIfsc(
  rawIfsc: string,
  fetchFn: FetchLike = fetch,
): Promise<{ status: 'ok'; data: IfscDetails } | { status: 'invalid' | 'not_found' | 'unavailable' }> {
  const ifsc = rawIfsc.trim().toUpperCase();
  if (!isValidIfsc(ifsc)) {
    return { status: 'invalid' };
  }

  try {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 4500);
    const res = await fetchFn(`https://ifsc.razorpay.com/${ifsc}`, {
      signal: controller.signal,
    });
    clearTimeout(timeout);

    if (res.status === 404) {
      return { status: 'not_found' };
    }
    if (!res.ok) {
      return { status: 'unavailable' };
    }

    const data = (await res.json()) as Record<string, unknown>;
    return {
      status: 'ok',
      data: {
        ifsc,
        bank: String(data.BANK ?? ''),
        branch: String(data.BRANCH ?? ''),
        address: String(data.ADDRESS ?? ''),
        city: String(data.CITY ?? ''),
        state: String(data.STATE ?? ''),
        imps: Boolean(data.IMPS),
        neft: Boolean(data.NEFT),
        rtgs: Boolean(data.RTGS),
        upi: Boolean(data.UPI),
        source: 'razorpay_ifsc_live',
      },
    };
  } catch {
    return { status: 'unavailable' };
  }
}
