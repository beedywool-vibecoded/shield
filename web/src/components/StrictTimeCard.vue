<script setup lang="ts">
// The Strict tab's second card: strict mode for a set time, and strict mode on a weekly schedule.
// A timer turns it on now and off at its end; a schedule turns it on and off at its hours. While one
// runs it is locked: no key tag ends it, only its end or the emergency unlock. While strict mode is
// on both can only get longer (Strict.kt refuses the rest). No alarm: the native side compares the
// time whenever strict mode is read.
import { computed, ref } from 'vue';
import Icon from '@beedywool/kit/components/Icon.vue';
import M3Dialog from '@beedywool/kit/components/M3Dialog.vue';
import DurationPicker from '@beedywool/kit/components/DurationPicker.vue';
import { toast } from '@beedywool/kit/lib/ui';
import { now, shortLeft } from '@beedywool/kit/lib/format';
import { DAY_NAMES, fromClock, scheduleLabel, toClock, type ModeSchedule } from '@/lib/config';
import { Shield } from '@/lib/shield';
import { guarded, state } from '@/lib/state';

const s = computed(() => state.status!);
const strict = computed(() => s.value.strict);

/** What a timer or a schedule needs first (keys aren't: they end by themselves) */
const missing = computed(() => {
    if (!strict.value.pinSet) return 'Set a PIN first.';
    if (!s.value.service) return 'Turn on accessibility access first.';
    return '';
});

/** "22:30" today, "Tue 22:30" another day */
function at(t: number): string {
    const d = new Date(t);
    const time = d.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });
    return d.toDateString() === new Date(now.value).toDateString()
        ? time
        : `${d.toLocaleDateString('en-GB', { weekday: 'short' })} ${time}`;
}

// ---- Timer ----
const timerLeft = computed(() => Math.max(0, strict.value.until - now.value));
const timing = computed(() => timerLeft.value > 0);
const timerOpen = ref(false);
const minutes = ref(60);
const PRESETS = [60, 120, 480];
function openTimer() {
    minutes.value = 60;
    timerOpen.value = true;
}
/** Running: the time is added to what's left */
const total = computed(() => minutes.value + (timing.value ? Math.ceil(timerLeft.value / 60_000) : 0));
const endsAt = computed(() => now.value + total.value * 60_000);
async function startTimer() {
    timerOpen.value = false;
    const was = timing.value;
    await guarded(
        () => Shield.strictTimer({ minutes: Math.round(total.value) }),
        was ? `Strict mode until ${at(endsAt.value)}.` : `Strict mode is on until ${at(endsAt.value)}.`
    );
}

// ---- Schedule ----
const sched = computed(() => strict.value.schedule);
const schedOpen = ref(false);
const draft = ref<ModeSchedule>({ from: 22 * 60, to: 7 * 60, days: [1, 2, 3, 4, 5] });
/** Strict mode is on: the schedule can only get longer, and stays */
const onlyLonger = computed(() => strict.value.on && !!sched.value);
function openSchedule() {
    draft.value = sched.value
        ? { ...sched.value, days: [...sched.value.days] }
        : { from: 22 * 60, to: 7 * 60, days: [1, 2, 3, 4, 5] };
    schedOpen.value = true;
}
function setTime(which: 'from' | 'to', v: string) {
    const m = fromClock(v);
    if (m !== null) draft.value = { ...draft.value, [which]: m };
}
function toggleDay(d: number) {
    const days = draft.value.days;
    draft.value = { ...draft.value, days: days.includes(d) ? days.filter((x) => x !== d) : [...days, d].sort() };
}
const draftOk = computed(() => draft.value.days.length > 0 && draft.value.from !== draft.value.to);
async function saveSchedule() {
    if (!draftOk.value) return toast('Pick the days and two different times.', true);
    const st = await guarded(
        () => Shield.strictSchedule({ schedule: { ...draft.value, days: [...draft.value.days].sort() } }),
        'Schedule saved.'
    );
    if (st) schedOpen.value = false;
}
async function removeSchedule() {
    const st = await guarded(() => Shield.strictSchedule({ schedule: null }), 'Schedule removed.');
    if (st) schedOpen.value = false;
}
</script>

<template>
    <section class="card stack">
        <div class="card-head">
            <Icon name="timer" />
            <h2>Timer and schedule</h2>
        </div>
        <p class="muted small lead">Strict mode by itself, locked until the end: not even a key tag ends it.</p>
        <div class="rows">
            <div class="setting">
                <Icon name="timer" :size="20" class="muted" />
                <div class="grow">
                    <div>Timer</div>
                    <div class="muted small">
                        {{
                            timing
                                ? `Locked until ${at(strict.until)}, ${shortLeft(timerLeft)} left.`
                                : 'Strict mode for a set time.'
                        }}
                    </div>
                </div>
                <button
                    type="button"
                    class="btn st"
                    :class="timing ? 'btn-tonal' : 'btn-filled'"
                    :disabled="Boolean(missing) && !timing"
                    @click="openTimer"
                >
                    {{ timing ? 'Longer' : 'Start' }}
                </button>
            </div>
            <div class="setting">
                <Icon name="calendar" :size="20" class="muted" />
                <div class="grow">
                    <div>Schedule</div>
                    <div class="muted small">
                        {{ sched ? scheduleLabel(sched) + '.' : 'On and off by itself at set hours.' }}
                    </div>
                </div>
                <button
                    type="button"
                    class="btn btn-tonal st"
                    :disabled="Boolean(missing) && !sched"
                    @click="openSchedule"
                >
                    {{ sched ? 'Edit' : 'Set' }}
                </button>
            </div>
        </div>
        <p v-if="missing && !timing && !sched" class="muted small">{{ missing }}</p>

        <M3Dialog v-model="timerOpen" :title="timing ? 'Make it longer' : 'Strict mode for'">
            <div class="form">
                <DurationPicker v-model="minutes" :presets="PRESETS" :label="timing ? 'Add' : 'How long'" />
                <p class="muted small">
                    Until {{ at(endsAt) }}. Nothing turns it off before then, not even a key tag, only the 24-hour
                    emergency unlock.
                </p>
            </div>
            <template #actions>
                <button type="button" class="btn btn-text st" @click="timerOpen = false">Cancel</button>
                <button type="button" class="btn btn-filled st" @click="startTimer">
                    {{ timing ? 'Add' : 'Start' }}
                </button>
            </template>
        </M3Dialog>

        <M3Dialog v-model="schedOpen" title="Strict schedule">
            <div class="form">
                <p class="muted small">
                    {{
                        onlyLonger
                            ? 'Strict mode is on: the schedule can only get longer.'
                            : 'Strict mode turns on and off by itself at these hours, locked in between.'
                    }}
                </p>
                <div class="times">
                    <label class="tf">
                        <span class="lbl">From</span>
                        <input
                            type="time"
                            :value="toClock(draft.from)"
                            @change="setTime('from', ($event.target as HTMLInputElement).value)"
                        />
                    </label>
                    <label class="tf">
                        <span class="lbl">To</span>
                        <input
                            type="time"
                            :value="toClock(draft.to)"
                            @change="setTime('to', ($event.target as HTMLInputElement).value)"
                        />
                    </label>
                </div>
                <div class="days" role="group" aria-label="Days">
                    <button
                        v-for="(d, i) in DAY_NAMES"
                        :key="d"
                        type="button"
                        class="chip tap48 st"
                        :class="{ 'chip-outline': !draft.days.includes(i + 1) }"
                        :aria-pressed="draft.days.includes(i + 1)"
                        @click="toggleDay(i + 1)"
                    >
                        {{ d }}
                    </button>
                </div>
            </div>
            <template #actions>
                <button v-if="sched && !onlyLonger" type="button" class="btn btn-text st" @click="removeSchedule">
                    Remove
                </button>
                <button type="button" class="btn btn-text st" @click="schedOpen = false">Cancel</button>
                <button type="button" class="btn btn-filled st" @click="saveSchedule">Save</button>
            </template>
        </M3Dialog>
    </section>
</template>

<style scoped>
/* As the Strict card: no line or extra space under the lead line, nor margins on the notes */
.rows > .setting:first-child {
    border-top: none;
    padding-top: 4px;
}
.lead,
.card > p,
.form p {
    margin: 0;
}
.form {
    display: flex;
    flex-direction: column;
    gap: 16px;
}
.times {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 12px;
}
.days {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
}
.days .chip:not(.chip-outline) {
    border: 1px solid transparent;
    cursor: pointer;
}
</style>

<style scoped src="@beedywool/kit/components/settingRows.css"></style>
