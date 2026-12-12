<script setup>
// How much of a quota is used: a bar and its percentage, or "No limit" when percent is -1.
defineProps({ percent: { type: Number, required: true } });
</script>

<template>
  <span :class="['meter', { full: percent >= 100 }]"><span :style="{ width: `${Math.max(percent, 0)}%` }"></span></span>
  <span class="meter-label">{{ percent < 0 ? 'No limit' : `${percent}%` }}</span>
</template>
