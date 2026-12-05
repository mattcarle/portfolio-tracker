/** A yyyy-mm-dd date in the browser's locale format, as a date input shows it. */
export function localeDate(date: string): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString();
}

/** The date (yyyy-mm-dd) a number of working days (Monday to Friday; holidays are not known) after the given one. */
export function addWorkingDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  const result = new Date(y, m - 1, d);
  for (let left = days; left > 0; ) {
    result.setDate(result.getDate() + 1);
    const weekday = result.getDay();
    if (weekday !== 0 && weekday !== 6) left--;
  }
  return result.toLocaleDateString('sv-SE');
}
