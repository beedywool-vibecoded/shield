<script setup lang="ts">
// Waiting for a key tag (lib/keyScan.ts): one floating dialog with the shape loader and one line,
// Cancel to stop. The line changes when a wrong tag touches or a tag moves away too early.
import { computed } from 'vue';
import M3Dialog from '@beedywool/kit/components/M3Dialog.vue';
import ShapeLoader from '@beedywool/kit/components/ShapeLoader.vue';
import { cancelKey, keyScan } from '@/lib/keyScan';

const open = computed({
    get: () => keyScan.open,
    set: (v) => !v && keyScan.open && cancelKey(),
});
</script>

<template>
    <M3Dialog v-model="open" :title="keyScan.title" no-close>
        <div class="wait">
            <ShapeLoader contained />
            <p class="muted">{{ keyScan.hint }}</p>
        </div>
        <template #actions>
            <button type="button" class="btn btn-text st" @click="cancelKey">Cancel</button>
        </template>
    </M3Dialog>
</template>

<style scoped>
.wait {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 16px;
    padding: 8px 0;
    text-align: center;
}
.wait p {
    margin: 0;
}
</style>
