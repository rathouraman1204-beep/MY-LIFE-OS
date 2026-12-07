/**
 * Timezone-aware date, calendar, and overnight-safe time-block utilities.
 */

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

export function todayIso(timeZone = 'Asia/Kolkata'): string {
  return formatDateInTz(new Date(), timeZone);
}

export function currentMonthIso(timeZone = 'Asia/Kolkata'): string {
  return todayIso(timeZone).slice(0, 7);
}

export function getHourInTz(date = new Date(), timeZone = 'Asia/Kolkata'): number {
  const hourStr = new Intl.DateTimeFormat('en-US', {
    timeZone,
    hour: 'numeric',
    hour12: false,
  }).format(date);
  const parsed = Number(hourStr);
  return Number.isFinite(parsed) ? parsed % 24 : date.getHours();
}

export function getTimeGreeting(timeZone = 'Asia/Kolkata'): string {
  const hour = getHourInTz(new Date(), timeZone);
  if (hour < 12) return 'Good morning';
  if (hour < 17) return 'Good afternoon';
  return 'Good evening';
}

export function formatReadableDate(isoDate: string, options?: Intl.DateTimeFormatOptions): string {
  if (!isoDate) return '';
  const [y, m, d] = isoDate.split('-').map(Number);
  if (!y || !m || !d) return isoDate;
  const dt = new Date(Date.UTC(y, m - 1, d, 12, 0, 0));
  return new Intl.DateTimeFormat('en-US', {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    timeZone: 'UTC',
    ...options,
  }).format(dt);
}

export function formatMonthLabel(yyyyMm: string): string {
  const [y, m] = yyyyMm.split('-').map(Number);
  if (!y || !m) return yyyyMm;
  const dt = new Date(Date.UTC(y, m - 1, 15));
  return new Intl.DateTimeFormat('en-US', {
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  }).format(dt);
}

export function addDaysIso(isoDate: string, days: number): string {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y ?? 2026, (m ?? 1) - 1, d ?? 1));
  dt.setUTCDate(dt.getUTCDate() + days);
  return dt.toISOString().slice(0, 10);
}

export function addMonthsIso(yyyyMm: string, delta: number): string {
  const [y, m] = yyyyMm.split('-').map(Number);
  const dt = new Date(Date.UTC(y ?? 2026, (m ?? 1) - 1 + delta, 1));
  return dt.toISOString().slice(0, 7);
}

export function getDaysInMonth(yyyyMm: string): number {
  const [y, m] = yyyyMm.split('-').map(Number);
  if (!y || !m) return 30;
  return new Date(Date.UTC(y, m, 0)).getUTCDate();
}

export function daysRemainingInMonth(today: string, targetMonth: string): number {
  const totalDays = getDaysInMonth(targetMonth);
  const currentMonth = today.slice(0, 7);
  if (targetMonth < currentMonth) return 0;
  if (targetMonth > currentMonth) return totalDays;
  const dayOfMonth = Number(today.slice(8, 10)) || 1;
  return Math.max(1, totalDays - dayOfMonth + 1);
}

export function getWeekBounds(isoDate: string): { start: string; end: string } {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y ?? 2026, (m ?? 1) - 1, d ?? 1));
  const day = dt.getUTCDay(); // 0=Sun..6=Sat
  const diffToMonday = day === 0 ? -6 : 1 - day;
  const start = addDaysIso(isoDate, diffToMonday);
  const end = addDaysIso(start, 6);
  return { start, end };
}

export function diffDaysIso(fromIso: string, toIso: string): number {
  const [y1, m1, d1] = fromIso.split('-').map(Number);
  const [y2, m2, d2] = toIso.split('-').map(Number);
  const t1 = Date.UTC(y1 ?? 2026, (m1 ?? 1) - 1, d1 ?? 1);
  const t2 = Date.UTC(y2 ?? 2026, (m2 ?? 1) - 1, d2 ?? 1);
  return Math.round((t2 - t1) / 86_400_000);
}

export function timeToMinutes(hhmm: string): number {
  const [h, m] = hhmm.split(':').map(Number);
  return (h ?? 0) * 60 + (m ?? 0);
}

export interface TimeSpanInput {
  id: string;
  date: string; // YYYY-MM-DD
  startTime?: string; // HH:mm
  endTime?: string; // HH:mm
  crossesMidnight?: boolean;
}

/**
 * Converts a planner block (including overnight blocks like 22:00 -> 06:00)
 * into an absolute [startEpochMin, endEpochMin) interval.
 */
export function resolveBlockInterval(block: TimeSpanInput): { start: number; end: number; crossesMidnight: boolean } | null {
  if (!block.startTime || !block.endTime) return null;
  const [y, m, d] = block.date.split('-').map(Number);
  if (!y || !m || !d) return null;
  const dayStartMin = Math.floor(Date.UTC(y, m - 1, d) / 60_000);
  const startOffset = timeToMinutes(block.startTime);
  let endOffset = timeToMinutes(block.endTime);
  const crosses = Boolean(block.crossesMidnight) || endOffset <= startOffset;
  if (crosses) {
    endOffset += 1440;
  }
  return {
    start: dayStartMin + startOffset,
    end: dayStartMin + endOffset,
    crossesMidnight: crosses,
  };
}

export function formatDurationFromTimes(startTime?: string, endTime?: string, crossesMidnight?: boolean): string {
  if (!startTime || !endTime) return '';
  const start = timeToMinutes(startTime);
  let end = timeToMinutes(endTime);
  if (crossesMidnight || end <= start) end += 1440;
  const diff = end - start;
  const hrs = Math.floor(diff / 60);
  const mins = diff % 60;
  if (hrs === 0) return `${mins}m`;
  if (mins === 0) return `${hrs}h`;
  return `${hrs}h ${mins}m`;
}

/**
 * Detects pairs of overlapping scheduled blocks across days (handles overnight blocks crossing midnight).
 */
export function detectScheduleConflicts(blocks: TimeSpanInput[]): Array<[string, string]> {
  const resolved = blocks
    .map((b) => ({ id: b.id, interval: resolveBlockInterval(b) }))
    .filter((x): x is { id: string; interval: { start: number; end: number; crossesMidnight: boolean } } => x.interval !== null)
    .sort((a, b) => a.interval.start - b.interval.start);

  const conflicts: Array<[string, string]> = [];
  for (let i = 0; i < resolved.length; i++) {
    const a = resolved[i]!;
    for (let j = i + 1; j < resolved.length; j++) {
      const b = resolved[j]!;
      if (b.interval.start >= a.interval.end) break;
      conflicts.push([a.id, b.id]);
    }
  }
  return conflicts;
}
