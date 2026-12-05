// What the person chooses, in the shape the native side keeps (android/…/core/Config.kt: a contract,
// field for field), and the strict-mode rule "only stricter" mirrored from Policy.kt so the UI shows
// the forbidden choices disabled. The native side checks again: it is the one that refuses.
// No Vue here: node tests import it.

export type PlatformKey = 'instagram' | 'youtube' | 'tiktok' | 'facebook' | 'snapchat';

export interface Platform {
    key: PlatformKey;
    /** The app's name */
    app: string;
    /** What Shield blocks in it */
    what: string;
    icon: PlatformKey;
    /** A video opened on purpose may play there (the "Videos you open" choice; Platform.opens in Kotlin) */
    opens: boolean;
    /** What a person opens there, for the choice's row: "Reels you open" */
    opened: string;
}

export const PLATFORMS: readonly Platform[] = [
    { key: 'instagram', app: 'Instagram', what: 'Reels', icon: 'instagram', opens: true, opened: 'reel' },
    { key: 'youtube', app: 'YouTube', what: 'Shorts', icon: 'youtube', opens: false, opened: 'short' },
    { key: 'tiktok', app: 'TikTok', what: 'Video feeds', icon: 'tiktok', opens: true, opened: 'video' },
    { key: 'facebook', app: 'Facebook', what: 'Reels', icon: 'facebook', opens: true, opened: 'reel' },
    { key: 'snapchat', app: 'Snapchat', what: 'Spotlight', icon: 'snapchat', opens: false, opened: 'video' },
];

export interface AppRule {
    /** Block this app's short videos */
    on: boolean;
    /** Minutes allowed each day before blocking starts (0: none) */
    minutes: number;
    /** Block every short video, even one opened on purpose; false: only the feed and the swipe to the next */
    all: boolean;
}

export interface Schedule {
    always: boolean;
    /** Minutes of the day; `to` before `from` runs past midnight */
    from: number;
    to: number;
    /** 1 = Monday … 7 = Sunday (the day the hours start) */
    days: number[];
}

/** Hours of a mode: like Schedule, never "always" */
export interface ModeSchedule {
    from: number;
    to: number;
    days: number[];
}

/** Whole apps blocked from opening while the mode is on (Mode in Config.kt) */
export interface Mode {
    id: string;
    name: string;
    icon: ModeIcon;
    /** Package names */
    apps: string[];
    /** On by hand (or by a Beacon tag) */
    on: boolean;
    /** On during these hours too; null: no schedule */
    schedule: ModeSchedule | null;
}

export interface Config {
    enabled: boolean;
    apps: Record<PlatformKey, AppRule>;
    schedule: Schedule;
    friction: { apps: PlatformKey[]; seconds: number };
    modes: Mode[];
}

/** The icons a mode may take (Config.MODE_ICONS in Kotlin; names in icons.ts) */
export const MODE_ICONS = ['focus', 'work', 'sleep', 'school', 'book', 'sport', 'family', 'drive'] as const;
export type ModeIcon = (typeof MODE_ICONS)[number];
export const MAX_MODES = 20;
export const MAX_NAME = 30;

export const MAX_MINUTES = 240;
export const ALLOWANCE_PRESETS = [0, 5, 15, 30, 60];
export const WAIT_SECONDS = [5, 10, 20, 30];
export const DAY_NAMES = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];

export function defaultConfig(): Config {
    return {
        enabled: true,
        apps: Object.fromEntries(PLATFORMS.map((p) => [p.key, { on: true, minutes: 0, all: false }])) as Record<
            PlatformKey,
            AppRule
        >,
        schedule: { always: true, from: 9 * 60, to: 18 * 60, days: [1, 2, 3, 4, 5, 6, 7] },
        friction: { apps: [], seconds: 10 },
        modes: [],
    };
}

const asSchedule = (s: ModeSchedule): Schedule => ({ always: false, ...s });

/** Is the mode on at minute `m` of the week? Only while Shield is on and not paused (Modes.active). */
export function modeActive(c: Config, mode: Mode, now: number, m: number, pausedUntil: number): boolean {
    if (!c.enabled || now < pausedUntil) return false;
    return mode.on || (mode.schedule !== null && covers(asSchedule(mode.schedule), m));
}

/** Minute of the week (0 = Monday 00:00) of a time, in the phone's zone */
export function minuteOfWeek(t: number): number {
    const d = new Date(t);
    return ((d.getDay() + 6) % 7) * 1440 + d.getHours() * 60 + d.getMinutes();
}

/** Strict mode for modes: only tighter (Modes.loosens). */
export function modesLoosen(cur: Config, next: Config): string | null {
    for (const a of cur.modes) {
        const b = next.modes.find((x) => x.id === a.id);
        if (!b) return `Strict mode is on: ${a.name} can't be deleted.`;
        if (a.on && !b.on) return `Strict mode is on: ${a.name} stays on.`;
        if (!a.apps.every((p) => b.apps.includes(p))) return `Strict mode is on: apps can't leave ${a.name}.`;
        if (!a.schedule) continue;
        if (!b.schedule) return `Strict mode is on: ${a.name}'s schedule stays.`;
        if (!scheduleWithin(asSchedule(a.schedule), asSchedule(b.schedule)))
            return `Strict mode is on: ${a.name}'s schedule can only get longer.`;
    }
    return null;
}

export const cloneConfig = (c: Config): Config => JSON.parse(JSON.stringify(c)) as Config;

/** Is minute `m` of the week (0 = Monday 00:00) inside the schedule? (Schedule.covers in Kotlin) */
export function covers(s: Schedule, m: number): boolean {
    if (s.always) return true;
    if (!s.days.length || s.from === s.to) return false;
    const day = Math.floor(m / 1440) + 1;
    const min = m % 1440;
    if (s.from < s.to) return s.days.includes(day) && min >= s.from && min < s.to;
    const yesterday = day === 1 ? 7 : day - 1;
    return (s.days.includes(day) && min >= s.from) || (s.days.includes(yesterday) && min < s.to);
}

export function scheduleWithin(a: Schedule, b: Schedule): boolean {
    if (b.always) return true;
    for (let m = 0; m < 7 * 1440; m++) if (covers(a, m) && !covers(b, m)) return false;
    return true;
}

const label = (k: PlatformKey) => PLATFORMS.find((p) => p.key === k)?.app ?? k;

/** Null when `next` is at least as strict as `cur`, else what it would loosen (Policy.loosens). */
export function loosens(cur: Config, next: Config): string | null {
    if (cur.enabled && !next.enabled) return 'Strict mode is on: Shield stays on.';
    for (const p of PLATFORMS) {
        const a = cur.apps[p.key];
        const b = next.apps[p.key];
        if (a.on && !b.on) return `Strict mode is on: ${label(p.key)} stays blocked.`;
        if (a.on && b.minutes > a.minutes) return `Strict mode is on: ${label(p.key)}'s daily time can only go down.`;
        if (a.on && p.opens && a.all && !b.all) return `Strict mode is on: ${label(p.key)} keeps blocking every video.`;
    }
    if (!scheduleWithin(cur.schedule, next.schedule)) return 'Strict mode is on: the schedule can only get longer.';
    if (!cur.friction.apps.every((k) => next.friction.apps.includes(k)))
        return 'Strict mode is on: the wait screen stays on.';
    if (cur.friction.apps.length && next.friction.seconds < cur.friction.seconds)
        return 'Strict mode is on: the wait can only get longer.';
    return modesLoosen(cur, next);
}

/** "09:30" ↔ 570 */
export const toClock = (m: number) =>
    `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`;
export function fromClock(v: string): number | null {
    const m = /^(\d{1,2}):(\d{2})$/.exec(v);
    if (!m) return null;
    const h = Number(m[1]);
    const min = Number(m[2]);
    return h < 24 && min < 60 ? h * 60 + min : null;
}

/** "Every day", "Weekdays", "Mon, Wed" */
export function daysLabel(days: number[]): string {
    const d = [...days].sort();
    if (d.length === 7) return 'Every day';
    if (d.join() === '1,2,3,4,5') return 'Weekdays';
    if (d.join() === '6,7') return 'Weekends';
    if (!d.length) return 'No days';
    return d.map((n) => DAY_NAMES[n - 1]).join(', ');
}

export function scheduleLabel(s: Schedule | ModeSchedule): string {
    if ('always' in s && s.always) return 'Always';
    return `${toClock(s.from)} to ${toClock(s.to)}, ${daysLabel(s.days).toLowerCase()}`;
}

/** A new mode's id: short and random (kept by Beacon's tags) */
export function newModeId(): string {
    const b = new Uint8Array(6);
    crypto.getRandomValues(b);
    return Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('');
}

/** "No time", "15 min a day", "1 h a day" */
export function allowanceLabel(minutes: number): string {
    if (!minutes) return 'No time allowed';
    if (minutes % 60 === 0) return `${minutes / 60} h a day`;
    if (minutes > 60) return `${Math.floor(minutes / 60)} h ${minutes % 60} min a day`;
    return `${minutes} min a day`;
}
