<script setup lang="ts">
// Limits: a daily allowance per app (minutes of short videos before blocking starts), when blocking
// applies (always, or set hours), and the wait screen before chosen apps open. In strict mode only
// stricter choices stay available; the native side checks again.
import { computed } from 'vue';
import Icon from '@beedywool/kit/components/Icon.vue';
import SwitchRow from '@beedywool/kit/components/SwitchRow.vue';
import SectionList from '@beedywool/kit/components/SectionList.vue';
import FormSection from '@beedywool/kit/components/FormSection.vue';
import MinutesChoice from '@beedywool/kit/components/MinutesChoice.vue';
import M3Reveal from '@beedywool/kit/components/M3Reveal.vue';
import { toast } from '@beedywool/kit/lib/ui';
import {
    ALLOWANCE_PRESETS,
    DAY_NAMES,
    MAX_MINUTES,
    PLATFORMS,
    WAIT_SECONDS,
    allowanceLabel,
    cloneConfig,
    fromClock,
    loosens,
    toClock,
    type Config,
    type Platform,
} from '@/lib/config';
import { change, state } from '@/lib/state';

const s = computed(() => state.status!);
const cfg = computed(() => s.value.config);
const strict = computed(() => s.value.strict.on);

/** Would this edit loosen a rule while strict mode is on? (shown disabled) */
function forbidden(edit: (c: Config) => void): boolean {
    if (!strict.value) return false;
    const next = cloneConfig(cfg.value);
    edit(next);
    return loosens(cfg.value, next) !== null;
}

function setMinutes(p: Platform, m: number) {
    const minutes = Math.min(MAX_MINUTES, Math.max(0, Math.round(m)));
    if (minutes === cfg.value.apps[p.key].minutes) return;
    void change((c) => (c.apps[p.key].minutes = minutes));
}

const always = computed(() => cfg.value.schedule.always);
function setAlways(v: boolean) {
    if (v !== always.value) void change((c) => (c.schedule.always = v));
}
function setTime(which: 'from' | 'to', v: string) {
    const m = fromClock(v);
    if (m === null || m === cfg.value.schedule[which]) return;
    const edit = (c: Config) => (c.schedule[which] = m);
    if (forbidden(edit)) {
        toast('Strict mode is on: the schedule can only get longer.', true);
        return;
    }
    void change(edit);
}
function toggleDay(d: number) {
    void change((c) => {
        const days = c.schedule.days;
        c.schedule.days = days.includes(d) ? days.filter((x) => x !== d) : [...days, d].sort();
    });
}
const dayForbidden = (d: number) =>
    forbidden(
        (c) =>
            (c.schedule.days = c.schedule.days.includes(d) ? c.schedule.days.filter((x) => x !== d) : c.schedule.days)
    );

const waitApps = computed(() => cfg.value.friction.apps);
function setWait(p: Platform, v: boolean) {
    void change((c) => {
        c.friction.apps = v ? [...c.friction.apps, p.key] : c.friction.apps.filter((k) => k !== p.key);
    });
}
function setSeconds(n: number) {
    if (n !== cfg.value.friction.seconds) void change((c) => (c.friction.seconds = n));
}
</script>

<template>
    <div class="page">
        <div class="page-title">
            <h1>Limits</h1>
            <span v-if="strict" class="muted">Strict mode: only stricter</span>
        </div>

        <div class="page-cols">
            <div class="col">
                <section class="card stack">
                    <div class="card-head">
                        <Icon name="limits" />
                        <h2>Time each day</h2>
                    </div>
                    <p class="muted small lead">Short videos play until the time is used up.</p>
                    <SectionList>
                        <FormSection
                            v-for="p in PLATFORMS"
                            :key="p.key"
                            :icon="p.icon"
                            :title="p.app"
                            :summary="cfg.apps[p.key].on ? allowanceLabel(cfg.apps[p.key].minutes) : 'Not blocked'"
                        >
                            <MinutesChoice
                                :model-value="cfg.apps[p.key].minutes"
                                :label="`${p.app}: time each day`"
                                :presets="ALLOWANCE_PRESETS"
                                :max="MAX_MINUTES"
                                :ceil="strict && cfg.apps[p.key].on ? cfg.apps[p.key].minutes : Infinity"
                                @update:model-value="setMinutes(p, $event)"
                            />
                        </FormSection>
                    </SectionList>
                </section>
            </div>
            <div class="col">
                <section class="card stack">
                    <div class="card-head">
                        <Icon name="clock" />
                        <h2>When</h2>
                    </div>
                    <!-- One block: the hours fold in under the choice (their own 16 px), and leave no gap shut -->
                    <div class="when">
                        <div class="segmented" role="radiogroup" aria-label="When to block">
                            <button
                                type="button"
                                role="radio"
                                class="st"
                                :class="{ on: always }"
                                :aria-checked="always"
                                @click="setAlways(true)"
                            >
                                Always
                            </button>
                            <button
                                type="button"
                                role="radio"
                                class="st"
                                :class="{ on: !always }"
                                :aria-checked="!always"
                                :disabled="strict && always"
                                @click="setAlways(false)"
                            >
                                Set hours
                            </button>
                        </div>
                        <M3Reveal :show="!always">
                            <div class="hours">
                                <div class="times">
                                    <label class="tf">
                                        <span class="lbl">From</span>
                                        <input
                                            type="time"
                                            :value="toClock(cfg.schedule.from)"
                                            @change="setTime('from', ($event.target as HTMLInputElement).value)"
                                        />
                                    </label>
                                    <label class="tf">
                                        <span class="lbl">To</span>
                                        <input
                                            type="time"
                                            :value="toClock(cfg.schedule.to)"
                                            @change="setTime('to', ($event.target as HTMLInputElement).value)"
                                        />
                                    </label>
                                </div>
                                <div class="days" role="group" aria-label="Days">
                                    <button
                                        v-for="(name, i) in DAY_NAMES"
                                        :key="name"
                                        type="button"
                                        class="chip tap48 st"
                                        :class="{ 'chip-outline': !cfg.schedule.days.includes(i + 1) }"
                                        :aria-pressed="cfg.schedule.days.includes(i + 1)"
                                        :disabled="dayForbidden(i + 1)"
                                        @click="toggleDay(i + 1)"
                                    >
                                        {{ name }}
                                    </button>
                                </div>
                                <p class="muted small">Hours past midnight belong to the day they start.</p>
                            </div>
                        </M3Reveal>
                    </div>
                </section>

                <section class="card stack">
                    <div class="card-head">
                        <Icon name="breathe" />
                        <h2>Wait before opening</h2>
                    </div>
                    <p class="muted small lead">A breathing screen before these apps open.</p>
                    <div class="linked">
                        <SwitchRow
                            v-for="p in PLATFORMS"
                            :key="p.key"
                            :model-value="waitApps.includes(p.key)"
                            :label="p.app"
                            :icon="p.icon"
                            :disabled="strict && waitApps.includes(p.key)"
                            @update:model-value="setWait(p, $event)"
                        />
                    </div>
                    <div class="setting wait">
                        <div class="grow">Wait</div>
                        <div class="segmented" role="radiogroup" aria-label="Wait">
                            <button
                                v-for="n in WAIT_SECONDS"
                                :key="n"
                                type="button"
                                role="radio"
                                class="st"
                                :class="{ on: cfg.friction.seconds === n }"
                                :aria-checked="cfg.friction.seconds === n"
                                :disabled="strict && waitApps.length > 0 && n < cfg.friction.seconds"
                                @click="setSeconds(n)"
                            >
                                {{ n }} s
                            </button>
                        </div>
                    </div>
                </section>
            </div>
        </div>
    </div>
</template>

<style scoped>
.lead {
    margin: 0;
}
/* "Wait" is one word: its row keeps the choice beside it, on a phone too (the kit's 240 px basis would
   push it under) */
.wait > .grow {
    flex-basis: auto;
}
.when {
    display: flex;
    flex-direction: column;
}
.hours {
    display: flex;
    flex-direction: column;
    gap: 16px;
    padding-top: 16px;
}
.hours p {
    margin: 0;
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
.days .chip:disabled {
    opacity: 0.38;
    cursor: default;
}
</style>

<!-- The kit's settings rows, as its own cards use them (a line between rows, none under the head) -->
<style scoped src="@beedywool/kit/components/settingRows.css"></style>
