<script setup lang="ts">
// Stats: today or the last 7 days, from the native counters (blocks, short-video minutes, openings),
// in all and per app, and the week's minutes day by day.
import { computed, onMounted, ref } from 'vue';
import Icon from '@beedywool/kit/components/Icon.vue';
import StatTiles, { type Tile } from '@beedywool/kit/components/StatTiles.vue';
import ProgressBar from '@beedywool/kit/components/ProgressBar.vue';
import SkeletonBlock from '@beedywool/kit/components/SkeletonBlock.vue';
import M3Reveal from '@beedywool/kit/components/M3Reveal.vue';
import { PLATFORMS } from '@/lib/config';
import { Shield } from '@/lib/shield';
import { state } from '@/lib/state';
import { lastDays, minutesByDay, minutesText, totals, type Days } from '@/lib/stats';

const range = ref<'today' | 'week'>('today');
const data = ref<{ days: Days; today: string } | null>(null);

onMounted(async () => {
    data.value = await Shield.stats().catch(() => ({ days: {}, today: new Date().toISOString().slice(0, 10) }));
});

const keys = computed(() => (data.value ? lastDays(data.value.today, range.value === 'today' ? 1 : 7) : []));
const sum = computed(() => (data.value ? totals(data.value.days, keys.value) : null));
const tiles = computed<Tile[] | null>(() => {
    const t = sum.value;
    if (!t) return null;
    const when = range.value === 'today' ? 'Today' : 'Last 7 days';
    const cfg = state.status?.config;
    const blocking = cfg ? PLATFORMS.filter((p) => cfg.apps[p.key].on).length : 0;
    // Four tiles, 2 × 2: three in a row don't fit a 360 px phone's labels, and 3 + 1 leaves a hole
    return [
        { icon: 'block', label: 'Blocks', value: String(t.all.blocks), hint: when, hero: true },
        { icon: 'timer', label: 'Minutes', value: String(t.all.minutes), hint: 'Watched' },
        { icon: 'opens', label: 'Opens', value: String(t.all.opens), hint: 'App opens' },
        { icon: 'guard', label: 'Apps', value: `${blocking} of ${PLATFORMS.length}`, hint: 'Blocking now' },
    ];
});
const week = computed(() => (data.value ? minutesByDay(data.value.days, lastDays(data.value.today, 7)) : []));
const weekMax = computed(() => Math.max(1, ...week.value.map((d) => d.minutes)));
const dayName = (k: string) => new Date(`${k}T12:00:00Z`).toLocaleDateString('en-GB', { weekday: 'short' });

function appLine(k: (typeof PLATFORMS)[number]['key']) {
    const a = sum.value?.apps[k];
    if (!a) return '';
    const b = a.blocks === 1 ? '1 block' : `${a.blocks} blocks`;
    const o = a.opens === 1 ? 'opened once' : `opened ${a.opens} times`;
    return `${b}, ${minutesText(a.minutes)}, ${o}`;
}
</script>

<template>
    <div class="page">
        <div class="page-title">
            <h1>Stats</h1>
            <div class="acts">
                <div class="segmented" role="radiogroup" aria-label="Period">
                    <button
                        type="button"
                        role="radio"
                        class="st"
                        :class="{ on: range === 'today' }"
                        :aria-checked="range === 'today'"
                        @click="range = 'today'"
                    >
                        Today
                    </button>
                    <button
                        type="button"
                        role="radio"
                        class="st"
                        :class="{ on: range === 'week' }"
                        :aria-checked="range === 'week'"
                        @click="range = 'week'"
                    >
                        7 days
                    </button>
                </div>
            </div>
        </div>

        <div class="page-cols">
            <div class="col">
                <StatTiles title="In all" icon="stats" :tiles="tiles" :cols="2" />
                <section class="card stack">
                    <div class="card-head">
                        <Icon name="today" />
                        <h2>This week</h2>
                    </div>
                    <SkeletonBlock v-if="!data" kind="rows" :count="7" />
                    <ul v-else class="bars">
                        <li v-for="d in week" :key="d.day">
                            <span class="day">{{ dayName(d.day) }}</span>
                            <ProgressBar
                                :value="d.minutes"
                                :max="weekMax"
                                :label="`${dayName(d.day)}: ${minutesText(d.minutes)}`"
                            />
                            <span class="muted small v">{{ minutesText(d.minutes) }}</span>
                        </li>
                    </ul>
                    <M3Reveal :show="Boolean(data)">
                        <p class="muted small foot">Minutes of short videos watched.</p>
                    </M3Reveal>
                </section>
            </div>
            <div class="col">
                <section class="card stack">
                    <div class="card-head">
                        <Icon name="apps" />
                        <h2>By app</h2>
                    </div>
                    <SkeletonBlock v-if="!sum" kind="rows" :count="5" />
                    <div v-else class="linked">
                        <div v-for="p in PLATFORMS" :key="p.key" class="app-row">
                            <Icon :name="p.icon" :size="20" />
                            <div class="grow">
                                <div>{{ p.app }}</div>
                                <div class="muted small">{{ appLine(p.key) }}</div>
                            </div>
                        </div>
                    </div>
                </section>
            </div>
        </div>
    </div>
</template>

<style scoped>
.bars {
    list-style: none;
    margin: 0;
    padding: 0;
    display: flex;
    flex-direction: column;
    gap: 12px;
}
.bars li {
    display: grid;
    grid-template-columns: 40px 1fr 72px;
    align-items: center;
    gap: 12px;
}
.day {
    font-size: 13px;
    font-weight: 600;
}
.v {
    text-align: right;
    font-variant-numeric: tabular-nums;
}
.foot {
    margin: 0;
    padding-top: 12px;
}
.app-row {
    display: flex;
    align-items: center;
    gap: 14px;
    min-height: 64px;
    padding: 8px 14px;
    border-radius: var(--row-radius);
    background: var(--sch);
    color: var(--on-sv);
}
.app-row .grow > :first-child {
    color: var(--on-surface);
}
</style>
