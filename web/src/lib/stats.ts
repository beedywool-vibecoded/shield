// The Stats page's numbers from the native counters (core/Stats.kt): one day or the last 7, per app
// and in all. No Vue here: node tests import it.
import { PLATFORMS, type PlatformKey } from './config.ts';
import type { DayCounts } from './shield';

export type Days = Record<string, Partial<Record<PlatformKey, DayCounts>>>;

export interface Totals {
    blocks: number;
    minutes: number;
    opens: number;
}

const zero = (): Totals => ({ blocks: 0, minutes: 0, opens: 0 });

/** The day keys from `today` back `n` days ("2026-12-05", "2026-12-04"…). */
export function lastDays(today: string, n: number): string[] {
    const t = Date.parse(`${today}T12:00:00Z`);
    return Array.from({ length: n }, (_, i) => new Date(t - i * 86400e3).toISOString().slice(0, 10));
}

export function totals(days: Days, keys: string[]): { all: Totals; apps: Record<PlatformKey, Totals> } {
    const apps = Object.fromEntries(PLATFORMS.map((p) => [p.key, zero()])) as Record<PlatformKey, Totals>;
    const all = zero();
    let allMinutes = 0;
    for (const k of keys) {
        const d = days[k];
        if (!d) continue;
        for (const p of PLATFORMS) {
            const c = d[p.key];
            if (!c) continue;
            const t = apps[p.key];
            t.blocks += c.b;
            t.minutes += c.ms / 60e3;
            allMinutes += c.ms / 60e3;
            t.opens += c.o;
        }
    }
    for (const p of PLATFORMS) {
        const t = apps[p.key];
        t.minutes = Math.round(t.minutes);
        all.blocks += t.blocks;
        all.opens += t.opens;
    }
    // Rounded once in all, not as the sum of rounded apps
    all.minutes = Math.round(allMinutes);
    return { all, apps };
}

/** Short-video minutes per day, oldest first, for the week's bars. */
export function minutesByDay(days: Days, keys: string[]): { day: string; minutes: number }[] {
    return [...keys].reverse().map((k) => ({
        day: k,
        minutes: Math.round(Object.values(days[k] ?? {}).reduce((n, c) => n + (c?.ms ?? 0), 0) / 60e3),
    }));
}

/** "12 min", "1 h 5 min" */
export function minutesText(m: number): string {
    if (m < 60) return `${m} min`;
    return m % 60 ? `${Math.floor(m / 60)} h ${m % 60} min` : `${m / 60} h`;
}
