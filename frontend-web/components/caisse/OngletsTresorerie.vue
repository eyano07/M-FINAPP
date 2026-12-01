<script setup lang="ts">
import { useDisplay } from 'vuetify'
import { useOngletsRubrique } from '~/composables/useRubriques'

// Onglets de la trésorerie (01/12/2026) : caisse, banque, mobile money et leurs journaux, selon les droits de l'agent.
// Sur téléphone, les six onglets ne tiennent pas sur une ligne : on choisit d'abord le canal (Caisse, Banque, Mobile
// Money), puis, si l'agent a les deux, l'écran d'opérations ou le journal. Tout reste visible, sans défilement.
const route = useRoute()
const display = useDisplay()
const onglets = useOngletsRubrique('tresorerie')
const actif = computed(() => onglets.value.find(o => o.to === route.path)?.to)
const mobile = computed(() => display.smAndDown.value)

interface Canal { racine: string; titre: string; icone: string; operations?: string; journal?: string }
const CANAUX = [
  { racine: '/caisse', titre: 'Caisse', icone: 'mdi-cash-register' },
  { racine: '/banque', titre: 'Banque', icone: 'mdi-bank' },
  { racine: '/mobile-money', titre: 'Mobile Money', icone: 'mdi-cellphone' },
]
const canaux = computed<Canal[]>(() => CANAUX.map(c => ({
  ...c,
  operations: onglets.value.find(o => o.to === c.racine)?.to,
  journal: onglets.value.find(o => o.to === `${c.racine}/journal`)?.to,
})).filter(c => c.operations || c.journal))

const canalActif = computed(() => canaux.value.find(c => route.path === c.racine || route.path.startsWith(`${c.racine}/`)))
const vueActive = computed(() => (route.path.endsWith('/journal') ? 'journal' : 'operations'))

/** Changer de canal garde la même vue (opérations ou journal) quand elle existe sur le nouveau canal. */
function choisirCanal(c: Canal) {
  const cible = vueActive.value === 'journal' ? (c.journal ?? c.operations) : (c.operations ?? c.journal)
  if (cible && cible !== route.path) void navigateTo(cible)
}
function choisirVue(v: 'operations' | 'journal') {
  const c = canalActif.value
  const cible = c && (v === 'journal' ? c.journal : c.operations)
  if (cible && cible !== route.path) void navigateTo(cible)
}
</script>

<template>
  <template v-if="onglets.length > 1">
    <!-- Téléphone : canal puis vue, en boutons pleine largeur. -->
    <nav v-if="mobile" class="tresorerie-mobile mb-4 no-print" aria-label="Trésorerie">
      <div v-if="canaux.length > 1" class="tresorerie-mobile__canaux">
        <button
          v-for="c in canaux"
          :key="c.racine"
          type="button"
          class="tresorerie-mobile__canal"
          :class="{ 'tresorerie-mobile__canal--actif': canalActif?.racine === c.racine }"
          :aria-current="canalActif?.racine === c.racine ? 'page' : undefined"
          @click="choisirCanal(c)"
        >
          <v-icon :icon="c.icone" size="20" />
          <span>{{ c.titre }}</span>
        </button>
      </div>
      <div v-if="canalActif?.operations && canalActif?.journal" class="tresorerie-mobile__vues">
        <button
          type="button"
          class="tresorerie-mobile__vue"
          :class="{ 'tresorerie-mobile__vue--actif': vueActive === 'operations' }"
          @click="choisirVue('operations')"
        >
          <v-icon icon="mdi-swap-horizontal" size="18" />Opérations
        </button>
        <button
          type="button"
          class="tresorerie-mobile__vue"
          :class="{ 'tresorerie-mobile__vue--actif': vueActive === 'journal' }"
          @click="choisirVue('journal')"
        >
          <v-icon icon="mdi-notebook-outline" size="18" />Journal
        </button>
      </div>
    </nav>

    <v-tabs
      v-else
      :model-value="actif"
      color="primary"
      class="onglets-tresorerie mb-4 no-print"
      show-arrows
    >
      <v-tab v-for="o in onglets" :key="o.to" :value="o.to" :to="o.to" :prepend-icon="o.icone">{{ o.titre }}</v-tab>
    </v-tabs>
  </template>
</template>

<style scoped>
.onglets-tresorerie { border-bottom: 1px solid var(--hairline); }

.tresorerie-mobile { display: flex; flex-direction: column; gap: 8px; }
.tresorerie-mobile__canaux { display: grid; grid-auto-columns: 1fr; grid-auto-flow: column; gap: 6px; }
.tresorerie-mobile__canal {
  display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2px; min-height: 58px;
  padding: 6px 4px; border: 1px solid var(--hairline); border-radius: 14px; background: var(--surface);
  color: var(--ink-soft); font: inherit; font-size: 0.8rem; font-weight: 600; line-height: 1.15; text-align: center; cursor: pointer;
  transition: background 0.15s, color 0.15s, border-color 0.15s;
}
.tresorerie-mobile__canal--actif {
  color: #fff; border-color: transparent;
  background: linear-gradient(135deg, var(--color-primary), color-mix(in srgb, var(--color-primary) 75%, #0f766e));
  box-shadow: 0 4px 12px color-mix(in srgb, var(--color-primary) 30%, transparent);
}
.tresorerie-mobile__vues {
  display: grid; grid-template-columns: 1fr 1fr; gap: 4px; padding: 4px; border-radius: 12px;
  background: color-mix(in srgb, var(--color-primary) 8%, var(--surface));
}
.tresorerie-mobile__vue {
  display: flex; align-items: center; justify-content: center; gap: 6px; min-height: 40px; border: none; border-radius: 9px;
  background: transparent; color: var(--ink-soft); font: inherit; font-size: 0.86rem; font-weight: 600; cursor: pointer;
}
.tresorerie-mobile__vue--actif { background: var(--surface); color: var(--color-primary); box-shadow: 0 1px 3px rgba(15, 23, 42, 0.12); }
.tresorerie-mobile__canal:focus-visible,
.tresorerie-mobile__vue:focus-visible { outline: 2px solid var(--color-primary); outline-offset: 2px; }
</style>
