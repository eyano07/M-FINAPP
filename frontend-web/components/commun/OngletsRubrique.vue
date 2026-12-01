<script setup lang="ts">
import { useDisplay } from 'vuetify'
import { useOngletsRubrique, type IdRubrique } from '~/composables/useRubriques'

// Onglets d'une rubrique (01/12/2026, composables/useRubriques.ts) : onglets sur ordinateur ; sur téléphone, une grille
// de boutons à libellés courts, tous visibles sans défilement, l'onglet ouvert en couleur.
const props = defineProps<{ rubrique: IdRubrique }>()
const route = useRoute()
const display = useDisplay()
const onglets = useOngletsRubrique(props.rubrique)
const mobile = computed(() => display.smAndDown.value)
/** Onglet ouvert : celui de la page, ou dont la page est une sous-page (le plus précis l'emporte). */
const actif = computed(() => onglets.value
  .filter(o => route.path === o.to || route.path.startsWith(`${o.to}/`))
  .sort((a, b) => b.to.length - a.to.length)[0]?.to)
const colonnes = computed(() => (onglets.value.length === 2 || onglets.value.length === 4 ? 2 : 3))
</script>

<template>
  <template v-if="onglets.length > 1">
    <nav
      v-if="mobile"
      class="rubrique-mobile mb-4 no-print"
      :style="{ '--colonnes': colonnes }"
      aria-label="Pages de la rubrique"
    >
      <NuxtLink
        v-for="o in onglets"
        :key="o.to"
        :to="o.to"
        class="rubrique-mobile__onglet"
        :class="{ 'rubrique-mobile__onglet--actif': o.to === actif }"
        :aria-current="o.to === actif ? 'page' : undefined"
      >
        <v-icon :icon="o.icone" size="20" />
        <span>{{ o.court }}</span>
      </NuxtLink>
    </nav>
    <v-tabs
      v-else
      :model-value="actif"
      color="primary"
      class="rubrique-onglets mb-4 no-print"
      show-arrows
    >
      <v-tab v-for="o in onglets" :key="o.to" :value="o.to" :to="o.to" :prepend-icon="o.icone">{{ o.titre }}</v-tab>
    </v-tabs>
  </template>
</template>

<style scoped>
.rubrique-onglets { border-bottom: 1px solid var(--hairline); }

.rubrique-mobile { display: grid; gap: 6px; grid-template-columns: repeat(var(--colonnes, 3), 1fr); }
.rubrique-mobile__onglet {
  display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2px; min-height: 58px;
  padding: 6px 4px; border: 1px solid var(--hairline); border-radius: 14px; background: var(--surface);
  color: var(--ink-soft); font-size: 0.8rem; font-weight: 600; line-height: 1.15; text-align: center; text-decoration: none;
  transition: background 0.15s, color 0.15s;
}
.rubrique-mobile__onglet--actif {
  color: #fff; border-color: transparent;
  background: linear-gradient(135deg, var(--color-primary), color-mix(in srgb, var(--color-primary) 75%, #0f766e));
  box-shadow: 0 4px 12px color-mix(in srgb, var(--color-primary) 30%, transparent);
}
.rubrique-mobile__onglet:focus-visible { outline: 2px solid var(--color-primary); outline-offset: 2px; }
</style>
