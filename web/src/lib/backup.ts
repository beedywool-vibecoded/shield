// The backup file (Settings → General → Backup): Shield's settings in one JSON file, modes too (by
// package name), and the screen-time report's switch and time (not its days). Key tags, the PIN and strict mode stay on the phone (a key belongs to its tag).
// Importing goes through the same door as any change: in strict mode it needs the PIN and may only
// make Shield stricter.
// No Vue here: node tests import it.
import {
    defaultConfig,
    MAX_MODES,
    MAX_NAME,
    MODE_ICONS,
    PLATFORMS,
    WAIT_SECONDS,
    MAX_MINUTES,
    type Config,
    type Mode,
    type ModeIcon,
    type PlatformKey,
} from './config.ts';

/** The screen-time report's settings (its day summaries stay on the phone) */
export interface ReportBackup {
    on: boolean;
    /** The Monday notification's time, minutes after midnight */
    minute: number;
}

export interface Backup {
    app: 'shield';
    version: 1;
    saved: string;
    config: Config;
    /** Older backups have none */
    report?: ReportBackup;
}

export function makeBackup(config: Config, report?: ReportBackup, now = new Date()): Backup {
    return { app: 'shield', version: 1, saved: now.toISOString(), config, ...(report ? { report } : {}) };
}

const isObj = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null && !Array.isArray(v);
const keys = PLATFORMS.map((p) => p.key) as string[];
const PACKAGE = /^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$/;
const num = (v: unknown, d: number, lo: number, hi: number) =>
    typeof v === 'number' && Number.isFinite(v) ? Math.min(hi, Math.max(lo, Math.round(v))) : d;
const dayList = (v: unknown, d: number[]) =>
    Array.isArray(v) ? v.filter((x): x is number => Number.isInteger(x) && x >= 1 && x <= 7) : d;

/** The modes of a backup (older backups have none); the phone drops apps it never blocks. */
function parseModes(v: unknown): Mode[] {
    if (!Array.isArray(v)) return [];
    const out: Mode[] = [];
    for (const m of v) {
        if (!isObj(m)) continue;
        const id = typeof m.id === 'string' ? m.id.trim().slice(0, 40) : '';
        const name = typeof m.name === 'string' ? m.name.trim().slice(0, MAX_NAME) : '';
        if (!id || !name || out.some((x) => x.id === id)) continue;
        const s = isObj(m.schedule) ? m.schedule : null;
        out.push({
            id,
            name,
            icon: (MODE_ICONS as readonly string[]).includes(m.icon as string) ? (m.icon as ModeIcon) : MODE_ICONS[0],
            apps: [
                ...new Set(
                    (Array.isArray(m.apps) ? m.apps : []).filter(
                        (a): a is string => typeof a === 'string' && PACKAGE.test(a)
                    )
                ),
            ],
            on: m.on === true,
            schedule: s
                ? {
                      from: num(s.from, 9 * 60, 0, 1439),
                      to: num(s.to, 18 * 60, 0, 1439),
                      days: dayList(s.days, [1, 2, 3, 4, 5, 6, 7]),
                  }
                : null,
        });
    }
    return out.slice(0, MAX_MODES);
}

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
            days: dayList(s.days, base.schedule.days),
        },
        friction: {
            apps: (Array.isArray(f.apps) ? f.apps : []).filter((k): k is PlatformKey => keys.includes(k as string)),
            seconds: WAIT_SECONDS.find((n) => n >= (typeof f.seconds === 'number' ? f.seconds : 10)) ?? 30,
        },
        modes: parseModes(c.modes),
    };
    const r = isObj(data.report) ? data.report : null;
    return {
        app: 'shield',
        version: 1,
        saved: typeof data.saved === 'string' ? data.saved : '',
        config,
        ...(r ? { report: { on: r.on === true, minute: num(r.minute, 9 * 60, 0, 1439) } } : {}),
    };
}

/** The backup's file name: shield-2026-12-05.json */
export const backupName = (now = new Date()) => `shield-${now.toISOString().slice(0, 10)}.json`;
