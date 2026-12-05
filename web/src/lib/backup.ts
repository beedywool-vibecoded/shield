// The backup file (Settings → General → Backup): Shield's settings in one JSON file. Key tags, the
// PIN and strict mode stay on the phone (a key belongs to its tag). Importing goes through the same
// door as any change: in strict mode it needs the PIN and may only make Shield stricter.
// No Vue here: node tests import it.
import { defaultConfig, PLATFORMS, WAIT_SECONDS, MAX_MINUTES, type Config, type PlatformKey } from './config.ts';

export interface Backup {
    app: 'shield';
    version: 1;
    saved: string;
    config: Config;
}

export function makeBackup(config: Config, now = new Date()): Backup {
    return { app: 'shield', version: 1, saved: now.toISOString(), config };
}

const isObj = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null && !Array.isArray(v);
const keys = PLATFORMS.map((p) => p.key) as string[];

/** Reads a backup file's text; throws an Error with a message for people when it isn't one. */
export function parseBackup(text: string): Backup {
    let data: unknown;
    try {
        data = JSON.parse(text);
    } catch {
        throw new Error('This file is not a Shield backup.');
    }
    if (!isObj(data) || data.app !== 'shield') throw new Error('This file is not a Shield backup.');
    if (data.version !== 1) throw new Error('This backup comes from a newer Shield. Update first.');
    if (!isObj(data.config)) throw new Error('This backup is damaged.');
    const c = data.config;
    const base = defaultConfig();
    const apps = isObj(c.apps) ? c.apps : {};
    const s = isObj(c.schedule) ? c.schedule : {};
    const f = isObj(c.friction) ? c.friction : {};
    const num = (v: unknown, d: number, lo: number, hi: number) =>
        typeof v === 'number' && Number.isFinite(v) ? Math.min(hi, Math.max(lo, Math.round(v))) : d;
    const config: Config = {
        enabled: c.enabled !== false,
        apps: Object.fromEntries(
            PLATFORMS.map((p) => {
                const a = isObj(apps[p.key]) ? (apps[p.key] as Record<string, unknown>) : {};
                return [p.key, { on: a.on !== false, minutes: num(a.minutes, 0, 0, MAX_MINUTES), all: a.all === true }];
            })
        ) as Config['apps'],
        schedule: {
            always: s.always !== false,
            from: num(s.from, base.schedule.from, 0, 1439),
            to: num(s.to, base.schedule.to, 0, 1439),
            days: Array.isArray(s.days)
                ? s.days.filter((d): d is number => Number.isInteger(d) && d >= 1 && d <= 7)
                : base.schedule.days,
        },
        friction: {
            apps: (Array.isArray(f.apps) ? f.apps : []).filter((k): k is PlatformKey => keys.includes(k as string)),
            seconds: WAIT_SECONDS.find((n) => n >= (typeof f.seconds === 'number' ? f.seconds : 10)) ?? 30,
        },
    };
    return { app: 'shield', version: 1, saved: typeof data.saved === 'string' ? data.saved : '', config };
}

/** The backup's file name: shield-2026-12-05.json */
export const backupName = (now = new Date()) => `shield-${now.toISOString().slice(0, 10)}.json`;
