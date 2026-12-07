<script setup lang="ts">
// The week's screen time, a bar per day (Monday first), the week's average as a dashed line, and
// behind each bar the usual for that weekday (its average over the last 4 weeks), striped. A bar
// opens its day.
import { computed } from 'vue';
import { dayLabel, dayShort, duration, type WeekDay } from '@/lib/report';

const props = defineProps<{ days: WeekDay[]; avg: number | null }>();
const emit = defineEmits<{ pick: [key: string] }>();

// The scale: whole hours above the highest bar, average or usual
const top = computed(() => {
    const max = Math.max(1, props.avg ?? 0, ...props.days.map((d) => Math.max(d.ms ?? 0, d.usual ?? 0)));
    return Math.ceil(max / 3600e3) * 3600e3;
});
const pct = (ms: number | null) => `${Math.min(100, ((ms ?? 0) / top.value) * 100)}%`;
const label = (d: WeekDay) =>
    `${dayLabel(d.key)}: ${d.ms == null ? 'no data' : duration(d.ms)}${d.usual != null ? `, usually ${duration(d.usual)}` : ''}`;
</script>

<template>
    <div class="wbars">
        <div class="plot">
            <span class="grid" style="bottom: 100%"
                ><span class="small muted">{{ duration(top) }}</span></span
            >
            <span class="grid" style="bottom: 50%"
                ><span class="small muted">{{ duration(top / 2) }}</span></span
            >
            <button
                v-for="d in days"
                :key="d.key"
                type="button"
                class="col st"
                :disabled="d.ms == null"
                :aria-label="label(d)"
                @click="emit('pick', d.key)"
            >
                <span v-if="d.usual != null" class="usual" :style="{ height: pct(d.usual) }" />
                <span class="bar" :style="{ height: d.ms == null ? '0%' : pct(d.ms) }" />
            </button>
            <span v-if="avg != null" class="avg" :style="{ bottom: pct(avg) }" aria-hidden="true" />
        </div>
        <div class="days" aria-hidden="true">
            <span v-for="d in days" :key="d.key" class="small">{{ dayShort(d.key) }}</span>
        </div>
        <div class="legend small muted">
            <span><i class="key-avg" />Average</span>
            <span><i class="key-usual" />Usual for the day</span>
        </div>
    </div>
</template>

<style scoped>
.wbars {
    display: flex;
    flex-direction: column;
    padding-top: 10px;
    gap: 8px;
}
.plot {
    position: relative;
    height: 168px;
    display: grid;
    grid-template-columns: repeat(7, 1fr);
    gap: 6px;
    padding-right: 44px;
    border-bottom: 1px solid var(--outline-v);
}
.grid {
    position: absolute;
    left: 0;
    right: 0;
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
    justify-content: center;
    align-items: flex-end;
    padding: 0;
    border: none;
    background: none;
    cursor: pointer;
    border-radius: 8px 8px 0 0;
}
.col:disabled {
    cursor: default;
}
.usual {
    position: absolute;
    bottom: 0;
    width: 100%;
    max-width: 40px;
    border-radius: 10px 10px 0 0;
    background: repeating-linear-gradient(
        -45deg,
        color-mix(in srgb, var(--primary) 28%, transparent) 0 4px,
        color-mix(in srgb, var(--primary) 10%, transparent) 4px 9px
    );
    transition: height 420ms var(--ease-decel);
}
.bar {
    position: relative;
    width: 60%;
    max-width: 24px;
    min-height: 0;
    border-radius: 8px 8px 2px 2px;
    background: var(--primary);
    transition: height 420ms var(--ease-decel);
}
@media (hover: hover) {
    .col:not(:disabled):hover .bar {
        background: color-mix(in srgb, var(--primary) 85%, var(--on-surface));
    }
}
.avg {
    position: absolute;
    left: 0;
    right: 44px;
    border-top: 2px dashed var(--on-sv);
    pointer-events: none;
    transition: bottom 420ms var(--ease-decel);
}
.days {
    display: grid;
    grid-template-columns: repeat(7, 1fr);
    gap: 6px;
    padding-right: 44px;
    text-align: center;
    font-weight: 600;
}
.legend {
    display: flex;
    gap: 6px 16px;
    flex-wrap: wrap;
}
.legend > span {
    display: inline-flex;
    align-items: center;
    gap: 6px;
}
.legend i {
    display: inline-block;
    width: 16px;
}
.key-avg {
    border-top: 2px dashed var(--on-sv);
}
.key-usual {
    height: 12px;
    border-radius: 3px;
    background: repeating-linear-gradient(
        -45deg,
        color-mix(in srgb, var(--primary) 40%, transparent) 0 3px,
        color-mix(in srgb, var(--primary) 12%, transparent) 3px 6px
    );
}
</style>
