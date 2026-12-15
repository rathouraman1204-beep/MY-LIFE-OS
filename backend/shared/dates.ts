export function formatDateInTz(date: Date, timeZone = 'Asia/Kolkata'): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(date);

  const year = parts.find((p) => p.type === 'year')?.value ?? '2026';
  const month = parts.find((p) => p.type === 'month')?.value ?? '01';
  const day = parts.find((p) => p.type === 'day')?.value ?? '01';
  return `${year}-${month}-${day}`;
}

export function formatTimeInTz(date: Date, timeZone = 'Asia/Kolkata'): string {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone,
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).formatToParts(date);
  const hour = parts.find((p) => p.type === 'hour')?.value ?? '00';
  const minute = parts.find((p) => p.type === 'minute')?.value ?? '00';
  return `${hour === '24' ? '00' : hour}:${minute}`;
}

export function getHourInTz(date: Date, timeZone = 'Asia/Kolkata'): number {
  const [h] = formatTimeInTz(date, timeZone).split(':').map(Number);
  return h ?? 0;
}

export function timeToMinutes(hhmm: string): number {
  const [h, m] = hhmm.split(':').map(Number);
  return (h ?? 0) * 60 + (m ?? 0);
}

export function workedMinutesBetween(
  startTime: string | undefined,
  endTime: string | undefined,
  breakMinutes: number,
): number | null {
  if (!startTime || !endTime) return null;
  const duration = (timeToMinutes(endTime) - timeToMinutes(startTime) + 1440) % 1440;
  return duration > breakMinutes ? duration - breakMinutes : null;
}

export function addDaysIso(isoDate: string, days: number): string {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y ?? 2026, (m ?? 1) - 1, d ?? 1));
  dt.setUTCDate(dt.getUTCDate() + days);
  return dt.toISOString().slice(0, 10);
}

export function isTimeInQuietWindow(
  currentHhmm: string,
  quietStart: string,
  quietEnd: string,
): boolean {
  const cur = timeToMinutes(currentHhmm);
  const start = timeToMinutes(quietStart);
  const end = timeToMinutes(quietEnd);
  if (start === end) return false;
  if (start < end) return cur >= start && cur < end;
  // Overnight window e.g. 23:00 -> 07:00
  return cur >= start || cur < end;
}
