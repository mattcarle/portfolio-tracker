/** A yyyy-mm-dd date in the browser's locale format, as a date input shows it. */
export function localeDate(date: string): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString();
}
