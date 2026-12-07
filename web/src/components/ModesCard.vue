<script setup lang="ts">
// Home's Modes card: each mode with its switch (on by hand), what it does now, and the editor
// (ModeDialog) on a tap. The phone's apps are read when the editor opens (its icons with them), and
// dropped when it closes. In strict mode a mode that is on can't be switched off.
import { computed, ref, watch } from 'vue';
import Icon from '@beedywool/kit/components/Icon.vue';
import M3Switch from '@beedywool/kit/components/M3Switch.vue';
import ShapeLoader from '@beedywool/kit/components/ShapeLoader.vue';
import { now } from '@beedywool/kit/lib/format';
import { toast } from '@beedywool/kit/lib/ui';
import { MAX_MODES, daysLabel, minuteOfWeek, modeActive, toClock, type Mode, type ModeSchedule } from '@/lib/config';
import { Shield, bridgeError, type PhoneApp } from '@/lib/shield';
import { change, state } from '@/lib/state';
import ModeDialog from './ModeDialog.vue';

const s = computed(() => state.status!);
const strict = computed(() => s.value.strict.on);
const modes = computed(() => s.value.config.modes);
const paused = computed(() => s.value.pausedUntil > now.value);

const active = (m: Mode) => modeActive(s.value.config, m, now.value, minuteOfWeek(now.value), s.value.pausedUntil);
const onNow = computed(() => modes.value.filter(active).length);

/** "22:30 to 07:00, weekdays"; a list of days becomes a count, so the line stays one line */
function hours(h: ModeSchedule): string {
    const named = daysLabel(h.days);
    const days = named.includes(',') ? `${h.days.length} days` : h.days.length === 1 ? named : named.toLowerCase();
    return `${toClock(h.from)} to ${toClock(h.to)}, ${days}`;
}

function hint(m: Mode): string {
    const n = m.apps.length;
    const apps = n === 1 ? '1 app' : n ? `${n} apps` : 'No apps';
    if (active(m)) {
        const b = s.value.modeBlocks[m.id] ?? 0;
        const state = m.on ? 'On' : `On until ${toClock(m.schedule!.to)}`;
        return `${state} · ${b ? (b === 1 ? '1 block today' : `${b} blocks today`) : apps}`;
    }
    if (m.on || m.schedule) {
        if (!s.value.config.enabled) return 'Shield is off';
        if (paused.value) return 'Paused';
    }
    return m.schedule ? hours(m.schedule) : `Off · ${apps}`;
}

// Switched: the native full screen ("Focus on", the mode's icon), like a key tag's, not a toast
async function setOn(m: Mode, v: boolean) {
    const done = await change((c) => {
        const x = c.modes.find((y) => y.id === m.id);
        if (x) x.on = v;
    });
    if (!done) return;
    void Shield.modeScreen({ name: m.name, on: v, icon: m.icon, apps: m.apps.length }).catch(() =>
        toast(v ? `${m.name} is on.` : `${m.name} is off.`)
    );
}

// The editor: the phone's apps first (a loader where the tap was), then the dialog
const editing = ref<Mode | null>(null);
const open = ref(false);
const apps = ref<PhoneApp[]>([]);
const loading = ref<string | null>(null);
async function edit(m: Mode | null) {
    if (loading.value) return;
    loading.value = m?.id ?? 'new';
    try {
        apps.value = (await Shield.apps()).apps;
        editing.value = m;
        open.value = true;
    } catch (e) {
        toast(bridgeError(e).message, true);
    } finally {
        loading.value = null;
    }
}
// Closed: the icons go (they're only needed while choosing)
watch(open, (v) => {
    if (!v) setTimeout(() => !open.value && (apps.value = []), 400);
});
</script>

<template>
    <section class="card stack">
        <div class="card-head">
            <Icon name="modes" />
            <h2>Modes</h2>
            <span v-if="onNow" class="chip">{{ onNow }} on now</span>
            <button
                type="button"
                class="btn btn-tonal st"
                :disabled="!!loading || modes.length >= MAX_MODES"
                @click="edit(null)"
            >
                <ShapeLoader v-if="loading === 'new'" small />
                <Icon v-else name="plus" :size="18" />
                Add
            </button>
        </div>
        <p v-if="!modes.length" class="muted small lead">Block whole apps, by hand or at set hours.</p>
        <TransitionGroup v-else tag="div" name="list" class="linked">
            <div v-for="m in modes" :key="m.id" class="list-row mode">
                <ShapeLoader v-if="loading === m.id" small />
                <Icon v-else :name="m.icon" :size="20" :filled="active(m)" :class="{ lit: active(m) }" />
                <div class="grow">
                    <button type="button" class="open ellipsis" :aria-label="`Edit ${m.name}`" @click="edit(m)">
                        {{ m.name }}
                    </button>
                    <div class="muted small">{{ hint(m) }}</div>
                </div>
                <M3Switch
                    :model-value="m.on"
                    :label="m.name"
                    :disabled="strict && m.on"
                    @update:model-value="setOn(m, $event)"
                />
            </div>
        </TransitionGroup>
        <ModeDialog v-model="open" :mode="editing" :phone-apps="apps" />
    </section>
</template>

<style scoped>
.lead {
    margin: 0;
}
/* The whole row opens the editor (the name's button stretched over it, with the state layer); the
   switch stays its own target above it */
.mode {
    position: relative;
}
.open {
    display: block;
    max-width: 100%;
    padding: 0;
    border: none;
    background: none;
    color: var(--on-surface);
    font: inherit;
    text-align: left;
    cursor: pointer;
}
.open::before {
    content: '';
    position: absolute;
    inset: 0;
    border-radius: var(--row-radius);
}
.open:focus-visible {
    outline: none;
}
.open:focus-visible::before {
    outline: 3px solid var(--primary);
    outline-offset: 2px;
}
@media (hover: hover) {
    .open:hover::before {
        background: color-mix(in srgb, var(--on-surface) 8%, transparent);
    }
}
.open:active::before {
    background: color-mix(in srgb, var(--on-surface) 12%, transparent);
}
.mode :deep(.switch) {
    position: relative;
    z-index: 1;
}
.lit {
    color: var(--primary);
}
</style>
