// Mirrors the server-side rules (the server is still the authority).
export const MIN_PASSWORD = 10;
export const MAX_PASSWORD = 72;

const EMAIL_RE = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

export function validateEmail(value: string): string | undefined {
  if (!value.trim()) return 'Email address is required';
  if (!EMAIL_RE.test(value.trim())) return 'User name must be a valid email address';
  return undefined;
}

export function validatePassword(value: string): string | undefined {
  if (!value) return 'Password is required';
  if (value.length < MIN_PASSWORD || value.length > MAX_PASSWORD) {
    return `Password must be between ${MIN_PASSWORD} and ${MAX_PASSWORD} characters`;
  }
  return undefined;
}

export function validateConfirm(password: string, confirm: string): string | undefined {
  return password === confirm ? undefined : 'Passwords do not match';
}
