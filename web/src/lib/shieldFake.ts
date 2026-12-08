// The browser's stand-in for the native plugin, so every page works in development and in the
// screenshots without a phone. It keeps its state in localStorage ("shieldFake") and applies the
// same strict-mode rules as the native side (config.ts mirrors Policy.kt). The screenshot script
// sets `window.shieldFake` before the app starts: the state, whether a tag touches by itself.
import { WebPlugin } from '@capacitor/core';
import { defaultConfig, loosens, PLATFORMS, type Config, type ModeSchedule, type PlatformKey } from './config';
import type { DayCounts, DayUsage, KeyInfo, PhoneApp, ReportData, ScanOp, ShieldPlugin, Status } from './shield';
import { addDays, mondayOf, weekKey } from './report';

interface FakeState {
    config: Config;
    strict: {
        on: boolean;
        since: number;
        pin: string | null;
        keys: KeyInfo[];
        emergencyAt: number;
        until?: number;
        schedule?: ModeSchedule | null;
    };
    pausedUntil: number;
    service: boolean;
    admin: boolean;
    nfc: { supported: boolean; enabled: boolean };
    days: Record<string, Partial<Record<PlatformKey, DayCounts>>>;
    /** Blocks today per mode id */
    modeBlocks?: Record<string, number>;
    /** The screen-time report's settings and permissions */
    report?: { on: boolean; minute: number; access: boolean; notify: boolean; seenWeek: string };
}

/** A pretend phone's apps (package, name, the hue of its stand-in icon) */
export const FAKE_APPS: [string, string, number][] = [
    ['com.android.chrome', 'Chrome', 210],
    ['com.google.android.gm', 'Gmail', 0],
    ['com.google.android.apps.maps', 'Maps', 130],
    ['com.whatsapp', 'WhatsApp', 140],
    ['com.instagram.android', 'Instagram', 320],
    ['com.google.android.youtube', 'YouTube', 0],
    ['com.reddit.frontpage', 'Reddit', 20],
    ['com.twitter.android', 'X', 220],
    ['com.netflix.mediaclient', 'Netflix', 355],
    ['com.spotify.music', 'Spotify', 140],
    ['com.supercell.clashroyale', 'Clash Royale', 45],
    ['com.king.candycrushsaga', 'Candy Crush Saga', 290],
    ['com.slack', 'Slack', 280],
    ['com.microsoft.teams', 'Teams', 245],
    ['com.amazon.mShop.android.shopping', 'Amazon Shopping', 35],
    ['com.duolingo', 'Duolingo', 95],
];

/** A stand-in app icon: a tinted rounded square with the first letter (the browser has no app icons) */
function fakeIcon(label: string, hue: number): string {
    const c = document.createElement('canvas');
    c.width = c.height = 96;
    const g = c.getContext('2d');
    if (!g) return '';
    g.fillStyle = `hsl(${hue} 55% 55%)`;
    g.beginPath();
    g.roundRect(4, 4, 88, 88, 26);
    g.fill();
    g.fillStyle = 'white';
    g.font = '600 46px sans-serif';
    g.textAlign = 'center';
    g.textBaseline = 'middle';
    g.fillText(label.charAt(0), 48, 52);
    return c.toDataURL('image/png');
}

interface FakeControl {
    state?: Partial<FakeState>;
    /** Milliseconds before a pretend tag touches by itself; null: wait for tap() */
    auto?: number | null;
    /** The tag that touches is a paired key (unlock) */
    keyTag?: boolean;
    /** Where a key tag sent Shield at start (KeyActivity): `{ tab: 'strict', missing: 'admin' }` */
    launch?: { tab?: string; missing?: string };
    tap?: () => void;
}

declare global {
    interface Window {
        shieldFake?: FakeControl;
    }
}

class CodedError extends Error {
    constructor(
        message: string,
        public code: string
    ) {
        super(message);
    }
}

const dayKey = (t: number) => new Date(t).toISOString().slice(0, 10);

export function sampleDays(now = Date.now()): FakeState['days'] {
    const days: FakeState['days'] = {};
    for (let i = 0; i < 7; i++) {
        const d = dayKey(now - i * 86400e3);
        days[d] = {
            instagram: { b: 6 - (i % 3), ms: (14 - i) * 60e3, o: 9 - (i % 4) },
            youtube: { b: 3 + (i % 2), ms: ((i * 5) % 13) * 60e3, o: 5 },
            tiktok: { b: i % 3, ms: 0, o: 2 },
            facebook: { b: 1, ms: 2 * 60e3, o: 3 },
            snapchat: { b: i % 2, ms: 60e3, o: 7 },
        };
    }
    return days;
}

/** The phone's local date, "2026-12-07" */
const localDay = (t = Date.now()) => new Date(t - new Date(t).getTimezoneOffset() * 60e3).toISOString().slice(0, 10);

/** A small deterministic noise in 0..1 per day and salt, so the fake week looks the same in every shot */
function noise(k: string, salt: number): number {
    let h = 2166136261 ^ salt;
    for (const c of k) h = Math.imul(h ^ c.charCodeAt(0), 16777619);
    return ((h >>> 0) % 1000) / 1000;
}

// Minutes per hour of a usual day (a morning look, lunch, the evening's peak), and the apps' shares
const HOURS = [6, 2, 0, 0, 0, 0, 0, 10, 14, 6, 5, 4, 16, 12, 5, 4, 6, 8, 12, 20, 26, 34, 30, 18];
const SHARES: [string, number][] = [
    ['com.instagram.android', 26],
    ['com.google.android.youtube', 20],
    ['com.whatsapp', 15],
    ['com.android.chrome', 10],
    ['com.reddit.frontpage', 8],
    ['com.spotify.music', 6],
    ['com.google.android.gm', 4],
    ['com.netflix.mediaclient', 4],
    ['com.google.android.apps.maps', 3],
    ['com.twitter.android', 3],
    ['com.duolingo', 1],
];

/** Five weeks of day summaries up to now: a little less each week, weekends heavier */
export function sampleUsage(now = Date.now()): Record<string, DayUsage> {
    const today = localDay(now);
    const out: Record<string, DayUsage> = {};
    const midnight = new Date(now);
    midnight.setHours(0, 0, 0, 0);
    const doneToday = (now - midnight.getTime()) / 3600e3;
    for (let i = 34; i >= 0; i--) {
        const k = addDays(today, -i);
        const wd = (new Date(`${k}T12:00:00Z`).getUTCDay() + 6) % 7;
        const scale = (1 + i * 0.012) * (wd >= 5 ? 1.18 : 1) * (0.85 + noise(k, 1) * 0.3);
        const h = HOURS.map((m, hour) => {
            if (i === 0 && hour >= doneToday) return 0;
            return Math.round(Math.min(58, m * scale * (0.7 + noise(k, hour + 7) * 0.6)) * 60e3);
        });
        const t = h.reduce((a, b) => a + b, 0);
        const sum = SHARES.reduce((a, [, w]) => a + w, 0);
        const a: Record<string, number> = {};
        for (const [pkg, w] of SHARES) {
            const ms = Math.round((t * w * (0.7 + noise(k, w) * 0.6)) / sum);
            if (ms >= 60e3) a[pkg] = ms;
        }
        const day0 = new Date(`${k}T00:00:00`).getTime();
        const f = day0 + (6.8 + noise(k, 3)) * 3600e3;
        const e = i === 0 ? now : day0 + (23 + noise(k, 4) * 0.8) * 3600e3;
        out[k] = { t, h, a, f, e, on: Math.round(Math.min(e - f, t * 1.22)) };
    }
    return out;
}

export class FakeShield extends WebPlugin implements ShieldPlugin {
    private s: FakeState;
    private ctl: FakeControl;
    private pending: { resolve: () => void; reject: (e: Error) => void } | null = null;
    private sessionUntil = 0;

    constructor() {
        super();
        this.ctl = window.shieldFake ?? {};
        const saved = localStorage.getItem('shieldFake');
        const base: FakeState = {
            config: defaultConfig(),
            strict: { on: false, since: 0, pin: null, keys: [], emergencyAt: 0 },
            pausedUntil: 0,
            service: true,
            admin: false,
            nfc: { supported: true, enabled: true },
            days: sampleDays(),
        };
        this.s = saved ? (JSON.parse(saved) as FakeState) : { ...base, ...this.ctl.state };
        // A state from before modes has none
        this.s.config.modes ??= [];
        this.ctl.tap = () => {
            const p = this.pending;
            this.pending = null;
            p?.resolve();
        };
        window.shieldFake = this.ctl;
    }

    private save() {
        localStorage.setItem('shieldFake', JSON.stringify(this.s));
    }

    private settle() {
        const st = this.s.strict;
        if (st.on && st.emergencyAt && st.emergencyAt <= Date.now()) Object.assign(st, { on: false, emergencyAt: 0 });
    }

    async takeLaunch() {
        const l = this.ctl.launch ?? {};
        this.ctl.launch = undefined;
        return l;
    }
    async status(): Promise<Status> {
        this.settle();
        const now = Date.now();
        const today = this.s.days[dayKey(now)] ?? {};
        const st = this.s.strict;
        return JSON.parse(
            JSON.stringify({
                config: this.s.config,
                strict: {
                    on: st.on,
                    since: st.since,
                    pinSet: st.pin !== null,
                    keys: st.keys,
                    emergencyAt: st.emergencyAt,
                    waitUntil: 0,
                    unlocked: now < this.sessionUntil,
                    until: st.until ?? 0,
                    schedule: st.schedule ?? null,
                    lockedUntil: st.on && (st.until ?? 0) > now ? (st.until ?? 0) : 0,
                },
                pausedUntil: this.s.pausedUntil,
                now,
                service: this.s.service,
                admin: this.s.admin,
                nfc: this.s.nfc,
                today: Object.fromEntries(PLATFORMS.map((p) => [p.key, today[p.key] ?? { b: 0, ms: 0, o: 0 }])),
                appNames: Object.fromEntries(
                    FAKE_APPS.filter(([pkg]) => this.s.config.modes.some((m) => m.apps.includes(pkg))).map(
                        ([pkg, label]) => [pkg, label]
                    )
                ),
                modeBlocks: this.s.modeBlocks ?? {},
                report: this.reportStatus(),
            })
        ) as Status;
    }

    private get rep() {
        this.s.report ??= { on: false, minute: 9 * 60, access: false, notify: false, seenWeek: '' };
        return this.s.report;
    }

    private reportStatus(): Status['report'] {
        const r = this.rep;
        const last = weekKey(addDays(mondayOf(localDay()), -7));
        return {
            on: r.on,
            minute: r.minute,
            access: r.access,
            notify: r.notify,
            unseen: r.on && r.access && r.seenWeek !== last ? last : '',
        };
    }

    async setReport(o: { on?: boolean; minute?: number }) {
        Object.assign(
            this.rep,
            o.on === undefined ? {} : { on: o.on },
            o.minute === undefined ? {} : { minute: o.minute }
        );
        this.save();
        return this.status();
    }
    async openUsageAccess() {
        this.rep.access = true;
        this.save();
    }
    async allowNotifications() {
        this.rep.notify = true;
        this.save();
        return { granted: true };
    }
    async report(): Promise<ReportData> {
        // Android takes a moment to read the week
        await new Promise((r) => setTimeout(r, 250));
        const access = this.rep.access;
        return {
            days: access ? sampleUsage() : {},
            today: localDay(),
            since: access ? addDays(localDay(), -34) : '',
            labels: Object.fromEntries(FAKE_APPS.map(([pkg, label]) => [pkg, label])),
            access,
        };
    }
    async reportIcons(o: { pkgs: string[] }) {
        const icons: Record<string, string> = {};
        for (const [pkg, label, hue] of FAKE_APPS) if (o.pkgs.includes(pkg)) icons[pkg] = fakeIcon(label, hue);
        return { icons };
    }
    async reportSeen(o: { week: string }) {
        if (o.week > this.rep.seenWeek) this.rep.seenWeek = o.week;
        this.save();
        return this.status();
    }
    /** The browser: the image as a download (a copy too, where the browser lets a page write images) */
    async shareImage(o: { data: string; action: 'copy' | 'share' }) {
        if (o.action === 'copy' && navigator.clipboard && 'ClipboardItem' in window) {
            const blob = await (await fetch(o.data)).blob();
            await navigator.clipboard.write([new ClipboardItem({ 'image/png': blob })]);
            return;
        }
        const a = document.createElement('a');
        a.href = o.data;
        a.download = 'shield-week.png';
        a.click();
    }

    async stats() {
        return { days: JSON.parse(JSON.stringify(this.s.days)) as FakeState['days'], today: dayKey(Date.now()) };
    }

    async apps(): Promise<{ apps: PhoneApp[] }> {
        // The phone takes a moment to draw the icons
        await new Promise((r) => setTimeout(r, 300));
        const apps = FAKE_APPS.map(([pkg, label, hue]) => ({ pkg, label, icon: fakeIcon(label, hue) }));
        return { apps: apps.sort((a, b) => a.label.localeCompare(b.label)) };
    }

    private unlocked() {
        if (this.s.strict.on && Date.now() >= this.sessionUntil) throw new CodedError('Enter your PIN.', 'pin');
    }

    async setConfig(o: { config: Config }) {
        this.unlocked();
        if (this.s.strict.on) {
            const why = loosens(this.s.config, o.config);
            if (why) throw new CodedError(why, 'strict');
        }
        this.s.config = JSON.parse(JSON.stringify(o.config)) as Config;
        this.save();
        return this.status();
    }

    async pause(o: { minutes: number }) {
        if (this.s.strict.on) throw new CodedError('Strict mode is on: no pause.', 'strict');
        this.s.pausedUntil = Date.now() + o.minutes * 60e3;
        this.save();
        return this.status();
    }

    async resume() {
        this.s.pausedUntil = 0;
        this.save();
        return this.status();
    }

    async unlockPin(o: { pin: string }) {
        if (o.pin !== this.s.strict.pin) throw new CodedError('Wrong PIN.', 'wrong');
        this.sessionUntil = Date.now() + 5 * 60e3;
        return this.status();
    }

    async setPin(o: { pin: string }) {
        if (!/^\d{4,8}$/.test(o.pin)) throw new CodedError('The PIN must be 4 to 8 digits.', 'io');
        this.unlocked();
        this.s.strict.pin = o.pin;
        this.save();
        return this.status();
    }

    async strictTimer(o: { minutes: number }) {
        const st = this.s.strict;
        if (!st.pin) throw new CodedError('Set a PIN first.', 'not_ready');
        if (!this.s.service) throw new CodedError('Turn on Shield in Accessibility first.', 'not_ready');
        const now = Date.now();
        st.until = Math.max(st.until ?? 0, now + o.minutes * 60_000);
        if (!st.on) Object.assign(st, { on: true, since: now, emergencyAt: 0 });
        this.s.config.enabled = true;
        this.s.pausedUntil = 0;
        this.save();
        return this.status();
    }
    async strictSchedule(o: { schedule: ModeSchedule | null }) {
        const st = this.s.strict;
        if (o.schedule && !st.pin) throw new CodedError('Set a PIN first.', 'not_ready');
        if (st.on && st.schedule && !o.schedule)
            throw new CodedError('Strict mode is on: its schedule stays.', 'strict');
        st.schedule = o.schedule;
        this.save();
        return this.status();
    }
    async strictOn() {
        const st = this.s.strict;
        if (!st.pin) throw new CodedError('Set a PIN first.', 'not_ready');
        if (!st.keys.length) throw new CodedError('Pair a key tag first.', 'not_ready');
        if (!this.s.service) throw new CodedError('Turn on Shield in Accessibility first.', 'not_ready');
        Object.assign(st, { on: true, since: Date.now(), emergencyAt: 0 });
        this.s.config.enabled = true;
        this.s.pausedUntil = 0;
        this.sessionUntil = 0;
        this.save();
        return this.status();
    }

    async emergency(o: { request: boolean }) {
        const st = this.s.strict;
        if (o.request && st.on && !st.emergencyAt) st.emergencyAt = Date.now() + 24 * 3600e3;
        if (!o.request) st.emergencyAt = 0;
        this.save();
        return this.status();
    }

    async removeKey(o: { uid: string }) {
        if (this.s.strict.on) throw new CodedError("Strict mode is on: key tags can't change.", 'strict');
        this.s.strict.keys = this.s.strict.keys.filter((k) => k.uid !== o.uid);
        this.save();
        return this.status();
    }

    async scan(o: ScanOp) {
        if (!this.s.nfc.enabled) throw new CodedError('NFC is off.', 'nfc_off');
        await new Promise<void>((resolve, reject) => {
            this.pending = { resolve, reject };
            const auto = this.ctl.auto === undefined ? 1500 : this.ctl.auto;
            if (auto !== null) setTimeout(() => this.pending && this.ctl.tap?.(), auto);
        });
        if (o.op === 'pair') {
            const n = this.s.strict.keys.length + 1;
            const key = {
                uid: `04:A2:3B:91:C2:5E:${String(n).padStart(2, '0')}`,
                name: o.name || `Key ${n}`,
                added: Date.now(),
            };
            this.s.strict.keys.push(key);
            this.save();
            return { status: await this.status(), key };
        }
        if (this.ctl.keyTag === false) throw new CodedError("This tag isn't one of your keys.", 'wrong_tag');
        Object.assign(this.s.strict, { on: false, since: 0, emergencyAt: 0 });
        this.save();
        return { status: await this.status() };
    }

    async cancel() {
        const p = this.pending;
        this.pending = null;
        p?.reject(new CodedError('Cancelled.', 'cancelled'));
    }

    async openAccessibility() {
        this.s.service = true;
        this.save();
    }
    async requestAdmin() {
        this.s.admin = true;
        this.save();
    }
    async openNfcSettings() {
        this.s.nfc.enabled = true;
        this.save();
    }
    /** The block screen is native: the browser has nothing to show */
    async showBlockScreen() {}
    async modeScreen() {}
    async setTheme() {}
    async saveFile(o: { name: string; text: string }) {
        const a = document.createElement('a');
        a.href = URL.createObjectURL(new Blob([o.text], { type: 'application/json' }));
        a.download = o.name;
        a.click();
        URL.revokeObjectURL(a.href);
        return { saved: true };
    }
    async openFile(): Promise<{ text: string | null }> {
        return new Promise((resolve) => {
            const input = document.createElement('input');
            input.type = 'file';
            input.accept = 'application/json,.json';
            input.onchange = async () => resolve({ text: (await input.files?.[0]?.text()) ?? null });
            input.click();
        });
    }
    async openUrl(o: { url: string }) {
        window.open(o.url, '_blank', 'noopener');
    }
    async installApk(o: { url: string }) {
        window.open(o.url, '_blank', 'noopener');
    }
}
