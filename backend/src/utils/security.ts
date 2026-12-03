import crypto from 'node:crypto';

export function hashSecret(value: string, salt = 'datavault-salt-v1'): string {
  return crypto
    .createHmac('sha256', salt)
    .update(value)
    .digest('hex');
}

export function verifySecret(
  rawValue: string,
  expectedHash: string,
  salt = 'datavault-salt-v1',
): boolean {
  const actual = hashSecret(rawValue, salt);
  if (actual.length !== expectedHash.length) return false;
  return crypto.timingSafeEqual(Buffer.from(actual), Buffer.from(expectedHash));
}

export function generateToken(prefix = 'dv'): string {
  return `${prefix}_${crypto.randomBytes(24).toString('hex')}`;
}

export function generateUtr(rail: string): string {
  const prefix = rail === 'UPI' ? 'UPI' : rail === 'NEFT' ? 'NEFT' : 'IMPS';
  const ts = Date.now().toString().slice(-8);
  const rand = crypto.randomInt(100000, 999999);
  return `${prefix}${ts}${rand}`;
}

export function verifyHmacSignature(
  payload: string,
  signature: string,
  secret: string,
): boolean {
  if (!secret || !signature) return false;
  const expected = crypto
    .createHmac('sha256', secret)
    .update(payload)
    .digest('hex');
  if (expected.length !== signature.length) return false;
  return crypto.timingSafeEqual(Buffer.from(expected), Buffer.from(signature));
}

export function maskAccountNumber(accountNumber: string): string {
  const cleaned = accountNumber.replace(/\s+/g, '');
  if (cleaned.length <= 4) return cleaned;
  return `${'•'.repeat(Math.max(4, cleaned.length - 4))}${cleaned.slice(-4)}`;
}
