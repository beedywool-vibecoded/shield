<script setup lang="ts">
// The week's image before it leaves: a preview, then Copy (the clipboard, to paste in a chat) or
// Share (Android's share sheet). The image is made before the dialog opens (ReportView), so the
// dialog opens with it and keeps its height.
import { ref } from 'vue';
import Icon from '@beedywool/kit/components/Icon.vue';
import M3Dialog from '@beedywool/kit/components/M3Dialog.vue';
import ShapeLoader from '@beedywool/kit/components/ShapeLoader.vue';
import { toast } from '@beedywool/kit/lib/ui';
import { Shield, bridgeError } from '@/lib/shield';

const open = defineModel<boolean>({ required: true });
const props = defineProps<{ image: string; title: string }>();

const busy = ref<'' | 'copy' | 'share'>('');
async function send(action: 'copy' | 'share') {
    busy.value = action;
    try {
        await Shield.shareImage({ data: props.image, action });
        if (action === 'copy') toast('Image copied.');
    } catch (e) {
        toast(bridgeError(e).message, true);
    } finally {
        busy.value = '';
    }
}
</script>

<template>
    <M3Dialog v-model="open" title="Share your week">
        <div class="preview">
            <img v-if="image" :src="image" :alt="`${title}: the image to share`" />
        </div>
        <template #actions>
            <button type="button" class="btn btn-tonal st" :disabled="!!busy" @click="send('copy')">
                <ShapeLoader v-if="busy === 'copy'" small />
                <Icon v-else name="copy" :size="18" />
                Copy
            </button>
            <button type="button" class="btn btn-filled st" :disabled="!!busy" @click="send('share')">
                <ShapeLoader v-if="busy === 'share'" small />
                <Icon v-else name="share" :size="18" />
                Share
            </button>
        </template>
    </M3Dialog>
</template>

<style scoped>
.preview {
    display: flex;
    justify-content: center;
}
/* Story size (9:16), as tall as the screen allows */
.preview img {
    display: block;
    height: min(60vh, 640px);
    width: auto;
    max-width: 100%;
    border-radius: 16px;
    background: var(--sch);
    box-shadow: 0 1px 3px rgb(0 0 0 / 0.2);
}
</style>
