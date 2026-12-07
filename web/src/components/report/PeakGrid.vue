<script setup lang="ts">
// Peak hours: a row of 24 hours per day, each hour shaded by the minutes used in it (0–15, 15–30,
// 30–45, 45–60), the busiest outlined. A week shows its seven days, a day its own row.
import { bucket, duration, hourLabel } from '@/lib/report';

defineProps<{
    rows: { key: string; label: string; name: string; hours: number[] | null }[];
    /** The busiest hour, outlined in every row */
    peak: number | null;
}>();
// Minutes used in the hour
const SHADES = ['0–15', '15–30', '30–45', '45–60'];
</script>

<template>
    <div class="peak">
        <div class="rows">
            <div v-for="r in rows" :key="r.key" class="row-h">
                <span class="lbl small" aria-hidden="true">{{ r.label }}</span>
                <div class="cells" role="list" :aria-label="r.name">
                    <span
                        v-for="h in 24"
                        :key="h"
                        role="listitem"
                        class="cell"
                        :class="[r.hours ? `b${bucket(r.hours[h - 1] ?? 0)}` : 'none', { top: h - 1 === peak }]"
                        :aria-label="`${hourLabel(h - 1)}: ${r.hours ? duration(r.hours[h - 1] ?? 0) : 'no data'}`"
                    />
                </div>
            </div>
        </div>
        <div class="ticks small muted" aria-hidden="true">
            <span v-for="h in [0, 6, 12, 18]" :key="h" :style="{ left: `${(h / 24) * 100}%` }">{{ h }}</span>
        </div>
        <div class="legend small muted" aria-label="Minutes used in the hour">
            <span v-for="(s, i) in SHADES" :key="s"><i class="cell" :class="`b${i}`" />{{ s }}</span>
        </div>
    </div>
</template>

<style scoped>
.peak {
    display: flex;
    flex-direction: column;
    gap: 6px;
}
.rows {
    display: flex;
    flex-direction: column;
    gap: 3px;
}
.row-h {
    display: grid;
    grid-template-columns: 24px 1fr;
    align-items: center;
    gap: 6px;
}
.lbl {
    font-weight: 600;
    font-size: 11px;
    color: var(--on-sv);
}
.cells {
    display: grid;
    grid-template-columns: repeat(24, 1fr);
    gap: 2px;
}
.cell {
    display: block;
    height: 16px;
    border-radius: 3px;
}
.b0 {
    background: var(--sch);
}
.b1 {
    background: color-mix(in srgb, var(--primary) 30%, var(--sch));
}
.b2 {
    background: color-mix(in srgb, var(--primary) 62%, var(--sch));
}
.b3 {
    background: var(--primary);
}
.none {
    background: transparent;
    outline: 1px dashed var(--outline-v);
    outline-offset: -1px;
}
.cell.top {
    outline: 2px solid var(--on-surface);
    outline-offset: -1px;
}
.ticks {
    position: relative;
    height: 16px;
    margin-left: 30px;
}
.ticks > span {
    position: absolute;
    font-size: 11px;
}
.legend {
    display: flex;
    gap: 6px 14px;
    flex-wrap: wrap;
}
.legend > span {
    display: inline-flex;
    align-items: center;
    gap: 6px;
}
.legend .cell {
    width: 14px;
    height: 14px;
}
</style>
