<script setup lang="ts">
// Strict mode: changing a setting asks for the PIN once (lib/state.ts askPin). The native side checks
// it and opens a 5-minute window; a wrong PIN says so in the field's label.
import { computed, nextTick, ref, watch } from 'vue';
import M3Dialog from '@beedywool/kit/components/M3Dialog.vue';
import { Shield, bridgeError } from '@/lib/shield';
import { pinAsk, state } from '@/lib/state';

const open = computed({
    get: () => pinAsk.open,
    set: (v) => !v && pinAsk.done?.(false),
});
const pin = ref('');
const error = ref('');
const busy = ref(false);
const field = ref<HTMLInputElement>();
watch(open, async (v) => {
    if (!v) return;
    pin.value = '';
    error.value = '';
    await nextTick();
    field.value?.focus();
});
const digits = (v: string) => v.replace(/\D/g, '').slice(0, 8);

async function send() {
    if (pin.value.length < 4 || busy.value) return;
    busy.value = true;
    try {
        state.status = await Shield.unlockPin({ pin: pin.value });
        pinAsk.done?.(true);
    } catch (e) {
        error.value = bridgeError(e).message;
        pin.value = '';
    } finally {
        busy.value = false;
    }
}
</script>

<template>
    <M3Dialog v-model="open" title="Enter your PIN" no-close>
        <form id="pin-ask" class="form" @submit.prevent="send">
            <p class="muted small">Strict mode is on.</p>
            <label class="tf" :class="{ bad: error }">
                <span class="lbl">{{ error || 'PIN' }}</span>
                <input
                    ref="field"
                    :value="pin"
                    type="password"
                    inputmode="numeric"
                    autocomplete="off"
                    maxlength="8"
                    @input="pin = digits(($event.target as HTMLInputElement).value)"
                />
            </label>
        </form>
        <template #actions>
            <button type="button" class="btn btn-text st" @click="open = false">Cancel</button>
            <button type="submit" form="pin-ask" class="btn btn-filled st" :disabled="busy || pin.length < 4">
                Continue
            </button>
        </template>
    </M3Dialog>
</template>

<style scoped>
.form {
    display: flex;
    flex-direction: column;
    gap: 16px;
}
.form p {
    margin: 0;
}
.tf input {
    letter-spacing: 0.3em;
}
.tf.bad {
    border-bottom-color: var(--error);
}
.tf.bad .lbl {
    color: var(--error);
}
</style>
