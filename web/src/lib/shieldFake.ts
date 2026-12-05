// The browser's stand-in for the native plugin, so every page works in development and in the
// screenshots without a phone. It keeps its state in localStorage ("shieldFake") and applies the
// same strict-mode rules as the native side (config.ts mirrors Policy.kt). The screenshot script
// sets `window.shieldFake` before the app starts: the state, whether a tag touches by itself.
import { WebPlugin } from '@capacitor/core';
import { defaultConfig, loosens, PLATFORMS, type Config, type PlatformKey } from './config';
import type { DayCounts, KeyInfo, PhoneApp, ScanOp, ShieldPlugin, Status } from './shield';

interface FakeState {
    config: Config;
    strict: { on: boolean; since: number; pin: string | null; keys: KeyInfo[]; emergencyAt: number };
    pausedUntil: number;
    service: boolean;
    admin: boolean;
    nfc: { supported: boolean; enabled: boolean };
    days: Record<string, Partial<Record<PlatformKey, DayCounts>>>;
    /** Blocks today per mode id */
    modeBlocks?: Record<string, number>;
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
            })
        ) as Status;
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
