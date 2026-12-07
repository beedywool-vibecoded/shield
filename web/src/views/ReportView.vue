<script setup lang="ts">
// Report: the phone's screen time, week by week (ISO weeks, the last four) or one day, in Digital
// Wellbeing's four cards: screen time, screen balance, peak hours, top apps, each against last week
// (a day: the same weekday last week). The week and the day are in the address (?week=2026-W49&day=…),
// so the Monday notification and Home's card open the right one. Share makes the week's image.
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import Icon from '@beedywool/kit/components/Icon.vue';
import AppMark from '@beedywool/kit/components/AppMark.vue';
import SkeletonBlock from '@beedywool/kit/components/SkeletonBlock.vue';
import ShapeLoader from '@beedywool/kit/components/ShapeLoader.vue';
import { toast } from '@beedywool/kit/lib/ui';
import { Shield } from '@/lib/shield';
import { state } from '@/lib/state';
import { loadIcons, loadReport, report } from '@/lib/reportStore';
import {
    addDays,
    dayLabel,
    dayReport,
    dayShort,
    deltaText,
    duration,
    hourLabel,
    isoWeek,
    lastWeeks,
    mondayOfWeek,
    weekDays,
    weekday,
    weekKey,
    weekLabel,
    weekReport,
    type AppTime,
    type Balance,
} from '@/lib/report';
import { renderBento } from '@/lib/bento';
import ReportHeadline from '@/components/report/ReportHeadline.vue';
import WeekBars from '@/components/report/WeekBars.vue';
import HourBars from '@/components/report/HourBars.vue';
import PeakGrid from '@/components/report/PeakGrid.vue';
import AppIcon from '@/components/report/AppIcon.vue';
import ShareDialog from '@/components/report/ShareDialog.vue';

const route = useRoute();
const router = useRouter();
const rs = computed(() => state.status!.report);

onMounted(() => {
    if (rs.value.on && rs.value.access) void loadReport();
});
// Usage access granted in Android's settings: read the days as soon as Shield is back
watch(
    () => rs.value.on && rs.value.access,
    (ok) => ok && void loadReport()
);

const data = computed(() => report.data);
const localToday = () => {
    const t = Date.now();
    return new Date(t - new Date(t).getTimezoneOffset() * 60e3).toISOString().slice(0, 10);
};
const today = computed(() => data.value?.today ?? localToday());
const weeks = computed(() => lastWeeks(today.value, 4));

// The week: the address's, else last week while its report is new or on a Monday, else this week
const monday = computed(() => {
    const q = typeof route.query.week === 'string' ? mondayOfWeek(route.query.week) : null;
    if (q && weeks.value.includes(q)) return q;
    const unseen = rs.value.unseen ? mondayOfWeek(rs.value.unseen) : null;
    if (unseen && weeks.value.includes(unseen)) return unseen;
    // Monday: this week has barely started, last week is the one to read
    const n = weeks.value.length;
    return weekday(today.value) === 0 && n > 1 ? weeks.value[n - 2]! : weeks.value[n - 1]!;
});
const dayKey = computed(() => {
    const d = route.query.day;
    return typeof d === 'string' && weekDays(monday.value).includes(d) ? d : null;
});
const go = (week: string, day: string | null) =>
    void router.replace({ query: { week: weekKey(week), ...(day ? { day } : {}) } });

// The week chosen at first goes in the address: marking it seen (below) then doesn't move the page
if (typeof route.query.week !== 'string' || mondayOfWeek(route.query.week) !== monday.value)
    void router.replace({ query: { ...route.query, week: weekKey(monday.value) } });

// Opening a week's report: Home's "Last week" card goes
watch(
    () => route.query.week,
    (k) => {
        if (typeof k === 'string' && rs.value.on && rs.value.unseen === k)
            void Shield.reportSeen({ week: k })
                .then((s) => (state.status = s))
                .catch(() => {});
    },
    { immediate: true }
);

const week = computed(() => (data.value ? weekReport(data.value.days, monday.value) : null));
const day = computed(() => (data.value && dayKey.value ? dayReport(data.value.days, dayKey.value) : null));
const hasDay = (k: string) => !!data.value?.days[k];
const weekHasData = (m: string) => weekDays(m).some(hasDay);

const title = computed(() =>
    dayKey.value ? dayLabel(dayKey.value) : `Week ${isoWeek(monday.value).week} · ${weekLabel(monday.value)}`
);
/** "last week", or "last Monday" for a day */
const vs = computed(() => (dayKey.value ? `last ${dayLabel(dayKey.value).split(',')[0]}` : 'last week'));
const per = computed(() => (dayKey.value ? '' : ' a day'));

// The cards' numbers, week or day
const screen = computed(() => {
    if (day.value) return { ms: day.value.ms, delta: diff(day.value.ms, day.value.prevMs) };
    const w = week.value;
    return w ? { ms: w.avg, delta: diff(w.avg, w.prevAvg) } : null;
});
const balance = computed<{ cur: Balance | null; prev: Balance | null }>(() =>
    day.value
        ? { cur: day.value.balance, prev: day.value.prevBalance }
        : { cur: week.value?.balance ?? null, prev: week.value?.prevBalance ?? null }
);
const peak = computed(() =>
    day.value
        ? { p: day.value.peak, prev: day.value.prevPeak }
        : { p: week.value?.peak ?? null, prev: week.value?.prevPeak ?? null }
);
const apps = computed<AppTime[]>(() => (day.value ? day.value.apps : (week.value?.apps ?? [])));
const top3 = computed(() => apps.value.slice(0, 3));
const rest = computed(() => apps.value.slice(3, 10));
function diff(a: number | null, b: number | null) {
    return a == null || b == null ? null : a - b;
}

const peakRows = computed(() => {
    if (day.value) {
        const k = day.value.key;
        return [{ key: k, label: dayShort(k).charAt(0), name: dayLabel(k), hours: day.value.hours }];
    }
    return weekDays(monday.value).map((k, i) => ({
        key: k,
        label: dayShort(k).charAt(0),
        name: dayLabel(k),
        hours: week.value?.grid[i] ?? null,
    }));
});

const label = (pkg: string) => data.value?.labels[pkg] ?? pkg.split('.').pop() ?? pkg;
/** An app's change: "−12 min" on a tile, "−12 min vs last Wed" in the list */
const appDelta = (a: AppTime, long = true) => {
    if (a.prev == null) return 'New';
    const d = deltaText(a.ms - a.prev);
    if (!long) return d;
    const than = dayKey.value ? `last ${dayShort(dayKey.value)}` : 'last week';
    return d === 'Same' ? `Same as ${than}` : `${d} vs ${than}`;
};
watch(
    () => apps.value.slice(0, 10).map((a) => a.pkg),
    (pkgs) => pkgs.length && void loadIcons(pkgs),
    { immediate: true }
);

const clock = (t: number) => new Date(t).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });

// Share: the week's image, made first, then the preview
const shareOpen = ref(false);
const shareImg = ref('');
const sharing = ref(false);
async function share() {
    const w = week.value;
    if (!w || sharing.value) return;
    sharing.value = true;
    try {
        const top = w.apps.slice(0, 5);
        await loadIcons(top.map((a) => a.pkg));
        shareImg.value = await renderBento({
            title: `Week ${isoWeek(w.monday).week}`,
            range: weekLabel(w.monday),
            avg: w.avg,
            delta: diff(w.avg, w.prevAvg),
            days: w.days,
            top: top.map((a) => ({ label: label(a.pkg), icon: report.icons[a.pkg] ?? '', ms: a.ms })),
            grid: w.grid,
            peak: w.peak,
            balance: w.balance,
        });
        shareOpen.value = true;
    } catch {
        toast('The image could not be made.', true);
    } finally {
        sharing.value = false;
    }
}

const turnOnAccess = () => void Shield.openUsageAccess();
const prevWeekEnd = computed(() => addDays(monday.value, -1));
</script>

<template>
    <div class="page">
        <div class="page-title">
            <h1>Report</h1>
            <span class="muted">{{ rs.on ? title : 'Off' }}</span>
            <div v-if="rs.on && rs.access" class="acts">
                <button
                    v-tip="'Share the week'"
                    type="button"
                    class="icon-btn st"
                    aria-label="Share the week"
                    :disabled="!week?.avg || sharing"
                    @click="share"
                >
                    <ShapeLoader v-if="sharing" small />
                    <Icon v-else name="share" />
                </button>
            </div>
        </div>

        <section v-if="!rs.on" class="card">
            <div class="empty">
                <AppMark :size="72" />
                <h2>The report is off</h2>
                <p class="muted">Turn it on in Settings to see your screen time week by week.</p>
                <RouterLink to="/settings/general" class="btn btn-filled st">Open Settings</RouterLink>
            </div>
        </section>

        <section v-else-if="!rs.access" class="card note-card">
            <Icon name="usage" />
            <div class="grow">
                <div>Shield needs usage access.</div>
                <div class="small">Turn on Shield in the list that opens.</div>
            </div>
            <button type="button" class="btn btn-filled st" @click="turnOnAccess">Turn on</button>
        </section>

        <template v-else>
            <div class="pickers">
                <div class="segmented" role="radiogroup" aria-label="Week">
                    <button
                        v-for="m in weeks"
                        :key="m"
                        type="button"
                        role="radio"
                        class="st"
                        :class="{ on: m === monday }"
                        :aria-checked="m === monday"
                        :aria-label="`Week ${isoWeek(m).week}, ${weekLabel(m)}`"
                        :disabled="!!data && !weekHasData(m)"
                        @click="go(m, null)"
                    >
                        W{{ isoWeek(m).week }}
                    </button>
                </div>
                <div class="days" role="radiogroup" aria-label="Day" data-hscroll>
                    <button
                        type="button"
                        role="radio"
                        class="chip tap48 st"
                        :class="{ 'chip-outline': dayKey !== null }"
                        :aria-checked="dayKey === null"
                        @click="go(monday, null)"
                    >
                        Whole week
                    </button>
                    <button
                        v-for="k in weekDays(monday)"
                        :key="k"
                        type="button"
                        role="radio"
                        class="chip tap48 st"
                        :class="{ 'chip-outline': dayKey !== k }"
                        :aria-checked="dayKey === k"
                        :aria-label="dayLabel(k)"
                        :disabled="!!data && !hasDay(k)"
                        @click="go(monday, k)"
                    >
                        {{ dayShort(k) }} {{ Number(k.slice(8)) }}
                    </button>
                </div>
            </div>

            <div class="page-cols">
                <div class="col">
                    <section class="card stack">
                        <div class="card-head">
                            <Icon name="phone" />
                            <h2>Screen time</h2>
                        </div>
                        <SkeletonBlock v-if="!data" kind="rows" :count="4" />
                        <template v-else-if="screen && screen.ms != null">
                            <ReportHeadline
                                :value="duration(screen.ms)"
                                :unit="dayKey ? '' : 'a day'"
                                :delta="screen.delta"
                                :vs="vs"
                                :per="per"
                            />
                            <HourBars v-if="day" :hours="day.hours" :peak="day.peak?.hour ?? null" />
                            <WeekBars v-else-if="week" :days="week.days" :avg="week.avg" @pick="go(monday, $event)" />
                        </template>
                        <p v-else class="muted small none">No screen time for these days.</p>
                    </section>

                    <section class="card stack">
                        <div class="card-head">
                            <Icon name="balance" />
                            <h2>Screen balance</h2>
                        </div>
                        <SkeletonBlock v-if="!data" kind="rows" :count="2" />
                        <template v-else-if="balance.cur">
                            <ReportHeadline
                                :value="duration(balance.cur.off)"
                                :unit="dayKey ? 'screen off' : 'screen off a day'"
                                :delta="balance.prev ? balance.cur.off - balance.prev.off : null"
                                :vs="vs"
                                :per="per"
                            />
                            <div class="bal">
                                <div
                                    class="bal-bar"
                                    role="img"
                                    :aria-label="`Screen on ${duration(balance.cur.on)}, off ${duration(balance.cur.off)}`"
                                >
                                    <span class="on" :style="{ flexGrow: balance.cur.on }" />
                                    <span class="off" :style="{ flexGrow: balance.cur.off }" />
                                </div>
                                <div class="bal-keys small">
                                    <span><i class="k on" />On {{ duration(balance.cur.on) }}</span>
                                    <span><i class="k off" />Off {{ duration(balance.cur.off) }}</span>
                                    <span v-if="day?.awake" class="muted"
                                        >Awake {{ clock(day.awake.from) }} to {{ clock(day.awake.to) }}</span
                                    >
                                    <span v-else class="muted">While awake</span>
                                </div>
                            </div>
                        </template>
                        <p v-else class="muted small none">No screen time for these days.</p>
                    </section>
                </div>

                <div class="col">
                    <section class="card stack">
                        <div class="card-head">
                            <Icon name="clock" />
                            <h2>Peak hours</h2>
                        </div>
                        <SkeletonBlock v-if="!data" kind="rows" :count="3" />
                        <template v-else-if="peak.p">
                            <ReportHeadline
                                :value="`${hourLabel(peak.p.hour)} – ${hourLabel((peak.p.hour + 1) % 24)}`"
                                :unit="`${duration(peak.p.ms)}${per}`"
                                :delta="peak.prev == null ? null : peak.p.ms - peak.prev"
                                :vs="vs"
                                :per="per"
                            />
                            <PeakGrid :rows="peakRows" :peak="peak.p.hour" />
                        </template>
                        <p v-else class="muted small none">No screen time for these days.</p>
                    </section>

                    <section class="card stack">
                        <div class="card-head">
                            <Icon name="apps" />
                            <h2>Top apps</h2>
                        </div>
                        <SkeletonBlock v-if="!data" kind="rows" :count="4" />
                        <template v-else-if="apps.length">
                            <div class="top3" :style="{ '--n': top3.length }">
                                <div v-for="a in top3" :key="a.pkg" class="top">
                                    <AppIcon :src="report.icons[a.pkg] ?? ''" :label="label(a.pkg)" :size="48" />
                                    <div class="t ellipsis">{{ label(a.pkg) }}</div>
                                    <div class="v">{{ duration(a.ms) }}</div>
                                    <div class="muted small d">{{ appDelta(a, false) }}</div>
                                </div>
                            </div>
                            <div v-if="rest.length" class="linked">
                                <div v-for="a in rest" :key="a.pkg" class="list-row">
                                    <AppIcon :src="report.icons[a.pkg] ?? ''" :label="label(a.pkg)" :size="32" />
                                    <div class="grow">
                                        <div class="ellipsis">{{ label(a.pkg) }}</div>
                                        <div class="muted small ellipsis">{{ appDelta(a) }}</div>
                                    </div>
                                    <span class="v">{{ duration(a.ms) }}</span>
                                </div>
                            </div>
                        </template>
                        <p v-else class="muted small none">No apps used these days.</p>
                    </section>
                </div>
            </div>
            <p v-if="data && data.since && data.since > prevWeekEnd" class="muted small foot">
                Shield knows your screen time from {{ dayLabel(data.since) }}.
            </p>
            <ShareDialog v-model="shareOpen" :image="shareImg" :title="title" />
        </template>
    </div>
</template>

<style scoped>
.pickers {
    display: flex;
    flex-direction: column;
    gap: 12px;
}
.days {
    display: flex;
    gap: 8px;
    overflow-x: auto;
    scrollbar-width: none;
}
.days > .chip {
    flex: none;
    height: 32px;
    padding: 0 12px;
    font-size: 13px;
    border: 1px solid transparent;
    cursor: pointer;
}
.days > .chip.chip-outline {
    border-color: var(--outline-v);
}
.days > .chip:disabled {
    opacity: 0.38;
    cursor: default;
}
.none,
.foot {
    margin: 0;
}
/* Screen balance: one bar, on in primary, off in its container */
.bal {
    display: flex;
    flex-direction: column;
    gap: 10px;
}
.bal-bar {
    display: flex;
    gap: 3px;
    height: 16px;
}
.bal-bar > span {
    flex-basis: 0;
    border-radius: 4px;
    transition: flex-grow 420ms var(--ease-decel);
}
.bal-bar > span:first-child {
    border-radius: 8px 4px 4px 8px;
}
.bal-bar > span:last-child {
    border-radius: 4px 8px 8px 4px;
}
.on {
    background: var(--primary);
}
.off {
    background: var(--secc);
}
.bal-keys {
    display: flex;
    flex-wrap: wrap;
    gap: 4px 16px;
}
.bal-keys > span {
    display: inline-flex;
    align-items: center;
    gap: 6px;
}
.k {
    display: inline-block;
    width: 12px;
    height: 12px;
    border-radius: 3px;
}
/* Top apps: the first three as tiles (as many columns as apps, so no hole), the rest a linked list */
.top3 {
    display: grid;
    grid-template-columns: repeat(var(--n), minmax(0, 1fr));
    gap: 10px;
}
.top {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 6px;
    padding: 14px 8px 12px;
    border-radius: 12px;
    background: var(--sch);
    text-align: center;
    min-width: 0;
}
.top .t {
    max-width: 100%;
    font-weight: 600;
    font-size: 14px;
}
.top .d {
    font-size: 12px;
}
.v {
    font-variant-numeric: tabular-nums;
    font-weight: 500;
    white-space: nowrap;
}
.list-row > .v {
    color: var(--on-surface);
}
</style>
