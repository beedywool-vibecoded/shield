// Shield's part of the kit's jump scan and alignment check (node_modules/@beedywool/kit/tools): the
// port of `vite preview` (web/, fake bridge), the pages and interactions to play, the toolbars and
// dialogs to measure (docs/design.md in the kit, "Jump scan" and "Toolbars on one centre line").
//   cd web && npm run build && npx vite preview --port 4173
//   npm run jumpscan -- http://localhost:4173 [--only limits-hours] [--dialogs]
//   npm run aligncheck -- http://localhost:4173
const setHours = (p) => p.getByRole('radio', { name: 'Set hours' });
const setPin = (p) => p.getByRole('button', { name: 'Set', exact: true });

export default {
    port: 4173,

    jumpscan: ({ BASE, wait, settle, click, snap, closeDialog }) => ({
        scenarios: [
            { name: 'home', path: '/', run: async () => {} },
            {
                name: 'home-pause',
                path: '/',
                run: async (p) => {
                    await click(p, p.getByRole('button', { name: /Pause 5 minutes/ }));
                    await settle(p);
                },
            },
            {
                name: 'limits-hours',
                path: '/limits',
                run: async (p) => {
                    await click(p, setHours(p));
                    await settle(p);
                    await snap(p, 'open');
                },
            },
            { name: 'stats', path: '/stats', run: async (p) => p.mouse.wheel(0, 1600).then(() => settle(p)) },
            {
                name: 'settings-pin',
                path: '/settings',
                run: async (p) => {
                    await click(p, setPin(p));
                    await settle(p);
                    await snap(p, 'open');
                    await closeDialog(p);
                },
            },
            {
                name: 'dialogs',
                path: '/',
                opt: 'dialogs',
                timeoutMs: 120000,
                run: async (p) => {
                    await p.goto(BASE + '/settings', { waitUntil: 'load' });
                    await p.evaluate(() => (window.__sampling = true));
                    await wait(p, 1500);
                    await setPin(p)
                        .click()
                        .catch(() => {});
                    await wait(p, 1000);
                    await p.keyboard.press('Escape');
                    await wait(p, 600);
                },
            },
        ],
    }),

    aligncheck: () => ({
        pages: ['/', '/limits', '/stats', '/settings'],
        toolbars: ['.card-head', '.page-title'],
        dialogs: [{ name: 'new-pin', path: '/settings', open: (p) => setPin(p).click() }],
        componentDialogs: [],
    }),
};
