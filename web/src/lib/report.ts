// The screen-time report's numbers from the native day summaries (core/Usage.kt): ISO weeks (Monday
// first), a week's or a day's screen time, screen balance, peak hours and top apps, each with last
// week's for the change. No Vue here: node tests import it.
import type { DayUsage } from './shield';

export type UsageDays = Record<string, DayUsage>;

const DAY_MS = 86400e3;
const MIN = 60e3;
// Day keys are calendar dates: computed at noon UTC, so no time zone or DST shift moves them
const toT = (k: string) => Date.parse(`${k}T12:00:00Z`);
const toKey = (t: number) => new Date(t).toISOString().slice(0, 10);

export const addDays = (k: string, n: number) => toKey(toT(k) + n * DAY_MS);
/** 0 Monday … 6 Sunday */
export const weekday = (k: string) => (new Date(toT(k)).getUTCDay() + 6) % 7;
export const mondayOf = (k: string) => addDays(k, -weekday(k));
export const weekDays = (monday: string) => Array.from({ length: 7 }, (_, i) => addDays(monday, i));

/** The ISO week of a day: its Thursday's year, and the week number in it */
export function isoWeek(k: string): { year: number; week: number } {
    const th = addDays(mondayOf(k), 3);
    const year = Number(th.slice(0, 4));
    const dayOfYear = Math.round((toT(th) - toT(`${year}-01-01`)) / DAY_MS);
    return { year, week: Math.floor(dayOfYear / 7) + 1 };
}

/** "2026-W49" (the native side's Usage.weekKey) */
export function weekKey(k: string): string {
    const { year, week } = isoWeek(k);
    return `${year}-W${String(week).padStart(2, '0')}`;
}

/** The Monday of "2026-W49", or null when it isn't a week key */
export function mondayOfWeek(key: string): string | null {
    const m = /^(\d{4})-W(\d{2})$/.exec(key);
    if (!m) return null;
    const monday = addDays(mondayOf(`${m[1]}-01-04`), (Number(m[2]) - 1) * 7);
    return weekKey(monday) === key ? monday : null;
}

const fmt = (k: string, o: Intl.DateTimeFormatOptions) =>
    new Date(toT(k)).toLocaleDateString('en-US', { ...o, timeZone: 'UTC' });

/** "Nov 30 – Dec 6", "Dec 7 – 13" */
export function weekLabel(monday: string): string {
    const sun = addDays(monday, 6);
    const end =
        sun.slice(5, 7) === monday.slice(5, 7)
            ? fmt(sun, { day: 'numeric' })
            : fmt(sun, { month: 'short', day: 'numeric' });
    return `${fmt(monday, { month: 'short', day: 'numeric' })} – ${end}`;
}

/** "Monday, Dec 7" */
export const dayLabel = (k: string) => fmt(k, { weekday: 'long', month: 'short', day: 'numeric' });
/** "Mon" */
export const dayShort = (k: string) => fmt(k, { weekday: 'short' });

/** "2 h 47 min", "45 min", "0 min" */
export function duration(ms: number): string {
    const m = Math.round(ms / MIN);
    if (m < 60) return `${m} min`;
    return m % 60 ? `${Math.floor(m / 60)} h ${m % 60} min` : `${m / 60} h`;
}

/** "−12 min", "+1 h 5 min", "Same" (a true minus sign) */
export function deltaText(ms: number): string {
    if (Math.round(Math.abs(ms) / MIN) === 0) return 'Same';
    return (ms < 0 ? '−' : '+') + duration(Math.abs(ms));
}

/** "21:00" */
export const hourLabel = (h: number) => `${String(h).padStart(2, '0')}:00`;

/** The peak hours' shade: minutes used in that hour, 0–15, 15–30, 30–45, 45–60 */
export const bucket = (ms: number) => Math.min(3, Math.floor(ms / (15 * MIN)));

export interface AppTime {
    pkg: string;
    ms: number;
    /** Last week's (or the same weekday last week's); null when that had no data */
    prev: number | null;
}

export interface Balance {
    /** Screen on and off while awake, per day */
    on: number;
    off: number;
}

export interface Peak {
    hour: number;
    /** Minutes in that hour (a week: a day's average) */
    ms: number;
}

export interface WeekDay {
    key: string;
    /** Screen time; null: no data that day (before Shield knew, or still to come) */
    ms: number | null;
    /** The usual for this weekday: its average over the 4 weeks ending this one, null without data */
    usual: number | null;
}

export interface WeekReport {
    monday: string;
    key: string;
    days: WeekDay[];
    /** Daily average over the days with data; null: none */
    avg: number | null;
    prevAvg: number | null;
    /** ms per hour, per weekday (null: no data that day) */
    grid: (number[] | null)[];
    peak: Peak | null;
    /** Last week's average in the same hour */
    prevPeak: number | null;
    balance: Balance | null;
    prevBalance: Balance | null;
    /** Week totals per app, most used first */
    apps: AppTime[];
}

export interface DayReport {
    key: string;
    ms: number | null;
    /** The same weekday last week */
    prevMs: number | null;
    hours: number[];
    peak: Peak | null;
    prevPeak: number | null;
    balance: Balance | null;
    prevBalance: Balance | null;
    /** The awake span (epoch ms) */
    awake: { from: number; to: number } | null;
    apps: AppTime[];
}

const avgOf = (xs: number[]) => (xs.length ? xs.reduce((a, b) => a + b, 0) / xs.length : null);

function balanceOf(ds: DayUsage[]): Balance | null {
    const awake = ds.filter((d) => d.e > d.f);
    if (!awake.length) return null;
    return {
        on: avgOf(awake.map((d) => d.on))!,
        off: avgOf(awake.map((d) => Math.max(0, d.e - d.f - d.on)))!,
    };
}

function appTotals(ds: DayUsage[]): Map<string, number> {
    const m = new Map<string, number>();
    for (const d of ds) for (const [pkg, ms] of Object.entries(d.a)) m.set(pkg, (m.get(pkg) ?? 0) + ms);
    return m;
}

function appList(cur: DayUsage[], prev: DayUsage[]): AppTime[] {
    const p = appTotals(prev);
    return [...appTotals(cur)]
        .map(([pkg, ms]) => ({ pkg, ms, prev: prev.length ? (p.get(pkg) ?? 0) : null }))
        .sort((a, b) => b.ms - a.ms || a.pkg.localeCompare(b.pkg));
}

/** Per-hour average over days (ms) */
function hourAverages(ds: DayUsage[]): number[] | null {
    if (!ds.length) return null;
    return Array.from({ length: 24 }, (_, h) => avgOf(ds.map((d) => d.h[h] ?? 0))!);
}

function peakOf(hours: number[] | null): Peak | null {
    if (!hours) return null;
    let hour = 0;
    let best = 0;
    hours.forEach((ms, h) => {
        if (ms > best) [hour, best] = [h, ms];
    });
    return best > 0 ? { hour, ms: best } : null;
}

const daysOf = (days: UsageDays, keys: string[]) => keys.map((k) => days[k]).filter((d): d is DayUsage => !!d);

export function weekReport(days: UsageDays, monday: string): WeekReport {
    const keys = weekDays(monday);
    const prevKeys = weekDays(addDays(monday, -7));
    const cur = daysOf(days, keys);
    const prev = daysOf(days, prevKeys);
    const hours = hourAverages(cur);
    const peak = peakOf(hours);
    const prevHours = hourAverages(prev);
    return {
        monday,
        key: weekKey(monday),
        days: keys.map((k) => {
            const usual = [0, 1, 2, 3].map((w) => days[addDays(k, -7 * w)]?.t).filter((x): x is number => x != null);
            return { key: k, ms: days[k]?.t ?? null, usual: avgOf(usual) };
        }),
        avg: avgOf(cur.map((d) => d.t)),
        prevAvg: avgOf(prev.map((d) => d.t)),
        grid: keys.map((k) => days[k]?.h ?? null),
        peak,
        prevPeak: peak && prevHours ? (prevHours[peak.hour] ?? 0) : null,
        balance: balanceOf(cur),
        prevBalance: balanceOf(prev),
        apps: appList(cur, prev),
    };
}

export function dayReport(days: UsageDays, key: string): DayReport {
    const d = days[key];
    const p = days[addDays(key, -7)];
    const peak = peakOf(d ? d.h : null);
    return {
        key,
        ms: d?.t ?? null,
        prevMs: p?.t ?? null,
        hours: d ? d.h : Array(24).fill(0),
        peak,
        prevPeak: peak && p ? (p.h[peak.hour] ?? 0) : null,
        balance: d ? balanceOf([d]) : null,
        prevBalance: p ? balanceOf([p]) : null,
        awake: d && d.e > d.f ? { from: d.f, to: d.e } : null,
        apps: appList(d ? [d] : [], p ? [p] : []),
    };
}

/** The last `n` weeks' Mondays, oldest first, ending with today's week */
export const lastWeeks = (today: string, n = 4) =>
    Array.from({ length: n }, (_, i) => addDays(mondayOf(today), -7 * (n - 1 - i)));
