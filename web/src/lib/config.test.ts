import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
    allowanceLabel,
    covers,
    defaultConfig,
    fromClock,
    loosens,
    modeActive,
    scheduleLabel,
    toClock,
    type Config,
} from './config.ts';
import { lastDays, minutesByDay, minutesText, totals } from './stats.ts';
import { backupName, makeBackup, parseBackup } from './backup.ts';

const edit = (c: Config, fn: (c: Config) => void) => {
    const n = JSON.parse(JSON.stringify(c)) as Config;
    fn(n);
    return n;
};

test('strict mode: "Block" for videos you open may be chosen, not undone', () => {
    const feed = defaultConfig();
    const all = edit(feed, (c) => (c.apps.instagram.all = true));
    assert.equal(loosens(feed, all), null);
    assert.match(loosens(all, feed)!, /Instagram keeps blocking every video/);
    // YouTube always blocks everything: the flag means nothing there
    const yt = edit(feed, (c) => (c.apps.youtube.all = true));
    assert.equal(loosens(yt, feed), null);
});

test('strict mode: only stricter changes pass (the same rule as Policy.kt)', () => {
    const cur = edit(defaultConfig(), (c) => (c.apps.instagram.minutes = 10));
    assert.equal(
        loosens(
            cur,
            edit(cur, (c) => (c.apps.instagram.minutes = 5))
        ),
        null
    );
    assert.match(
        loosens(
            cur,
            edit(cur, (c) => (c.apps.instagram.minutes = 15))
        )!,
        /can only go down/
    );
    assert.match(
        loosens(
            cur,
            edit(cur, (c) => (c.apps.youtube.on = false))
        )!,
        /YouTube stays blocked/
    );
    assert.match(
        loosens(
            cur,
            edit(cur, (c) => (c.enabled = false))
        )!,
        /stays on/
    );
    const hours = edit(cur, (c) =>
        Object.assign(c.schedule, { always: false, from: 18 * 60, to: 23 * 60, days: [1, 2, 3, 4, 5] })
    );
    assert.equal(
        loosens(
            hours,
            edit(hours, (c) => (c.schedule.from = 17 * 60))
        ),
        null
    );
    assert.equal(
        loosens(
            hours,
            edit(hours, (c) => (c.schedule.always = true))
        ),
        null
    );
    assert.ok(
        loosens(
            hours,
            edit(hours, (c) => (c.schedule.days = [1]))
        )
    );
    assert.ok(loosens(cur, hours));
    const wait = edit(cur, (c) => (c.friction = { apps: ['tiktok'], seconds: 20 }));
    assert.ok(
        loosens(
            wait,
            edit(wait, (c) => (c.friction.seconds = 10))
        )
    );
    assert.ok(
        loosens(
            wait,
            edit(wait, (c) => (c.friction.apps = []))
        )
    );
    assert.equal(
        loosens(
            wait,
            edit(wait, (c) => c.friction.apps.push('youtube'))
        ),
        null
    );
});

test('schedules past midnight belong to the day they start', () => {
    const s = { always: false, from: 22 * 60, to: 7 * 60, days: [5] };
    assert.ok(covers(s, 4 * 1440 + 23 * 60));
    assert.ok(covers(s, 5 * 1440 + 6 * 60));
    assert.ok(!covers(s, 5 * 1440 + 8 * 60));
    assert.equal(scheduleLabel(s), '22:00 to 07:00, fri');
    assert.equal(scheduleLabel({ ...s, days: [1, 2, 3, 4, 5] }), '22:00 to 07:00, weekdays');
});

test('labels and clock fields', () => {
    assert.equal(toClock(570), '09:30');
    assert.equal(fromClock('09:30'), 570);
    assert.equal(fromClock('25:00'), null);
    assert.equal(allowanceLabel(0), 'No time allowed');
    assert.equal(allowanceLabel(15), '15 min a day');
    assert.equal(allowanceLabel(120), '2 h a day');
    assert.equal(minutesText(75), '1 h 15 min');
});

test('stats add up per app and per day', () => {
    const days = {
        '2026-12-05': { instagram: { b: 2, ms: 90_000, o: 3 }, youtube: { b: 1, ms: 30_000, o: 1 } },
        '2026-12-04': { instagram: { b: 1, ms: 60_000, o: 1 } },
    };
    assert.deepEqual(lastDays('2026-12-05', 3), ['2026-12-05', '2026-12-04', '2026-12-03']);
    const t = totals(days, lastDays('2026-12-05', 7));
    assert.deepEqual(t.all, { blocks: 4, minutes: 3, opens: 5 });
    assert.equal(t.apps.instagram.minutes, 3); // 1.5 + 1 = 2.5, rounded
    assert.deepEqual(
        minutesByDay(days, lastDays('2026-12-05', 2)).map((d) => d.minutes),
        [1, 2]
    );
});

test('a backup reads back, other files are refused', () => {
    const c = edit(defaultConfig(), (x) => (x.apps.tiktok.minutes = 30));
    const b = makeBackup(c, undefined, new Date('2026-12-05T10:00:00Z'));
    assert.deepEqual(parseBackup(JSON.stringify(b)).config, c);
    assert.equal(parseBackup(JSON.stringify(b)).report, undefined);
    // The report's switch and time come back, a broken time falls back to 9:00
    const r = makeBackup(c, { on: true, minute: 8 * 60 + 30 });
    assert.deepEqual(parseBackup(JSON.stringify(r)).report, { on: true, minute: 510 });
    const odd = JSON.parse(JSON.stringify(r)) as { report: { minute: unknown } };
    odd.report.minute = 'soon';
    assert.deepEqual(parseBackup(JSON.stringify(odd)).report, { on: true, minute: 540 });
    assert.equal(backupName(new Date('2026-12-05T10:00:00Z')), 'shield-2026-12-05.json');
    assert.throws(() => parseBackup('nope'), /not a Shield backup/);
    assert.throws(() => parseBackup('{"app":"beacon"}'), /not a Shield backup/);
    assert.throws(() => parseBackup('{"app":"shield","version":2}'), /newer Shield/);
    const weird = parseBackup(
        '{"app":"shield","version":1,"config":{"apps":{"instagram":{"minutes":9999}},"friction":{"apps":["x","tiktok"],"seconds":7}}}'
    );
    assert.equal(weird.config.apps.instagram.minutes, 240);
    assert.deepEqual(weird.config.friction, { apps: ['tiktok'], seconds: 10 });
});

// ---- Modes ----

const night = (): Config =>
    edit(defaultConfig(), (c) =>
        c.modes.push({
            id: 'm1',
            name: 'Sleep',
            icon: 'sleep',
            apps: ['com.example.game', 'com.example.chat'],
            on: true,
            schedule: { from: 22 * 60, to: 7 * 60, days: [1, 2] },
        })
    );

test('modes: on by hand or by schedule, overnight too, only while Shield is on and not paused', () => {
    const c = edit(night(), (x) => (x.modes[0].on = false));
    const m = c.modes[0];
    assert.equal(modeActive(c, m, 0, 21 * 60 + 59, 0), false);
    assert.equal(modeActive(c, m, 0, 22 * 60, 0), true); // Monday 22:00
    assert.equal(modeActive(c, m, 0, 1440 + 6 * 60, 0), true); // Tuesday 06:00 belongs to Monday
    assert.equal(modeActive(c, m, 0, 2 * 1440 + 8 * 60, 0), false);
    const byHand = night();
    assert.equal(modeActive(byHand, byHand.modes[0], 0, 12 * 60, 0), true);
    assert.equal(modeActive(byHand, byHand.modes[0], 0, 12 * 60, 1000), false); // paused
    const off = edit(byHand, (x) => (x.enabled = false));
    assert.equal(modeActive(off, off.modes[0], 0, 12 * 60, 0), false);
});

test('strict mode: modes only tighten (the same rule as Modes.kt)', () => {
    const cur = night();
    assert.equal(
        loosens(
            cur,
            edit(cur, (c) => c.modes[0].apps.push('com.example.more'))
        ),
        null
    );
    assert.equal(
        loosens(
            cur,
            edit(cur, (c) => (c.modes[0].schedule!.days = [1, 2, 3]))
        ),
        null
    );
    assert.match(
        loosens(
            cur,
            edit(cur, (c) => (c.modes[0].on = false))
        )!,
        /Sleep stays on/
    );
    assert.match(
        loosens(
            cur,
            edit(cur, (c) => c.modes[0].apps.pop())
        )!,
        /can't leave Sleep/
    );
    assert.match(
        loosens(
            cur,
            edit(cur, (c) => (c.modes = []))
        )!,
        /can't be deleted/
    );
    assert.match(
        loosens(
            cur,
            edit(cur, (c) => (c.modes[0].schedule = null))
        )!,
        /schedule stays/
    );
    assert.match(
        loosens(
            cur,
            edit(cur, (c) => (c.modes[0].schedule!.to = 6 * 60))
        )!,
        /can only get longer/
    );
});

test('backup: modes come back; an old backup has none', () => {
    const c = night();
    assert.deepEqual(parseBackup(JSON.stringify(makeBackup(c))).config.modes, c.modes);
    const old = makeBackup(defaultConfig()) as unknown as { config: Record<string, unknown> };
    delete old.config.modes;
    assert.deepEqual(parseBackup(JSON.stringify(old)).config.modes, []);
    const broken = edit(c, (x) => {
        x.modes[0].apps.push('not a package');
        (x.modes[0] as { icon: string }).icon = 'rocket';
    });
    const back = parseBackup(JSON.stringify(makeBackup(broken))).config.modes[0];
    assert.equal(back.icon, 'focus');
    assert.deepEqual(back.apps, c.modes[0].apps);
});
