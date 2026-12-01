<script setup lang="ts">
/**
 * Onglets du module Budgets (01/12/2026) : une seule entrée « Budgets » dans le menu, puis les budgets, le budget
 * consolidé, les simulations, les projets à budgéter et les services budgétaires en onglets en haut de chaque page.
 * Chaque onglet garde sa propre adresse (liens et notifications inchangés) et ne s'affiche que pour les rôles qui
 * ont accès à sa page.
 */
import { useDisplay } from 'vuetify'
import { estApplicationMobile, routePermiseDansApplication } from '~/utils/applicationMobile'

// Sur téléphone, les onglets deviennent une grille de boutons (libellés courts), tous visibles sans défilement.
interface Onglet { titre: string; court: string; icone: string; to: string; roles: string[] }

const TOUS = ['ADMIN', 'DFIN', 'DA', 'DG', 'COMPTABLE', 'CAISSIER']
const ONGLETS: Onglet[] = [
  { titre: 'Budgets', court: 'Budgets', icone: 'mdi-chart-box-outline', to: '/budgets', roles: TOUS },
  { titre: 'Budget consolidé', court: 'Consolidé', icone: 'mdi-sigma', to: '/budgets/consolide', roles: TOUS },
  { titre: 'Simulations', court: 'Simulations', icone: 'mdi-flask-outline', to: '/budgets/simulations', roles: ['COMPTABLE', 'DFIN'] },
  { titre: 'Projets à budgéter', court: 'Projets', icone: 'mdi-briefcase-plus-outline', to: '/budgets/projets', roles: ['COMPTABLE', 'DFIN'] },
  { titre: 'Services budgétaires', court: 'Services', icone: 'mdi-account-group-outline', to: '/budgets/services', roles: TOUS },
]

const auth = useAuthStore()
const route = useRoute()
const application = estApplicationMobile()
const display = useDisplay()
const mobile = computed(() => display.smAndDown.value)

const onglets = computed(() => ONGLETS.filter(o => auth.hasAnyRole(o.roles)
  && (!application || routePermiseDansApplication(o.to, auth.user?.roles ?? []))))
const actif = computed(() => onglets.value.find(o => o.to === route.path)?.to ?? '/budgets')
</script>

<template>
  <template v-if="onglets.length > 1">
    <nav v-if="mobile" class="budget-mobile mb-4 no-print" :class="`budget-mobile--${Math.min(onglets.length, 3)}`" aria-label="Budgets">
      <NuxtLink
        v-for="o in onglets"
        :key="o.to"
        :to="o.to"
        class="budget-mobile__onglet"
        :class="{ 'budget-mobile__onglet--actif': o.to === actif }"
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
      class="onglets-budget mb-4 no-print"
      show-arrows
    >
      <v-tab v-for="o in onglets" :key="o.to" :value="o.to" :to="o.to" :prepend-icon="o.icone">{{ o.titre }}</v-tab>
    </v-tabs>
  </template>
</template>

<style scoped>
.onglets-budget { border-bottom: 1px solid var(--hairline); }

.budget-mobile { display: grid; gap: 6px; grid-template-columns: repeat(3, 1fr); }
.budget-mobile--2 { grid-template-columns: repeat(2, 1fr); }
.budget-mobile__onglet {
  display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2px; min-height: 58px;
  padding: 6px 4px; border: 1px solid var(--hairline); border-radius: 14px; background: var(--surface);
  color: var(--ink-soft); font-size: 0.8rem; font-weight: 600; line-height: 1.15; text-align: center; text-decoration: none;
  transition: background 0.15s, color 0.15s;
}
.budget-mobile__onglet--actif {
  color: #fff; border-color: transparent;
  background: linear-gradient(135deg, var(--color-primary), color-mix(in srgb, var(--color-primary) 75%, #0f766e));
  box-shadow: 0 4px 12px color-mix(in srgb, var(--color-primary) 30%, transparent);
}
.budget-mobile__onglet:focus-visible { outline: 2px solid var(--color-primary); outline-offset: 2px; }
</style>
