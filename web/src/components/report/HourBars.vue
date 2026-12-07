<script setup lang="ts">
// One day's screen time hour by hour: 24 bars on a scale of an hour, the busiest in the primary color.
import { duration, hourLabel } from '@/lib/report';

const props = defineProps<{ hours: number[]; peak: number | null }>();
const pct = (ms: number) => `${Math.min(100, (ms / 3600e3) * 100)}%`;
const label = (h: number) => `${hourLabel(h)}: ${duration(props.hours[h] ?? 0)}`;
</script>

<template>
    <div class="hbars">
        <div class="plot" role="list" aria-label="Screen time by hour">
            <span class="grid" style="bottom: 100%"><span class="small muted">60 min</span></span>
            <span class="grid" style="bottom: 50%"><span class="small muted">30 min</span></span>
            <span v-for="(ms, h) in hours" :key="h" class="col" role="listitem" :aria-label="label(h)">
                <span class="bar" :class="{ top: h === peak }" :style="{ height: pct(ms) }" />
            </span>
        </div>
        <div class="ticks small muted" aria-hidden="true">
            <span v-for="h in [0, 6, 12, 18]" :key="h" :style="{ left: `${(h / 24) * 100}%` }">{{ h }}</span>
        </div>
    </div>
</template>

<style scoped>
.hbars {
    display: flex;
    flex-direction: column;
    padding-top: 10px;
    gap: 6px;
    padding-right: 44px;
}
.plot {
    position: relative;
    height: 168px;
    display: grid;
    grid-template-columns: repeat(24, 1fr);
    gap: 2px;
    border-bottom: 1px solid var(--outline-v);
}
.grid {
    position: absolute;
    left: 0;
    right: -44px;
    border-top: 1px solid var(--sch);
}
.grid > span {
    position: absolute;
    right: 0;
    top: -9px;
    line-height: 1;
    font-size: 11px;
    background: var(--sc);
    padding-left: 4px;
}
.col {
    position: relative;
    display: flex;
    align-items: flex-end;
}
.bar {
    width: 100%;
    border-radius: 4px 4px 1px 1px;
    background: color-mix(in srgb, var(--primary) 55%, var(--sch));
    transition: height 420ms var(--ease-decel);
}
.bar.top {
    background: var(--primary);
}
.ticks {
    position: relative;
    height: 18px;
}
.ticks > span {
    position: absolute;
    font-size: 11px;
}
</style>
