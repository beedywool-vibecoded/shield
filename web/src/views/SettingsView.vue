<script setup lang="ts">
// Settings: the kit's page without sign-in, in tabs (/settings/<tab>). General is the kit's:
// Appearance (with the block screen's preview) and About (the GitHub releases check), with Shield's
// screen-time report (on, usage access, notifications, Monday's time). Then Shield's:
// Strict (PIN, key tags, turn on; off only with a key tag or the 24-hour emergency unlock; a timer
// and a schedule, StrictTimeCard), Access
// (accessibility, uninstall protection, NFC, usage access, notifications) and Backup (the settings as one file). Strict mode
// applies on every tab: the native side refuses anything that loosens.
import { computed, ref } from 'vue';
import Icon from '@beedywool/kit/components/Icon.vue';
import SettingsPage from '@beedywool/kit/components/SettingsPage.vue';
import type { SettingsTab } from '@beedywool/kit';
import M3Dialog from '@beedywool/kit/components/M3Dialog.vue';
import M3Reveal from '@beedywool/kit/components/M3Reveal.vue';
import RollingText from '@beedywool/kit/components/RollingText.vue';
import { toast } from '@beedywool/kit/lib/ui';
import { confirmAction, confirmDelete } from '@beedywool/kit/lib/confirm';
import { now, shortLeft } from '@beedywool/kit/lib/format';
import NewPinDialog from '@/components/NewPinDialog.vue';
import StrictTimeCard from '@/components/StrictTimeCard.vue';
import { Shield, bridgeError, type KeyInfo } from '@/lib/shield';
import { guarded, refresh, state, tagNote } from '@/lib/state';
import { PLATFORMS, fromClock, toClock } from '@/lib/config';
import SwitchRow from '@beedywool/kit/components/SwitchRow.vue';
import { holdKey } from '@/lib/keyScan';
import { backupName, makeBackup, parseBackup } from '@/lib/backup';

const TABS: SettingsTab[] = [
    { id: 'strict', label: 'Strict mode', short: 'Strict', icon: 'lock' },
    { id: 'access', label: 'Phone access', short: 'Access', icon: 'phone' },
    { id: 'backup', label: 'Backup', icon: 'backup' },
];

const s = computed(() => state.status!);
const strict = computed(() => s.value.strict);
/** A timer or the schedule holds strict mode on: no key tag ends it */
const locked = computed(() => strict.value.lockedUntil > now.value);
const emergencyLeft = computed(() => Math.max(0, strict.value.emergencyAt - now.value));

const dateText = (t: number) =>
    new Date(t).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' }) +
    ', ' +
    new Date(t).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });

/** What is still missing before strict mode can be turned on */
const missing = computed(() => {
    if (!strict.value.pinSet) return 'Set a PIN first.';
    if (!strict.value.keys.length) return 'Pair a key tag first.';
    if (!s.value.service) return 'Turn on accessibility access first.';
    return '';
});

/** A key tag tapped with Shield closed couldn't turn strict mode on: what's missing, while it still is */
const tagMissing = computed(() => {
    if (strict.value.on) return '';
    const m = tagNote.missing;
    if (m === 'pin' && !strict.value.pinSet) return 'pin';
    if (m === 'admin' && !s.value.admin) return 'admin';
    if (m === 'service' && !s.value.service) return 'service';
    return '';
});
const TAG_NOTES: Record<string, string> = {
    pin: 'Your key tag needs a PIN first.',
    admin: 'Your key tag needs uninstall protection first.',
    service: 'Your key tag needs accessibility access first.',
};
function fixTagMissing() {
    if (tagMissing.value === 'pin') pinOpen.value = true;
    else if (tagMissing.value === 'admin') void Shield.requestAdmin();
    else void Shield.openAccessibility();
}

const pinOpen = ref(false);

// Pairing: name the tag, then hold it
const pairOpen = ref(false);
const keyName = ref('');
function startPair() {
    keyName.value = '';
    pairOpen.value = true;
}
async function pair() {
    pairOpen.value = false;
    const r = await holdKey(
        { op: 'pair', name: keyName.value.trim() },
        'Hold a tag',
        'Hold the tag to the back of your phone.'
    );
    if (r?.key) toast(`${r.key.name} is a key.`);
}
async function removeKey(k: KeyInfo) {
    if (!(await confirmDelete(k.name, 'This tag stops being a key.', 'Remove'))) return;
    await guarded(() => Shield.removeKey({ uid: k.uid }), 'Key removed.');
}

async function turnOn() {
    const ok = await confirmAction(
        'Turn on strict mode?',
        'Only a key tag turns it off. Settings can only get stricter, and Shield cannot be uninstalled.',
        'Turn on'
    );
    if (!ok) return;
    const st = await guarded(() => Shield.strictOn(), 'Strict mode is on.');
    if (st && !st.admin) void Shield.requestAdmin();
}

async function turnOff() {
    const r = await holdKey({ op: 'unlock' }, 'Hold your key tag', 'Hold a paired key tag to the back of your phone.');
    if (r) toast('Strict mode is off.');
}

async function emergency() {
    const ok = await confirmAction(
        'Unlock in 24 hours?',
        'Strict mode turns off in 24 hours. You can cancel until then.',
        'Start'
    );
    if (ok) await guarded(() => Shield.emergency({ request: true }), 'Emergency unlock started.');
}
const cancelEmergency = () => guarded(() => Shield.emergency({ request: false }), 'Emergency unlock cancelled.');

// The block screen, shown natively over the app, for the first app switched on
function previewBlock() {
    const on = PLATFORMS.find((p) => s.value.config.apps[p.key].on);
    void Shield.showBlockScreen({ app: on?.key ?? 'youtube' }).catch((e) => toast(bridgeError(e).message, true));
}

// The screen-time report: on asks for notifications, then usage access (Android's list opens)
const rep = computed(() => s.value.report);
async function setReport(o: { on?: boolean; minute?: number }, done?: string) {
    try {
        state.status = await Shield.setReport(o);
        if (done) toast(done);
    } catch (e) {
        toast(bridgeError(e).message, true);
    }
}
const reportOn = computed({
    get: () => rep.value.on,
    set: (v) => void turnReport(v),
});
async function turnReport(on: boolean) {
    await setReport({ on }, on ? undefined : 'Report off.');
    if (!on) return;
    if (!rep.value.notify) await allowNotifications();
    if (!rep.value.access) void Shield.openUsageAccess();
}
async function allowNotifications() {
    await Shield.allowNotifications().catch(() => null);
    await refresh();
}
function setReportTime(v: string) {
    const m = fromClock(v);
    if (m !== null && m !== rep.value.minute) void setReport({ minute: m }, `Monday at ${toClock(m)}.`);
}

// Backup
const busy = ref(false);
async function exportBackup() {
    busy.value = true;
    try {
        const r = s.value.report;
        const text = JSON.stringify(makeBackup(s.value.config, { on: r.on, minute: r.minute }), null, 2);
        const { saved } = await Shield.saveFile({ name: backupName(), text });
        if (saved) toast('Backup saved.');
    } catch {
        toast('The backup was not saved.', true);
    } finally {
        busy.value = false;
    }
}
async function importBackup() {
    busy.value = true;
    try {
        const { text } = await Shield.openFile();
        if (text === null) return;
        const backup = parseBackup(text);
        const ok = await confirmAction(
            'Replace your settings?',
            "Shield's settings are replaced by the backup's.",
            'Replace'
        );
        if (!ok) return;
        const done = await guarded(() => Shield.setConfig({ config: backup.config }), 'Backup restored.');
        if (done && backup.report) await setReport(backup.report);
    } catch (e) {
        toast(e instanceof Error ? e.message : bridgeError(e).message, true);
    } finally {
        busy.value = false;
    }
}
</script>

<template>
    <SettingsPage :auth="false" :tabs="TABS">
        <template #appearance>
            <!-- No icon: the kit's Appearance rows (Theme, Seed color) have none, so the texts line up -->
            <div class="setting">
                <div class="grow">
                    <div>Block screen</div>
                    <div class="muted small">Shown when a feed is blocked.</div>
                </div>
                <button type="button" class="btn btn-tonal st" @click="previewBlock">
                    <Icon name="play" :size="18" /> Show
                </button>
            </div>
        </template>
        <template #general>
            <section class="card stack">
                <div class="card-head">
                    <Icon name="report" />
                    <h2>Screen time report</h2>
                </div>
                <div>
                    <div class="linked">
                        <SwitchRow
                            v-model="reportOn"
                            label="Weekly report"
                            :hint="reportOn ? 'In Report, and on Monday.' : 'Your screen time, week by week.'"
                            icon="report"
                        />
                    </div>
                    <M3Reveal :show="reportOn">
                        <div class="rows rep-rows">
                            <div class="setting">
                                <Icon name="usage" :size="20" class="muted" />
                                <div class="grow">
                                    <div>Usage access</div>
                                    <div class="muted small">
                                        {{ rep.access ? 'On.' : 'Off: needed to read your screen time.' }}
                                    </div>
                                </div>
                                <button
                                    type="button"
                                    class="btn st"
                                    :class="rep.access ? 'btn-tonal' : 'btn-filled'"
                                    @click="Shield.openUsageAccess()"
                                >
                                    {{ rep.access ? 'Settings' : 'Turn on' }}
                                </button>
                            </div>
                            <div class="setting">
                                <Icon name="bell" :size="20" class="muted" />
                                <div class="grow">
                                    <div>Monday notification</div>
                                    <div class="muted small">
                                        {{
                                            rep.notify
                                                ? `Last week's report at ${toClock(rep.minute)}.`
                                                : 'Notifications are off.'
                                        }}
                                    </div>
                                </div>
                                <button
                                    v-if="!rep.notify"
                                    type="button"
                                    class="btn btn-tonal st"
                                    @click="allowNotifications"
                                >
                                    Allow
                                </button>
                                <label v-else class="tf time">
                                    <span class="lbl">Time</span>
                                    <input
                                        type="time"
                                        :value="toClock(rep.minute)"
                                        @change="setReportTime(($event.target as HTMLInputElement).value)"
                                    />
                                </label>
                            </div>
                        </div>
                    </M3Reveal>
                </div>
            </section>
        </template>
        <template #tab-strict>
            <div class="cols">
                <div class="col">
                    <section class="card stack strict">
                        <div class="card-head">
                            <Icon name="lock" />
                            <h2>Strict mode</h2>
                            <span v-if="strict.on" class="chip">On</span>
                        </div>
                        <p class="muted small lead">
                            {{
                                locked
                                    ? `On since ${dateText(strict.since)}. Locked until ${dateText(strict.lockedUntil)}.`
                                    : strict.on
                                      ? `On since ${dateText(strict.since)}. A key tag turns it off.`
                                      : 'A key tag turns strict mode on and off.'
                            }}
                        </p>
                        <M3Reveal :show="Boolean(tagMissing)">
                            <div class="tag-wrap">
                                <div class="note-card tag-note">
                                    <Icon name="contactless" />
                                    <div class="grow">{{ TAG_NOTES[tagMissing] }}</div>
                                    <button type="button" class="btn btn-tonal st" @click="fixTagMissing">
                                        {{ tagMissing === 'pin' ? 'Set' : 'Turn on' }}
                                    </button>
                                </div>
                            </div>
                        </M3Reveal>

                        <div class="rows">
                            <div class="setting">
                                <Icon name="pin" :size="20" class="muted" />
                                <div class="grow">
                                    <div>PIN</div>
                                    <div class="muted small">
                                        {{ strict.pinSet ? 'Asked before any change.' : 'Not set.' }}
                                    </div>
                                </div>
                                <button type="button" class="btn btn-tonal st" @click="pinOpen = true">
                                    {{ strict.pinSet ? 'Change' : 'Set' }}
                                </button>
                            </div>

                            <div class="setting keys-head">
                                <Icon name="contactless" :size="20" class="muted" />
                                <div class="grow">
                                    <div>Key tags</div>
                                    <div class="muted small">
                                        {{
                                            strict.keys.length
                                                ? strict.on
                                                    ? "Can't change while strict mode is on."
                                                    : 'Any of them turns strict mode on and off.'
                                                : 'An NFC tag that turns strict mode off.'
                                        }}
                                    </div>
                                </div>
                                <button
                                    type="button"
                                    class="btn btn-tonal st"
                                    :disabled="strict.on || !s.nfc.supported"
                                    @click="startPair"
                                >
                                    <Icon name="plus" :size="18" /> Add
                                </button>
                            </div>
                        </div>
                        <TransitionGroup v-if="strict.keys.length" tag="div" name="list" class="linked list-wrap keys">
                            <div v-for="k in strict.keys" :key="k.uid" class="list-row key-row">
                                <Icon name="key" :size="20" />
                                <div class="grow">
                                    <div class="ellipsis">{{ k.name }}</div>
                                    <div class="muted small">Added {{ dateText(k.added) }}</div>
                                </div>
                                <button
                                    v-tip="`Remove ${k.name}`"
                                    type="button"
                                    class="icon-btn st"
                                    :aria-label="`Remove ${k.name}`"
                                    :disabled="strict.on"
                                    @click="removeKey(k)"
                                >
                                    <Icon name="remove" />
                                </button>
                            </div>
                        </TransitionGroup>

                        <!-- One block: the emergency note folds in under the actions and leaves no gap shut -->
                        <div class="end">
                            <div class="actions">
                                <template v-if="!strict.on">
                                    <button
                                        type="button"
                                        class="btn btn-filled st"
                                        :disabled="Boolean(missing)"
                                        @click="turnOn"
                                    >
                                        <Icon name="lock" :size="18" /> Turn on strict mode
                                    </button>
                                    <span v-if="missing" class="muted small">{{ missing }}</span>
                                </template>
                                <template v-else>
                                    <button
                                        v-if="!locked"
                                        type="button"
                                        class="btn btn-filled st"
                                        :disabled="!s.nfc.supported"
                                        @click="turnOff"
                                    >
                                        <Icon name="contactless" :size="18" /> Turn off with a key tag
                                    </button>
                                    <button
                                        v-if="!strict.emergencyAt"
                                        type="button"
                                        class="btn btn-text st"
                                        @click="emergency"
                                    >
                                        Lost your key?
                                    </button>
                                </template>
                            </div>
                            <M3Reveal :show="strict.on && strict.emergencyAt > 0">
                                <div class="em-wrap">
                                    <div class="emergency note-card">
                                        <Icon name="emergency" />
                                        <div class="grow">
                                            <div>Emergency unlock</div>
                                            <div class="small left">
                                                Strict mode turns off in
                                                <RollingText :text="shortLeft(emergencyLeft)" />
                                            </div>
                                        </div>
                                        <button type="button" class="btn btn-tonal st" @click="cancelEmergency">
                                            Cancel
                                        </button>
                                    </div>
                                </div>
                            </M3Reveal>
                        </div>
                    </section>
                </div>
                <div class="col">
                    <StrictTimeCard />
                </div>
            </div>
            <NewPinDialog v-model="pinOpen" :change="strict.pinSet" />
            <M3Dialog v-model="pairOpen" title="Add a key tag">
                <form id="pair" class="form" @submit.prevent="pair">
                    <p class="muted small">Anything on the tag is replaced.</p>
                    <label class="tf">
                        <span class="lbl">Name</span>
                        <input
                            v-model="keyName"
                            type="text"
                            maxlength="40"
                            placeholder="Desk drawer"
                            autocomplete="off"
                        />
                    </label>
                </form>
                <template #actions>
                    <button type="button" class="btn btn-text st" @click="pairOpen = false">Cancel</button>
                    <button type="submit" form="pair" class="btn btn-filled st">Continue</button>
                </template>
            </M3Dialog>
        </template>

        <template #tab-access>
            <div class="cols">
                <div class="col">
                    <section class="card">
                        <div class="card-head">
                            <Icon name="phone" />
                            <h2>Phone access</h2>
                        </div>
                        <div class="setting">
                            <Icon name="accessibility" :size="20" class="muted" />
                            <div class="grow">
                                <div>Accessibility</div>
                                <div class="muted small">
                                    {{ s.service ? 'On: Shield can block.' : 'Needed to block anything.' }}
                                </div>
                            </div>
                            <button
                                type="button"
                                class="btn st"
                                :class="s.service ? 'btn-tonal' : 'btn-filled'"
                                @click="Shield.openAccessibility()"
                            >
                                {{ s.service ? 'Settings' : 'Turn on' }}
                            </button>
                        </div>
                        <div class="setting">
                            <Icon name="shield" :size="20" class="muted" />
                            <div class="grow">
                                <div>Uninstall protection</div>
                                <div class="muted small">
                                    {{
                                        s.admin
                                            ? 'On.'
                                            : strict.on
                                              ? 'Off: turn it on for strict mode.'
                                              : 'Used by strict mode.'
                                    }}
                                </div>
                            </div>
                            <button
                                v-if="!s.admin"
                                type="button"
                                class="btn st"
                                :class="strict.on ? 'btn-filled' : 'btn-tonal'"
                                @click="Shield.requestAdmin()"
                            >
                                Turn on
                            </button>
                        </div>
                        <div class="setting">
                            <Icon name="nfc" :size="20" class="muted" />
                            <div class="grow">
                                <div>NFC</div>
                                <div class="muted small">
                                    {{
                                        !s.nfc.supported
                                            ? 'This phone has no NFC.'
                                            : s.nfc.enabled
                                              ? 'On.'
                                              : 'Off: key tags need it.'
                                    }}
                                </div>
                            </div>
                            <button
                                v-if="s.nfc.supported"
                                type="button"
                                class="btn btn-tonal st"
                                @click="Shield.openNfcSettings()"
                            >
                                {{ s.nfc.enabled ? 'Settings' : 'Turn on' }}
                            </button>
                        </div>
                        <div class="setting">
                            <Icon name="usage" :size="20" class="muted" />
                            <div class="grow">
                                <div>Usage access</div>
                                <div class="muted small">
                                    {{ rep.access ? 'On.' : 'Off: the screen-time report needs it.' }}
                                </div>
                            </div>
                            <button
                                type="button"
                                class="btn st"
                                :class="rep.access || !rep.on ? 'btn-tonal' : 'btn-filled'"
                                @click="Shield.openUsageAccess()"
                            >
                                {{ rep.access ? 'Settings' : 'Turn on' }}
                            </button>
                        </div>
                        <div class="setting">
                            <Icon name="bell" :size="20" class="muted" />
                            <div class="grow">
                                <div>Notifications</div>
                                <div class="muted small">
                                    {{ rep.notify ? 'On.' : "Off: Monday's report needs them." }}
                                </div>
                            </div>
                            <button
                                v-if="!rep.notify"
                                type="button"
                                class="btn btn-tonal st"
                                @click="allowNotifications"
                            >
                                Allow
                            </button>
                        </div>
                    </section>
                </div>
                <div class="col" />
            </div>
        </template>

        <template #tab-backup>
            <div class="cols">
                <div class="col">
                    <section class="card">
                        <div class="card-head">
                            <Icon name="backup" />
                            <h2>Backup</h2>
                        </div>
                        <div class="setting">
                            <div class="grow">
                                <div>Settings</div>
                                <div class="muted small">One file, to keep or move to another phone.</div>
                            </div>
                            <div class="acts">
                                <button type="button" class="btn btn-tonal st" :disabled="busy" @click="exportBackup">
                                    <Icon name="download" :size="18" /> Export
                                </button>
                                <button type="button" class="btn btn-text st" :disabled="busy" @click="importBackup">
                                    <Icon name="restore" :size="18" /> Import
                                </button>
                            </div>
                        </div>
                    </section>
                </div>
                <div class="col" />
            </div>
        </template>
    </SettingsPage>
</template>

<style scoped>
/* A tab's cards: two columns on a wide screen (one card: half the width, never stretched), one on a phone */
.cols {
    display: flex;
    gap: 16px;
    align-items: flex-start;
}
.col {
    flex: 1 1 0;
    min-width: 0;
}
@media (max-width: 900px) {
    .cols {
        flex-direction: column;
        align-items: stretch;
    }
    .col:empty {
        display: none;
    }
}
/* The PIN and key tag rows: one group, lines between them, none under the lead line (as under a head) */
.rows > .setting:first-child {
    border-top: none;
    padding-top: 4px;
}
.lead {
    margin: 0;
}
/* The report's rows fold in under its switch (one block with it): the space above them is inside the fold */
.rep-rows {
    padding-top: 12px;
}
.rep-rows > .setting:first-child {
    border-top: none;
}
.time {
    width: 136px;
    flex: none;
}
/* The remove button's icon, not its 40 px circle, lines up with the switches' edge */
.key-row {
    padding-right: 8px;
}
.actions {
    display: flex;
    align-items: center;
    gap: 8px 12px;
    flex-wrap: wrap;
    padding-top: 12px;
    border-top: 1px solid var(--sch);
}
.em-wrap {
    padding-top: 8px;
}
.tag-wrap {
    padding-top: 12px;
}
.tag-note {
    padding: 14px 16px;
    border-radius: 12px;
}
.emergency {
    padding: 14px 16px;
    border-radius: 12px;
}
.left {
    display: flex;
    gap: 4px;
    font-variant-numeric: tabular-nums;
}
.form {
    display: flex;
    flex-direction: column;
    gap: 16px;
}
.form p {
    margin: 0;
}
</style>

<!-- The kit's settings rows, as its own cards use them (a line between rows, none under the head) -->
<style scoped src="@beedywool/kit/components/settingRows.css"></style>
