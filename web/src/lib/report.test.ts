import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
    bucket,
    dayReport,
    deltaText,
    duration,
    lastWeeks,
    mondayOf,
    mondayOfWeek,
    weekKey,
    weekLabel,
    weekReport,
    type UsageDays,
} from './report.ts';
import type { DayUsage } from './shield';

const MIN = 60e3;
const day = (t: number, apps: Record<string, number> = {}, hour = 21, awake = [0, 0, 0]): DayUsage => {
    const h = Array(24).fill(0);
    h[hour] = t;
    return { t, h, a: apps, f: awake[0], e: awake[1], on: awake[2] };
};

test('ISO weeks start on Monday, and their keys match the native side', () => {
    assert.equal(mondayOf('2026-12-06'), '2026-11-30');
    assert.equal(mondayOf('2026-12-07'), '2026-12-07');
    assert.equal(weekKey('2026-12-06'), '2026-W49');
    assert.equal(weekKey('2027-01-01'), '2026-W53');
    assert.equal(weekKey('2027-01-04'), '2027-W01');
    assert.equal(mondayOfWeek('2026-W49'), '2026-11-30');
    assert.equal(mondayOfWeek('2027-W01'), '2027-01-04');
    assert.equal(mondayOfWeek('2026-W60'), null);
    assert.equal(mondayOfWeek('nope'), null);
    assert.deepEqual(lastWeeks('2026-12-07'), ['2026-11-16', '2026-11-23', '2026-11-30', '2026-12-07']);
});

test('week labels', () => {
    assert.equal(weekLabel('2026-11-30'), 'Nov 30 – Dec 6');
    assert.equal(weekLabel('2026-12-07'), 'Dec 7 – 13');
});

test('durations and changes', () => {
    assert.equal(duration(167 * MIN), '2 h 47 min');
    assert.equal(duration(120 * MIN), '2 h');
    assert.equal(duration(20e3), '0 min');
    assert.equal(deltaText(-12 * MIN), '−12 min');
    assert.equal(deltaText(65 * MIN), '+1 h 5 min');
    assert.equal(deltaText(10e3), 'Same');
    assert.deepEqual(
        [0, 14, 15, 44, 45, 70].map((m) => bucket(m * MIN)),
        [0, 0, 1, 2, 3, 3]
    );
});

test('a week averages the days with data and compares to last week', () => {
    const days: UsageDays = {
        // Last week: two days, 3 h each
        '2026-11-23': day(180 * MIN, { chat: 60 * MIN }),
        '2026-11-24': day(180 * MIN),
        // This week: three days
        '2026-11-30': day(150 * MIN, { chat: 100 * MIN, video: 50 * MIN }, 21, [1000, 1000 + 600 * MIN, 150 * MIN]),
        '2026-12-01': day(120 * MIN, { video: 120 * MIN }, 8),
        '2026-12-02': day(180 * MIN, { chat: 30 * MIN }),
    };
    const w = weekReport(days, '2026-11-30');
    assert.equal(w.key, '2026-W49');
    assert.equal(w.avg, 150 * MIN);
    assert.equal(w.prevAvg, 180 * MIN);
    assert.deepEqual(
        w.days.map((d) => d.ms),
        [150 * MIN, 120 * MIN, 180 * MIN, null, null, null, null]
    );
    // Monday's usual: this Monday and last (150 and 180)
    assert.equal(w.days[0].usual, 165 * MIN);
    assert.equal(w.days[3].usual, null);
    // Peak: 21:00 averages (150 + 180) / 3 = 110 min a day
    assert.deepEqual(w.peak, { hour: 21, ms: 110 * MIN });
    assert.equal(w.prevPeak, 180 * MIN);
    assert.deepEqual(w.balance, { on: 150 * MIN, off: 450 * MIN });
    assert.equal(w.prevBalance, null);
    assert.deepEqual(w.apps, [
        { pkg: 'video', ms: 170 * MIN, prev: 0 },
        { pkg: 'chat', ms: 130 * MIN, prev: 60 * MIN },
    ]);
    assert.equal(w.grid[3], null);
});

test('a day compares to the same weekday last week', () => {
    const days: UsageDays = {
        '2026-11-23': day(100 * MIN, { chat: 100 * MIN }, 9),
        '2026-11-30': day(70 * MIN, { chat: 70 * MIN }, 9, [5000, 5000 + 300 * MIN, 70 * MIN]),
    };
    const d = dayReport(days, '2026-11-30');
    assert.equal(d.ms, 70 * MIN);
    assert.equal(d.prevMs, 100 * MIN);
    assert.deepEqual(d.peak, { hour: 9, ms: 70 * MIN });
    assert.equal(d.prevPeak, 100 * MIN);
    assert.deepEqual(d.awake, { from: 5000, to: 5000 + 300 * MIN });
    assert.deepEqual(d.apps, [{ pkg: 'chat', ms: 70 * MIN, prev: 100 * MIN }]);
    const empty = dayReport(days, '2026-12-01');
    assert.equal(empty.ms, null);
    assert.equal(empty.peak, null);
    assert.deepEqual(empty.apps, []);
});
