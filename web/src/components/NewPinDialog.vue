<script setup lang="ts">
// Choose strict mode's PIN: 4 to 8 digits, typed twice. The native side keeps only its hash.
import { computed, ref, watch } from 'vue';
import M3Dialog from '@beedywool/kit/components/M3Dialog.vue';
import { Shield } from '@/lib/shield';
import { guarded } from '@/lib/state';

const open = defineModel<boolean>({ required: true });
const props = defineProps<{ change?: boolean }>();

const pin = ref('');
const again = ref('');
const busy = ref(false);
watch(open, (v) => {
    if (!v) return;
    pin.value = '';
    again.value = '';
});
const digits = (v: string) => v.replace(/\D/g, '').slice(0, 8);
const mismatch = computed(
    () => again.value.length >= pin.value.length && again.value.length > 0 && again.value !== pin.value
);
const valid = computed(() => /^\d{4,8}$/.test(pin.value) && pin.value === again.value);

async function save() {
    if (!valid.value) return;
    busy.value = true;
    const ok = await guarded(() => Shield.setPin({ pin: pin.value }), props.change ? 'PIN changed.' : 'PIN set.');
    busy.value = false;
    if (ok) open.value = false;
}
</script>

<template>
    <M3Dialog v-model="open" :title="change ? 'Change the PIN' : 'Set a PIN'">
        <form id="new-pin" class="form" @submit.prevent="save">
            <p class="muted small">4 to 8 digits. Strict mode asks for it before any change.</p>
            <label class="tf">
                <span class="lbl">PIN</span>
                <input
                    :value="pin"
                    type="password"
                    inputmode="numeric"
                    autocomplete="new-password"
                    maxlength="8"
                    @input="pin = digits(($event.target as HTMLInputElement).value)"
                />
            </label>
            <label class="tf" :class="{ bad: mismatch }">
                <span class="lbl">{{ mismatch ? "The PINs don't match" : 'Again' }}</span>
                <input
                    :value="again"
                    type="password"
                    inputmode="numeric"
                    autocomplete="new-password"
                    maxlength="8"
                    @input="again = digits(($event.target as HTMLInputElement).value)"
                />
            </label>
        </form>
        <template #actions>
            <button type="button" class="btn btn-text st" @click="open = false">Cancel</button>
            <button type="submit" form="new-pin" class="btn btn-filled st" :disabled="busy || !valid">Save</button>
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
