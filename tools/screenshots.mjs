// Screenshots of every page and dialog, from the built web app in Chromium with the fake bridge
// (web/src/lib/shieldFake.ts) standing in for the phone. One browser, one page at a time.
//   cd web && npm run build && npx vite preview --port 4173 &
//   PW_MODULES=<a node_modules with playwright-core> node tools/screenshots.mjs http://localhost:4173 screenshots/0.1.1/all
// Each shot is also measured (tools/spacing.mjs): misses are printed, every check goes to <out>/spacing.json.
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { chromiumPath, loadChromium } from '../node_modules/@beedywool/kit/tools/browser.mjs';
import { spacing } from './spacing.mjs';

const BASE = process.argv[2] ?? 'http://localhost:4173';
const OUT = process.argv[3] ?? 'screenshots/all';
mkdirSync(OUT, { recursive: true });

const now = Date.now();
const KEYS = [
    { uid: '04:A2:3B:91:C2:5E:01', name: 'Keyring', added: now - 9 * 86400e3 },
    { uid: '04:A2:3B:91:C2:5E:02', name: 'Spare in the drawer', added: now - 2 * 86400e3 },
];
const apps = (minutes = {}) =>
    Object.fromEntries(
        ['instagram', 'youtube', 'tiktok', 'facebook', 'snapchat'].map((k) => [
            k,
            { on: k !== 'snapchat', minutes: minutes[k] ?? 0, all: k === 'tiktok' },
        ])
    );
const CONFIG = {
    enabled: true,
    apps: apps({ youtube: 15, facebook: 5 }),
    schedule: { always: true, from: 9 * 60, to: 18 * 60, days: [1, 2, 3, 4, 5, 6, 7] },
    friction: { apps: ['instagram'], seconds: 10 },
};
const READY = { pin: '1234', keys: KEYS, on: false, since: 0, emergencyAt: 0 };
const STRICT = { ...READY, on: true, since: now - 3 * 86400e3 };

const { chromium } = await loadChromium();
const browser = await chromium.launch({ executablePath: chromiumPath() });
let n = 0;

/** A fresh context: the fake's state (merged over its defaults), light or dark, phone or wide. */
async function open({ width = 360, height = 780, dark = false, state = {}, fake = {} } = {}) {
    const ctx = await browser.newContext({
        viewport: { width, height },
        deviceScaleFactor: 2,
        hasTouch: width < 760,
        isMobile: width < 760,
        colorScheme: dark ? 'dark' : 'light',
    });
    await ctx.addInitScript(
        ([state, fake, dark]) => {
            if (!sessionStorage.getItem('seeded')) {
                sessionStorage.setItem('seeded', '1');
                localStorage.removeItem('shieldFake');
                localStorage.setItem('shield.mode', dark ? 'dark' : 'light');
            }
            window.shieldFake = { state, auto: null, keyTag: true, ...fake };
        },
        [{ config: CONFIG, ...state }, fake, dark]
    );
    return ctx.newPage();
}
const settle = (p, ms = 700) => p.waitForTimeout(ms);
async function shot(p, name, full = true) {
    n++;
    const file = join(OUT, `${String(n).padStart(2, '0')}-${name}.png`);
    await p.screenshot({ path: file, fullPage: full });
    console.log(file);
    // Every shot is measured too (tools/spacing.mjs): paddings, gaps, rows against design.md
    await spacing(p, `${String(n).padStart(2, '0')}-${name}`, OUT);
}
/** Logs the corners and gaps of every visible linked list's rows (20 20 6 6, 6, 6 6 20 20; 2 px apart). */
async function corners(p, label) {
    const lists = await p.evaluate(() =>
        [...document.querySelectorAll('.linked')]
            .filter((l) => l.getClientRects().length)
            .map((l) => {
                const rows = [...l.children];
                return rows.map((r, i) => {
                    const cs = getComputedStyle(r);
                    const gap = i
                        ? Math.round(r.getBoundingClientRect().top - rows[i - 1].getBoundingClientRect().bottom)
                        : 0;
                    const radii = [
                        cs.borderTopLeftRadius,
                        cs.borderTopRightRadius,
                        cs.borderBottomRightRadius,
                        cs.borderBottomLeftRadius,
                    ];
                    return `${radii.map((x) => parseFloat(x)).join(' ')}${i ? ` gap ${gap}` : ''}`;
                });
            })
    );
    for (const l of lists) console.log(`${label}: ${l.join(' | ')}`);
}
async function go(p, path) {
    await p.goto(BASE + path);
    await p.waitForSelector('.page');
    await settle(p);
}
const tap = (p) => p.evaluate(() => window.shieldFake.tap());
const dlg = (p) => p.locator('dialog[open]').last();

// Home: first run (no accessibility), normal, paused, strict
let p = await open({ state: { service: false } });
await go(p, '/');
await shot(p, 'home-no-access-360');
await p.context().close();

p = await open();
await go(p, '/');
await shot(p, 'home-360');
await corners(p, 'what to block');
await p.getByRole('button', { name: /Pause 5 minutes/ }).click();
await settle(p, 900);
await shot(p, 'home-paused-360');
await p.context().close();

for (const [w, h, dark, tag] of [
    [360, 780, true, 'dark-360'],
    [1200, 800, false, '1200'],
]) {
    p = await open({ width: w, height: h, dark });
    await go(p, '/');
    await shot(p, `home-${tag}`);
    await p.context().close();
}

p = await open({ state: { strict: STRICT, admin: true } });
await go(p, '/');
await shot(p, 'home-strict-360');
await p.context().close();

// Limits
p = await open();
await go(p, '/limits');
await shot(p, 'limits-360');
await corners(p, 'limits');
await p.getByRole('radio', { name: 'Set hours' }).click();
await settle(p, 900);
await shot(p, 'limits-hours-360');
await p.context().close();

for (const [w, h, dark, tag] of [
    [360, 780, true, 'dark-360'],
    [1200, 900, false, '1200'],
]) {
    p = await open({ width: w, height: h, dark });
    await go(p, '/limits');
    await shot(p, `limits-${tag}`);
    await p.context().close();
}

// Strict: a change asks for the PIN first
p = await open({ state: { strict: STRICT, admin: true } });
await go(p, '/limits');
await shot(p, 'limits-strict-360');
// Stricter is allowed, after the PIN: a wait screen for YouTube too
await p.getByRole('switch', { name: 'YouTube' }).click();
await settle(p);
await shot(p, 'pin-dialog-360', false);
await dlg(p).getByLabel('PIN').fill('0000');
await dlg(p).getByRole('button', { name: 'Continue' }).click();
await settle(p);
await shot(p, 'pin-wrong-360', false);
await dlg(p).getByRole('button', { name: 'Cancel' }).click();
await settle(p);
await p.context().close();

// Stats
p = await open();
await go(p, '/stats');
await shot(p, 'stats-today-360');
await p.getByRole('radio', { name: '7 days' }).click();
await settle(p, 900);
await shot(p, 'stats-week-360');
await corners(p, 'stats');
await p.context().close();
for (const [w, h, dark, tag] of [
    [360, 780, true, 'dark-360'],
    [1200, 900, false, '1200'],
]) {
    p = await open({ width: w, height: h, dark });
    await go(p, '/stats');
    await shot(p, `stats-${tag}`);
    await p.context().close();
}

// Settings, every tab (General is the kit's; Strict, Access, Backup are Shield's)
const TABS = ['general', 'strict', 'access', 'backup'];
p = await open();
for (const t of TABS) {
    await go(p, `/settings/${t}`);
    await settle(p, 1200);
    await shot(p, `settings-${t}-new-360`);
}
// Strict: nothing set up, then the PIN and a key tag, then strict mode
await go(p, '/settings/strict');
await settle(p, 1200);
await p.getByRole('button', { name: 'Set', exact: true }).click();
await settle(p);
await dlg(p).getByLabel('PIN', { exact: true }).fill('1234');
await dlg(p).getByLabel('Again').fill('1234');
await settle(p, 300);
await shot(p, 'new-pin-dialog-360', false);
await dlg(p).getByRole('button', { name: 'Save' }).click();
await settle(p);
await p.getByRole('button', { name: /Add/ }).first().click();
await settle(p);
await dlg(p).getByLabel('Name').fill('Keyring');
await settle(p, 300);
await shot(p, 'pair-dialog-360', false);
await dlg(p).getByRole('button', { name: 'Continue' }).click();
await settle(p);
await shot(p, 'hold-key-pair-360', false);
await tap(p);
await settle(p, 900);
await shot(p, 'settings-key-paired-360');
await corners(p, 'key tags');
await p.getByRole('button', { name: /Remove Keyring/ }).click();
await settle(p);
await shot(p, 'remove-key-confirm-360', false);
await dlg(p).getByRole('button', { name: 'Cancel' }).click();
await settle(p);
await p.getByRole('button', { name: /Turn on strict mode/ }).click();
await settle(p);
await shot(p, 'strict-on-confirm-360', false);
await p.context().close();

p = await open({ state: { strict: STRICT, admin: true } });
await go(p, '/settings/strict');
await settle(p, 1500);
await shot(p, 'settings-strict-360');
await p.getByRole('button', { name: /Turn off with a key tag/ }).click();
await settle(p);
await shot(p, 'hold-key-unlock-360', false);
await dlg(p).getByRole('button', { name: 'Cancel' }).click();
await settle(p);
await p.getByRole('button', { name: 'Lost your key?' }).click();
await settle(p);
await shot(p, 'emergency-confirm-360', false);
await dlg(p)
    .getByRole('button', { name: /Start|Unlock|Continue/ })
    .last()
    .click();
await settle(p, 1200);
await shot(p, 'settings-emergency-360');
await p.context().close();

// A key tag tapped with Shield closed, uninstall protection off: the Strict tab says so
for (const [dark, tag] of [
    [false, '360'],
    [true, 'dark-360'],
]) {
    p = await open({
        dark,
        state: { strict: READY, admin: false },
        fake: { launch: { tab: 'strict', missing: 'admin' } },
    });
    await go(p, '/');
    await settle(p, 1500);
    await shot(p, `settings-strict-tag-missing-${tag}`);
    await p.context().close();
}

for (const [w, h, dark, tag] of [
    [360, 780, false, '360'],
    [360, 780, true, 'dark-360'],
    [1200, 900, false, '1200'],
    [1200, 900, true, 'dark-1200'],
]) {
    p = await open({ width: w, height: h, dark, state: { strict: READY, admin: true } });
    for (const t of TABS) {
        await go(p, `/settings/${t}`);
        await settle(p, 1200);
        await shot(p, `settings-${t}-${tag}`);
    }
    await p.context().close();
}

await browser.close();
