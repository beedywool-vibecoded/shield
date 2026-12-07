<script setup lang="ts">
// An app's own icon (read from the phone when the report opens), or its first letter until then.
defineProps<{ src: string; label: string; size: number }>();
</script>

<template>
    <img v-if="src" class="app-icon" :src="src" alt="" :width="size" :height="size" />
    <span
        v-else
        class="app-icon letter"
        :style="{ width: `${size}px`, height: `${size}px`, fontSize: `${size * 0.45}px` }"
        >{{ label.charAt(0) }}</span
    >
</template>

<style scoped>
.app-icon {
    flex: none;
    display: block;
    border-radius: 28%;
}
.letter {
    display: grid;
    place-items: center;
    background: var(--pc);
    color: var(--on-pc);
    font-weight: 600;
}
</style>
