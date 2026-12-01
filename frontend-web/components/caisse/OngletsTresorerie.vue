<script setup lang="ts">
// Onglets de la trésorerie (01/12/2026) : caisse, banque, mobile money et leurs journaux, selon les droits de l'agent.
const route = useRoute()
const onglets = useOngletsTresorerie()
const actif = computed(() => onglets.value.find(o => o.to === route.path)?.to)
</script>

<template>
  <v-tabs
    v-if="onglets.length > 1"
    :model-value="actif"
    color="primary"
    class="onglets-tresorerie mb-4 no-print"
    show-arrows
  >
    <v-tab v-for="o in onglets" :key="o.to" :value="o.to" :to="o.to" :prepend-icon="o.icone">{{ o.titre }}</v-tab>
  </v-tabs>
</template>

<style scoped>
.onglets-tresorerie { border-bottom: 1px solid var(--hairline); }
</style>
