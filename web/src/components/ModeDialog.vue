<script setup lang="ts">
// A mode's editor: name, icon, the apps it blocks (the phone's apps, searchable, with their icons)
// and an optional schedule. The phone's app list is read by the card before this opens and dropped
// when it closes. In strict mode what would loosen the mode is shown disabled; the native side
// checks again on Save.
import { computed, ref, watch } from 'vue';
import Icon from '@beedywool/kit/components/Icon.vue';
import M3FullscreenDialog from '@beedywool/kit/components/M3FullscreenDialog.vue';
import M3Reveal from '@beedywool/kit/components/M3Reveal.vue';
import SwitchRow from '@beedywool/kit/components/SwitchRow.vue';
import { confirmAction, confirmDelete } from '@beedywool/kit/lib/confirm';
import { toast } from '@beedywool/kit/lib/ui';
import {
    DAY_NAMES,
    MAX_NAME,
    MODE_ICONS,
    cloneConfig,
    fromClock,
    modesLoosen,
    newModeId,
    toClock,
    type Config,
    type Mode,
    type ModeIcon,
    type ModeSchedule,
} from '@/lib/config';
import type { PhoneApp } from '@/lib/shield';
import { change, state } from '@/lib/state';

const ICON_NAMES: Record<ModeIcon, string> = {
    focus: 'Focus',
    work: 'Work',
    sleep: 'Sleep',
    school: 'School',
    book: 'Reading',
    sport: 'Sport',
    family: 'Family',
    drive: 'Driving',
};

const open = defineModel<boolean>({ required: true });
const props = defineProps<{ mode: Mode | null; phoneApps: PhoneApp[] }>();

const s = computed(() => state.status!);
const strict = computed(() => s.value.strict.on);

const name = ref('');
const icon = ref<ModeIcon>('focus');
const chosen = ref<string[]>([]);
const hasSchedule = ref(false);
const sched = ref<ModeSchedule>({ from: 9 * 60, to: 17 * 60, days: [1, 2, 3, 4, 5] });
const query = ref('');
/** The list's order, fixed when the editor opens: the mode's apps first, then the rest by name */
const list = ref<PhoneApp[]>([]);
const busy = ref(false);

function start() {
    const m = props.mode;
    name.value = m?.name ?? '';
    icon.value = m?.icon ?? 'focus';
    chosen.value = [...(m?.apps ?? [])];
    hasSchedule.value = !!m?.schedule;
    sched.value = m?.schedule
        ? { ...m.schedule, days: [...m.schedule.days] }
        : { from: 9 * 60, to: 17 * 60, days: [1, 2, 3, 4, 5] };
    query.value = '';
    const known = new Set(props.phoneApps.map((a) => a.pkg));
    // Apps of the mode no longer on the phone still show, so they can be taken out
    const gone = chosen.value
        .filter((p) => !known.has(p))
        .map((pkg) => ({ pkg, label: s.value.appNames[pkg] ?? pkg, icon: '' }));
    const inMode = (a: PhoneApp) => chosen.value.includes(a.pkg);
    list.value = [...props.phoneApps.filter(inMode), ...gone, ...props.phoneApps.filter((a) => !inMode(a))];
}
watch(open, (v) => v && start(), { immediate: true });

const shown = computed(() => {
    const q = query.value.trim().toLowerCase();
    return q ? list.value.filter((a) => a.label.toLowerCase().includes(q)) : list.value;
});

function draft(): Mode {
    return {
        id: props.mode?.id ?? newModeId(),
        name: name.value.trim().slice(0, MAX_NAME),
        icon: icon.value,
        apps: [...chosen.value],
        on: props.mode?.on ?? false,
        schedule: hasSchedule.value ? { ...sched.value, days: [...sched.value.days].sort() } : null,
    };
}
function withDraft(m: Mode): Config {
    const next = cloneConfig(s.value.config);
    const i = next.modes.findIndex((x) => x.id === m.id);
    if (i >= 0) next.modes[i] = m;
    else next.modes.push(m);
    return next;
}
/** What strict mode would refuse in this draft (null: fine, or strict mode is off) */
function refused(m: Mode = draft()): string | null {
    return strict.value ? modesLoosen(s.value.config, withDraft(m)) : null;
}

const before = computed(() => props.mode);
/** An app strict mode keeps in the mode */
const locked = (pkg: string) => strict.value && !!before.value?.apps.includes(pkg);
function toggle(pkg: string) {
    if (locked(pkg)) return;
    chosen.value = chosen.value.includes(pkg) ? chosen.value.filter((p) => p !== pkg) : [...chosen.value, pkg];
}

const scheduleLocked = computed(() => strict.value && !!before.value?.schedule);
function setTime(which: 'from' | 'to', v: string) {
    const m = fromClock(v);
    if (m === null) return;
    const old = sched.value[which];
    sched.value = { ...sched.value, [which]: m };
    const why = refused();
    if (why) {
        toast(why, true);
        sched.value = { ...sched.value, [which]: old };
    }
}
function toggleDay(d: number) {
    const days = sched.value.days;
    sched.value = { ...sched.value, days: days.includes(d) ? days.filter((x) => x !== d) : [...days, d].sort() };
}
function dayForbidden(d: number): boolean {
    if (!scheduleLocked.value || !sched.value.days.includes(d)) return false;
    const m = draft();
    m.schedule = { ...sched.value, days: sched.value.days.filter((x) => x !== d) };
    return refused(m) !== null;
}

const dirty = computed(() => {
    const m = props.mode;
    const d = draft();
    if (!m) return !!(d.name || d.apps.length || d.schedule);
    return JSON.stringify({ ...d, apps: [...d.apps].sort() }) !== JSON.stringify({ ...m, apps: [...m.apps].sort() });
});
const canSave = computed(() => !!name.value.trim() && !busy.value);

async function save() {
    if (!canSave.value) return;
    const m = draft();
    const why = refused(m);
    if (why) return toast(why, true);
    busy.value = true;
    const ok = await change((c) => {
        const i = c.modes.findIndex((x) => x.id === m.id);
        if (i >= 0) c.modes[i] = m;
        else c.modes.push(m);
    }, 'Saved.');
    busy.value = false;
    if (ok) open.value = false;
}

async function remove() {
    const m = props.mode;
    if (!m || !(await confirmDelete(m.name, 'Its apps open again.'))) return;
    const ok = await change((c) => (c.modes = c.modes.filter((x) => x.id !== m.id)), 'Deleted.');
    if (ok) open.value = false;
}

const beforeClose = async () =>
    !dirty.value || (await confirmAction('Discard changes?', 'What you changed here is lost.', 'Discard'));
</script>

<template>
    <M3FullscreenDialog v-model="open" :title="mode ? 'Edit mode' : 'New mode'" :before-close="beforeClose">
        <template v-if="mode" #header>
            <button
                v-tip="'Delete'"
                type="button"
                class="icon-btn st"
                aria-label="Delete"
                :disabled="strict"
                @click="remove"
            >
                <Icon name="remove" />
            </button>
        </template>
        <template #action>
            <button type="submit" form="mode-form" class="btn btn-filled st" :disabled="!canSave">Save</button>
        </template>
        <form id="mode-form" class="form" @submit.prevent="save">
            <label class="tf">
                <span class="lbl">Name</span>
                <input v-model="name" type="text" :maxlength="MAX_NAME" autocomplete="off" placeholder="Work, Sleep…" />
            </label>

            <div class="icons-wrap">
                <div class="icons" role="radiogroup" aria-label="Icon">
                    <button
                        v-for="i in MODE_ICONS"
                        :key="i"
                        type="button"
                        role="radio"
                        class="icon-choice st"
                        :class="{ on: icon === i }"
                        :aria-checked="icon === i"
                        :aria-label="ICON_NAMES[i]"
                        @click="icon = i"
                    >
                        <Icon :name="i" :filled="icon === i" />
                    </button>
                </div>
            </div>

            <div class="sec-label">
                <Icon name="apps" :size="18" />
                <span class="grow">Apps to block</span>
                <span>{{ chosen.length }}</span>
            </div>
            <label class="field">
                <Icon name="search" />
                <input v-model="query" type="search" placeholder="Search apps" aria-label="Search apps" />
            </label>
            <div v-if="shown.length" class="linked">
                <button
                    v-for="a in shown"
                    :key="a.pkg"
                    type="button"
                    role="checkbox"
                    class="list-row app st"
                    :aria-checked="chosen.includes(a.pkg)"
                    :disabled="locked(a.pkg)"
                    @click="toggle(a.pkg)"
                >
                    <img v-if="a.icon" :src="a.icon" alt="" width="32" height="32" />
                    <Icon v-else name="apps" :size="20" class="no-icon" />
                    <span class="grow ellipsis">{{ a.label }}</span>
                    <Icon
                        :name="chosen.includes(a.pkg) ? 'checked' : 'unchecked'"
                        :filled="chosen.includes(a.pkg)"
                        class="box"
                        :class="{ on: chosen.includes(a.pkg) }"
                    />
                </button>
            </div>
            <p v-else class="muted small">No app found.</p>

            <div class="sec-label"><Icon name="clock" :size="18" />When</div>
            <div class="when">
                <div class="linked">
                    <SwitchRow
                        v-model="hasSchedule"
                        label="On a schedule"
                        :hint="hasSchedule ? 'On by itself at these hours.' : 'Only with its switch.'"
                        icon="calendar"
                        :disabled="scheduleLocked && hasSchedule"
                    />
                </div>
                <M3Reveal :show="hasSchedule">
                    <div class="hours">
                        <div class="times">
                            <label class="tf">
                                <span class="lbl">From</span>
                                <input
                                    type="time"
                                    :value="toClock(sched.from)"
                                    @change="setTime('from', ($event.target as HTMLInputElement).value)"
                                />
                            </label>
                            <label class="tf">
                                <span class="lbl">To</span>
                                <input
                                    type="time"
                                    :value="toClock(sched.to)"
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
                                :class="{ 'chip-outline': !sched.days.includes(i + 1) }"
                                :aria-pressed="sched.days.includes(i + 1)"
                                :disabled="dayForbidden(i + 1)"
                                @click="toggleDay(i + 1)"
                            >
                                {{ d }}
                            </button>
                        </div>
                    </div>
                </M3Reveal>
            </div>
        </form>
    </M3FullscreenDialog>
</template>

<style scoped>
.form {
    display: flex;
    flex-direction: column;
    gap: 16px;
}
.form p,
.form .sec-label {
    margin: 0;
}
/* The icons a mode may take: round choices, the chosen one filled in the secondary container. Eight
   of them, always full rows (no lone icon): one row of 8 when it fits, else two rows of 4 */
.icons-wrap {
    container-type: inline-size;
}
.icons {
    display: grid;
    grid-template-columns: repeat(4, 48px);
    justify-content: space-between;
    row-gap: 8px;
}
@container (min-width: 440px) {
    .icons {
        grid-template-columns: repeat(8, 48px);
    }
}
.icon-choice {
    width: 48px;
    height: 48px;
    border: none;
    border-radius: 24px;
    display: grid;
    place-items: center;
    background: var(--sch);
    color: var(--on-sv);
    cursor: pointer;
    transition:
        border-radius 0.2s var(--ease),
        background 0.2s var(--ease),
        color 0.2s var(--ease);
}
.icon-choice.on {
    border-radius: 14px;
    background: var(--secc);
    color: var(--on-secc);
}
.field input::-webkit-search-cancel-button {
    display: none;
}
/* An app: the row's anatomy (list-row), as a checkbox; its icon 32 px */
.app {
    width: 100%;
    border: none;
    font: inherit;
    text-align: left;
    cursor: pointer;
}
.app:disabled {
    cursor: default;
    opacity: 0.38;
}
.app img {
    flex: none;
    border-radius: 8px;
}
.app .no-icon {
    width: 32px;
    text-align: center;
}
.app .grow {
    color: var(--on-surface);
}
.box.on {
    color: var(--primary);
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
