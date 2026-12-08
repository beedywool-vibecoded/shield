// The bridge to Shield's native plugin (android/…/ShieldPlugin.kt). The native side keeps the
// settings and enforces strict mode; this side shows and edits them. In a browser (development,
// screenshots) the fake in shieldFake.ts stands in, so every page can be shown without a phone.
import { registerPlugin, type PluginListenerHandle } from '@capacitor/core';
import type { Config, ModeSchedule, PlatformKey } from './config';

export interface DayCounts {
    /** Blocks */
    b: number;
    /** Short-video time, ms */
    ms: number;
    /** Openings of the app */
    o: number;
}

export interface KeyInfo {
    uid: string;
    name: string;
    added: number;
}

export interface Status {
    config: Config;
    strict: {
        on: boolean;
        since: number;
        pinSet: boolean;
        keys: KeyInfo[];
        /** When the emergency unlock opens (0: not asked) */
        emergencyAt: number;
        /** Too many wrong PINs: no try before this */
        waitUntil: number;
        /** The PIN was typed in the last 5 minutes */
        unlocked: boolean;
        /** The timer's end (0: none): locked on until then */
        until: number;
        /** The weekly window strict mode is on in (null: none) */
        schedule: ModeSchedule | null;
        /** A timer or the schedule's window holds it on until then (0: not locked); no key tag ends it */
        lockedUntil: number;
    };
    pausedUntil: number;
    /** The phone's clock when this was read */
    now: number;
    /** Shield's accessibility service is on */
    service: boolean;
    /** Uninstall protection (device admin) is on */
    admin: boolean;
    nfc: { supported: boolean; enabled: boolean };
    today: Record<PlatformKey, DayCounts>;
    /** The names of the apps modes list, by package */
    appNames: Record<string, string>;
    /** Blocks today per mode id */
    modeBlocks: Record<string, number>;
    report: ReportStatus;
}

/** The screen-time report's settings and what it needs */
export interface ReportStatus {
    on: boolean;
    /** The Monday notification's time, minutes after midnight */
    minute: number;
    /** Usage access is granted */
    access: boolean;
    /** Notifications are allowed */
    notify: boolean;
    /** Last week ("2026-W49") while its report wasn't opened: Home's "Last week" card; '' otherwise */
    unseen: string;
}

/** One day's screen time as Shield keeps it (core/Usage.kt DaySummary) */
export interface DayUsage {
    /** Screen time, ms */
    t: number;
    /** Per local hour 0..23, ms */
    h: number[];
    /** Per app (package), ms: apps used a minute or more */
    a: Record<string, number>;
    /** The awake span: from, to (epoch ms; 0 when the screen never came on) */
    f: number;
    e: number;
    /** Screen on inside the awake span, ms */
    on: number;
}

export interface ReportData {
    /** Every kept day and today, by "2026-12-07" */
    days: Record<string, DayUsage>;
    today: string;
    /** The first day Shield knows ('' before the first read) */
    since: string;
    /** The apps' names, by package */
    labels: Record<string, string>;
    access: boolean;
}

/** One app of the phone, for the mode editor's list */
export interface PhoneApp {
    pkg: string;
    label: string;
    /** A PNG data URL ('' when the app has none) */
    icon: string;
}

/** Why a call failed: `code` for the app's logic, `message` written for people. */
export type ErrorCode =
    | 'pin'
    | 'wrong'
    | 'wait'
    | 'strict'
    | 'locked'
    | 'not_ready'
    | 'cancelled'
    | 'no_nfc'
    | 'nfc_off'
    | 'lost'
    | 'unsupported'
    | 'read_only'
    | 'too_big'
    | 'wrong_tag'
    | 'io';

export type ScanOp = { op: 'pair'; name: string } | { op: 'unlock' };

export interface ShieldPlugin {
    status(): Promise<Status>;
    /** Where Shield was sent, once: a key tag tapped with Shield closed (the tab, what's missing), the Monday notification (a path) */
    takeLaunch(): Promise<{ tab?: string; missing?: string; path?: string }>;
    /** Every day kept: { "2026-12-05": { instagram: { b, ms, o } } } and today's key */
    stats(): Promise<{ days: Record<string, Partial<Record<PlatformKey, DayCounts>>>; today: string }>;
    /** Rejects 'pin' (strict mode: type the PIN) or 'strict' (it would loosen) */
    setConfig(o: { config: Config }): Promise<Status>;
    pause(o: { minutes: number }): Promise<Status>;
    resume(): Promise<Status>;
    /** The phone's apps a mode may block, with their icons (only while the mode editor is open) */
    apps(): Promise<{ apps: PhoneApp[] }>;
    /** The screen-time report: turn on or off, the Monday notification's time */
    setReport(o: { on?: boolean; minute?: number }): Promise<Status>;
    openUsageAccess(): Promise<void>;
    /** Asks for notifications (Android 13+), or opens Shield's notification settings once refused */
    allowNotifications(): Promise<{ granted: boolean }>;
    /** The day summaries (missing days are read from Android first) */
    report(): Promise<ReportData>;
    /** The icons of the apps the report shows, PNG data URLs by package */
    reportIcons(o: { pkgs: string[] }): Promise<{ icons: Record<string, string> }>;
    /** A week's report was opened: Home's card goes */
    reportSeen(o: { week: string }): Promise<Status>;
    /** The report's image (a PNG data URL) to the clipboard or the share sheet */
    shareImage(o: { data: string; action: 'copy' | 'share' }): Promise<void>;
    /** Opens a 5-minute session for changes in strict mode; rejects 'wrong' or 'wait' */
    unlockPin(o: { pin: string }): Promise<Status>;
    setPin(o: { pin: string }): Promise<Status>;
    /** Rejects 'not_ready' with what is missing */
    strictOn(): Promise<Status>;
    emergency(o: { request: boolean }): Promise<Status>;
    /** Strict mode for `minutes` from now, locked until the end (a running timer only gets longer) */
    strictTimer(o: { minutes: number }): Promise<Status>;
    /** The weekly window strict mode turns on and off in (null: none); while on, only longer */
    strictSchedule(o: { schedule: ModeSchedule | null }): Promise<Status>;
    removeKey(o: { uid: string }): Promise<Status>;
    /** Waits for a tag: 'pair' writes a new key on it, 'unlock' turns strict mode off with a paired key */
    scan(o: ScanOp): Promise<{ status: Status; key?: KeyInfo }>;
    cancel(): Promise<void>;
    openAccessibility(): Promise<void>;
    requestAdmin(): Promise<void>;
    openNfcSettings(): Promise<void>;
    /** Shows the native block screen over the app (Settings → Block screen); `app` a platform key, default YouTube */
    showBlockScreen(o?: { app?: string }): Promise<void>;
    /** A mode switched on or off: the native full screen with its name, icon and number of apps */
    modeScreen(o: { name: string; on: boolean; icon: string; apps: number }): Promise<void>;
    /** The colors the UI shows, for Shield's native screens (block screen, wait screen) */
    setTheme(o: { mode: string; light: Record<string, string>; dark: Record<string, string> }): Promise<void>;
    saveFile(o: { name: string; text: string }): Promise<{ saved: boolean }>;
    openFile(): Promise<{ text: string | null }>;
    openUrl(o: { url: string }): Promise<void>;
    installApk(o: { url: string }): Promise<void>;
    /** While a scan waits: a wrong tag or one moved away too early (the wait goes on) */
    addListener(event: 'scanNote', fn: (e: { message: string }) => void): Promise<PluginListenerHandle>;
}

export const Shield = registerPlugin<ShieldPlugin>('Shield', {
    web: () => import('./shieldFake').then((m) => new m.FakeShield()),
});

/** The code and message of a rejected bridge call. */
export function bridgeError(e: unknown): { code: ErrorCode; message: string } {
    const err = e as { code?: string; message?: string };
    return { code: (err?.code ?? 'io') as ErrorCode, message: err?.message || 'Something went wrong. Try again.' };
}
