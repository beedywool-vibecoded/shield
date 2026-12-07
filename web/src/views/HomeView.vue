<script setup lang="ts">
// Home: last week's screen time (from Monday until its report is opened), is Shield on, a 5-minute
// pause, the modes (whole apps blocked), and what it blocks in each app. Strict mode greys out what
// would loosen it (design.md §12: forbidden options disabled, not hidden).
import { computed } from 'vue';
import Icon from '@beedywool/kit/components/Icon.vue';
import SwitchRow from '@beedywool/kit/components/SwitchRow.vue';
import Collapse from '@beedywool/kit/components/Collapse.vue';
import RollingText from '@beedywool/kit/components/RollingText.vue';
import { countdown, now } from '@beedywool/kit/lib/format';
import { PLATFORMS, type Platform } from '@/lib/config';
import { Shield } from '@/lib/shield';
import { change, guarded, state } from '@/lib/state';
import { minutesText } from '@/lib/stats';
import ModesCard from '@/components/ModesCard.vue';
import LastWeekCard from '@/components/LastWeekCard.vue';

const s = computed(() => state.status!);
const strict = computed(() => s.value.strict.on);
const pauseLeft = computed(() => Math.max(0, s.value.pausedUntil - now.value));
const paused = computed(() => pauseLeft.value > 0);

const enabled = computed({
    get: () => s.value.config.enabled,
    set: (v) => void change((c) => (c.enabled = v), v ? 'Shield is on.' : 'Shield is off.'),
});

const summary = computed(() => {
    if (!s.value.service) return 'Not blocking yet';
    if (!s.value.config.enabled) return 'Off';
    if (paused.value) return 'Paused';
    const on = PLATFORMS.filter((p) => s.value.config.apps[p.key].on).length;
    return on === 1 ? 'Blocking in 1 app' : `Blocking in ${on} apps`;
});

function appOn(p: Platform) {
    return s.value.config.apps[p.key].on;
}
function setApp(p: Platform, v: boolean) {
    void change((c) => (c.apps[p.key].on = v));
}

// Videos opened on purpose (sent in a chat, found in a search): play one, or block them too
const OPENS = PLATFORMS.filter((p) => p.opens);
const blocksAll = (p: Platform) => s.value.config.apps[p.key].all;
function setAll(p: Platform, v: boolean) {
    if (v !== blocksAll(p)) void change((c) => (c.apps[p.key].all = v));
}
function openHint(p: Platform): string {
    if (!appOn(p)) return 'Not blocked';
    return blocksAll(p) ? 'Blocked too' : `One ${p.opened} plays`;
}

function hint(p: Platform): string {
    const rule = s.value.config.apps[p.key];
    const today = s.value.today[p.key];
    const used = Math.round((today?.ms ?? 0) / 60e3);
    if (!rule.on) return 'Not blocked';
    if (rule.minutes > 0) {
        const left = Math.max(0, rule.minutes - used);
        return left ? `${minutesText(left)} left today` : 'Time is up for today';
    }
    const b = today?.b ?? 0;
    return b ? (b === 1 ? 'Blocked once today' : `Blocked ${b} times today`) : 'Blocked';
}

const pause = () => guarded(() => Shield.pause({ minutes: 5 }), 'Paused for 5 minutes.');
const resume = () => guarded(() => Shield.resume(), 'Blocking again.');
</script>

<template>
    <div class="page">
        <div class="page-title">
            <h1>Shield</h1>
            <span class="muted">{{ summary }}</span>
        </div>

        <Collapse>
            <section v-if="!s.service" class="card note-card">
                <Icon name="accessibility" />
                <div class="grow">
                    <div>Shield needs accessibility access.</div>
                    <div class="small">Turn on Shield in the list that opens.</div>
                </div>
                <button type="button" class="btn btn-filled st" @click="Shield.openAccessibility()">Turn on</button>
            </section>
        </Collapse>

        <div class="page-cols">
            <div class="col">
                <LastWeekCard />
                <section class="card stack">
                    <div class="card-head">
                        <Icon name="guard" />
                        <h2>Blocking</h2>
                        <span v-if="strict" class="chip"><Icon name="lock" :size="16" />Strict mode</span>
                    </div>
                    <div class="linked">
                        <SwitchRow
                            v-model="enabled"
                            label="Shield"
                            :hint="
                                strict
                                    ? 'Strict mode keeps it on.'
                                    : enabled
                                      ? 'Short videos are blocked.'
                                      : 'Nothing is blocked.'
                            "
                            icon="guard"
                            :disabled="strict && enabled"
                        />
                    </div>
                    <div class="setting pause">
                        <Icon name="timer" :size="20" class="muted" />
                        <div class="grow">
                            <template v-if="paused">
                                <div>Paused</div>
                                <div class="muted small left"><RollingText :text="countdown(pauseLeft)" /> left</div>
                            </template>
                            <template v-else>
                                <div>Need a break?</div>
                                <div class="muted small">
                                    {{ strict ? 'No pause in strict mode.' : 'Everything opens for 5 minutes.' }}
                                </div>
                            </template>
                        </div>
                        <button v-if="paused" type="button" class="btn btn-filled st" @click="resume">
                            Block again
                        </button>
                        <button
                            v-else
                            type="button"
                            class="btn btn-tonal st"
                            :disabled="strict || !s.config.enabled"
                            @click="pause"
                        >
                            <Icon name="pause" :size="18" /> Pause 5 minutes
                        </button>
                    </div>
                </section>
                <ModesCard />
            </div>
            <div class="col">
                <section class="card stack">
                    <div class="card-head">
                        <Icon name="block" />
                        <h2>What to block</h2>
                    </div>
                    <div class="linked">
                        <SwitchRow
                            v-for="p in PLATFORMS"
                            :key="p.key"
                            :model-value="appOn(p)"
                            :label="`${p.app} ${p.what === 'Video feeds' ? 'video feeds' : p.what}`"
                            :hint="hint(p)"
                            :icon="p.icon"
                            :disabled="strict && appOn(p)"
                            @update:model-value="setApp(p, $event)"
                        />
                    </div>
                    <p class="muted small foot">The rest of each app stays open.</p>
                </section>
                <section class="card stack">
                    <div class="card-head">
                        <Icon name="opens" />
                        <h2>Videos you open</h2>
                    </div>
                    <p class="muted small lead">Sent to you, or found in a search.</p>
                    <div class="linked">
                        <div v-for="p in OPENS" :key="p.key" class="list-row">
                            <Icon :name="p.icon" :size="20" />
                            <div class="grow">
                                <div>{{ p.app }}</div>
                                <div class="muted small">{{ openHint(p) }}</div>
                            </div>
                            <div class="segmented sm" role="radiogroup" :aria-label="`${p.app}: videos you open`">
                                <button
                                    type="button"
                                    role="radio"
                                    class="st"
                                    :class="{ on: !blocksAll(p) }"
                                    :aria-checked="!blocksAll(p)"
                                    :disabled="!appOn(p) || (strict && blocksAll(p))"
                                    @click="setAll(p, false)"
                                >
                                    Play
                                </button>
                                <button
                                    type="button"
                                    role="radio"
                                    class="st"
                                    :class="{ on: blocksAll(p) }"
                                    :aria-checked="blocksAll(p)"
                                    :disabled="!appOn(p)"
                                    @click="setAll(p, true)"
                                >
                                    Block
                                </button>
                            </div>
                        </div>
                    </div>
                </section>
            </div>
        </div>
    </div>
</template>

<style scoped>
.left {
    display: flex;
    gap: 4px;
    font-variant-numeric: tabular-nums;
}
.foot,
.lead {
    margin: 0;
}
</style>

<!-- The kit's settings rows, as its own cards use them (a line between rows, none under the head) -->
<style scoped src="@beedywool/kit/components/settingRows.css"></style>
