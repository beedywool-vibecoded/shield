// The app's id and name are written in a few places: they must agree.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { APP, NAV, nav } from './app.ts';

const read = (path: string) => readFileSync(new URL(path, import.meta.url), 'utf8');

test('the page title and the Capacitor config carry the name', () => {
    assert.match(read('../index.html'), new RegExp(`<title>${APP.name}</title>`));
    const cap = read('../capacitor.config.ts');
    assert.match(cap, new RegExp(`appName: '${APP.name}'`));
    assert.match(cap, /appId: 'casa\.mignon\.shield'/);
});

test('every section fits the bottom bar: no hub', () => {
    assert.ok(NAV.length <= 4);
});

test('with the report, four sections stay in the bar and the hub holds Settings', () => {
    const n = nav(true);
    assert.equal(n.length, 5);
    assert.equal(n.filter((s) => s.mobile !== false).length, 4);
    assert.equal(n.find((s) => s.mobile === false)?.to, '/settings');
    assert.equal(nav(false), NAV);
});

test('no service worker in the Capacitor app', () => {
    assert.match(read('./main.ts'), /pwa: false/);
});

test('the native rules file is versioned', () => {
    const rules = JSON.parse(read('../../android/app/src/main/assets/rules.json')) as { version: number };
    assert.ok(Number.isInteger(rules.version) && rules.version >= 1);
});
