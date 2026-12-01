<script setup lang="ts">
/**
 * Onglets du module Budgets (01/12/2026) : une seule entrée « Budgets » dans le menu, puis les budgets, le budget
 * consolidé, les simulations, les projets à budgéter et les services budgétaires en onglets en haut de chaque page.
 * Chaque onglet garde sa propre adresse (liens et notifications inchangés) et ne s'affiche que pour les rôles qui
 * ont accès à sa page.
 */
import { estApplicationMobile, routePermiseDansApplication } from '~/utils/applicationMobile'

interface Onglet { titre: string; icone: string; to: string; roles: string[] }

const TOUS = ['ADMIN', 'DFIN', 'DA', 'DG', 'COMPTABLE', 'CAISSIER']
const ONGLETS: Onglet[] = [
  { titre: 'Budgets', icone: 'mdi-chart-box-outline', to: '/budgets', roles: TOUS },
  { titre: 'Budget consolidé', icone: 'mdi-sigma', to: '/budgets/consolide', roles: TOUS },
  { titre: 'Simulations', icone: 'mdi-flask-outline', to: '/budgets/simulations', roles: ['COMPTABLE', 'DFIN'] },
  { titre: 'Projets à budgéter', icone: 'mdi-briefcase-plus-outline', to: '/budgets/projets', roles: ['COMPTABLE', 'DFIN'] },
  { titre: 'Services budgétaires', icone: 'mdi-account-group-outline', to: '/budgets/services', roles: TOUS },
]

const auth = useAuthStore()
const route = useRoute()
const application = estApplicationMobile()

const onglets = computed(() => ONGLETS.filter(o => auth.hasAnyRole(o.roles)
  && (!application || routePermiseDansApplication(o.to, auth.user?.roles ?? []))))
const actif = computed(() => onglets.value.find(o => o.to === route.path)?.to ?? '/budgets')
</script>

<template>
  <v-tabs
    v-if="onglets.length > 1"
    :model-value="actif"
    color="primary"
    class="onglets-budget mb-4 no-print"
    show-arrows
  >
    <v-tab v-for="o in onglets" :key="o.to" :value="o.to" :to="o.to" :prepend-icon="o.icone">{{ o.titre }}</v-tab>
  </v-tabs>
</template>

<style scoped>
.onglets-budget { border-bottom: 1px solid var(--hairline); }
</style>
