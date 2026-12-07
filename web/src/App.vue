<script setup lang="ts">
// Root: the shell with the current page once Shield's status is read, the PIN and key tag dialogs,
// confirmations and the snackbar. No sign-in: everything stays on the phone.
import { computed, onMounted } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { App as CapApp } from '@capacitor/app';
import { pageLeft } from '@beedywool/kit/lib/pageLeave';
import AppShell from '@beedywool/kit/components/AppShell.vue';
import AppSnackbar from '@beedywool/kit/components/AppSnackbar.vue';
import ShapeLoader from '@beedywool/kit/components/ShapeLoader.vue';
import ConfirmDialog from '@beedywool/kit/components/ConfirmDialog.vue';
import { pageKey as keyOf } from '@beedywool/kit/lib/settingsTabs';
import PinDialog from './components/PinDialog.vue';
import HoldKeyDialog from './components/HoldKeyDialog.vue';
import { nav } from './app';
import { refresh, state, takeLaunch } from './lib/state';
import { syncTheme } from './lib/themeSync';

const route = useRoute();
const router = useRouter();
const pageKey = computed(() => keyOf(route));

const go = (path: string) => void router.push(path);

onMounted(() => {
    void refresh();
    syncTheme();
    void takeLaunch(go);
    // Back from Android's settings (accessibility, device admin, NFC): read the status again; a key
    // tag that couldn't turn strict mode on opens the Strict tab
    void CapApp.addListener('resume', () => {
        void refresh();
        void takeLaunch(go);
    }).catch(() => {});
});
</script>

<template>
    <div v-if="!state.loaded" class="boot"><ShapeLoader /></div>
    <AppShell v-else :nav="nav(Boolean(state.status?.report?.on))">
        <RouterView v-slot="{ Component }">
            <Transition name="page" mode="out-in" @after-leave="pageLeft">
                <component :is="Component" :key="pageKey" />
            </Transition>
        </RouterView>
    </AppShell>
    <PinDialog />
    <HoldKeyDialog />
    <ConfirmDialog />
    <AppSnackbar />
</template>

<style scoped>
.boot {
    min-height: 100vh;
    display: grid;
    place-items: center;
}
</style>
