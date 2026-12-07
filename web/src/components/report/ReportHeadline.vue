<script setup lang="ts">
// A report card's headline: the number, what it is, and its change (less is down, more is up) from
// last week or the same day last week. No color for good or bad: a change isn't an error.
import { computed } from 'vue';
import Icon from '@beedywool/kit/components/Icon.vue';
import { deltaText } from '@/lib/report';

const props = defineProps<{
    value: string;
    unit?: string;
    /** The change, ms; null: nothing to compare with */
    delta: number | null;
    /** "last week", "last Monday" */
    vs: string;
    /** After the change: " a day" */
    per?: string;
}>();

const same = computed(() => props.delta != null && deltaText(props.delta) === 'Same');
const trend = computed(() =>
    props.delta == null || same.value ? 'trendFlat' : props.delta < 0 ? 'trendDown' : 'trendUp'
);
const line = computed(() => {
    if (props.delta == null) return 'Nothing to compare yet';
    if (same.value) return `Same as ${props.vs}`;
    return `${deltaText(props.delta)}${props.per ?? ''} vs ${props.vs}`;
});
</script>

<template>
    <div class="headline">
        <div class="num">
            <span class="big">{{ value }}</span>
            <span v-if="unit" class="muted">{{ unit }}</span>
        </div>
        <div class="delta small" :class="{ muted: delta == null }">
            <Icon :name="trend" :size="18" />
            <span>{{ line }}</span>
        </div>
    </div>
</template>

<style scoped>
.headline {
    display: flex;
    flex-direction: column;
    gap: 4px;
}
.num {
    display: flex;
    align-items: baseline;
    gap: 8px;
    flex-wrap: wrap;
}
.big {
    font-size: 32px;
    font-weight: 500;
    line-height: 1.2;
    font-variant-numeric: tabular-nums;
}
.delta {
    display: flex;
    align-items: center;
    gap: 6px;
    color: var(--on-sv);
}
</style>
