<script setup lang="ts">
/**
 * Simulations de budget (30/11/2026, V175) : une fois un budget envoyé au DA (ou au DFIN pour vérification), le comptable
 * ou le DFIN en ouvre une simulation, brouillon de travail hors circuit. Le budget envoyé ne change pas pendant la
 * simulation ; une fois au point, « Mettre à jour » remplace ses lignes, il reste à approuver par le DA (le DG en reçoit
 * une copie) et la simulation disparaît.
 */
import { fmtMontant, statutBudget } from '~/composables/useBudget'

definePageMeta({ module: 'BUDGET', roles: ['COMPTABLE', 'DFIN'] })
useHead({ title: 'Simulations de budget' })

interface Ligne { section: string, montantPrevu: number }
interface Budget {
  id: number, reference: string, intitule: string, libellePeriode: string, statut: string, elaboreParNom: string | null,
  dateCreation: string, lignes: Ligne[], totalCharges: number, totalInvestissements: number, totalProduits: number,
  simulationDeId: number | null, simulationDeReference: string | null, simulationDeStatut: string | null
}

const api = useApi()
const rolesStore = useRolesStore()
const lDA = computed(() => rolesStore.libelle('DA'))
const simulations = ref<Budget[]>([])
const origines = reactive<Record<number, Budget>>({})
const candidats = ref<any[]>([])
const chargement = ref(false)
const erreur = ref('')
const succes = ref('')
const enCours = ref<string>('')
const aConfirmer = ref<Budget | null>(null)
const aSupprimer = ref<Budget | null>(null)

const depenses = (b: { totalCharges: number, totalInvestissements: number }) => Number(b.totalCharges || 0) + Number(b.totalInvestissements || 0)
const ENVOYES = ['SOUMIS', 'A_VERIFIER_DFIN']

async function charger() {
  chargement.value = true
  erreur.value = ''
  try {
    const [sims, liste] = await Promise.all([api<Budget[]>('/budgets/simulations'), api<any[]>('/budgets')])
    simulations.value = sims
    const avecSimulation = new Set(sims.map(s => s.simulationDeId))
    // Budgets de projet exclus (03/12/2026) : ils se modifient depuis les besoins du projet, côté logistique.
    candidats.value = liste.filter(b => ENVOYES.includes(b.statut) && !avecSimulation.has(b.id) && b.typeBudget !== 'SECONDAIRE')
    await Promise.all(sims.filter(s => s.simulationDeId).map(async (s) => {
      origines[s.simulationDeId!] = await api<Budget>(`/budgets/${s.simulationDeId}`).catch(() => null as any)
    }))
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Simulations indisponibles.')
  } finally {
    chargement.value = false
  }
}
onMounted(charger)

async function simuler(id: number) {
  enCours.value = `sim-${id}`
  try {
    const s = await api<Budget>(`/budgets/${id}/simulation`, { method: 'POST' })
    await navigateTo(`/budgets/${s.id}/modifier`)
  } catch (e) {
    erreur.value = messageErreurApi(e, 'La simulation n’a pas pu être ouverte.')
  } finally {
    enCours.value = ''
  }
}

async function appliquer() {
  const s = aConfirmer.value
  aConfirmer.value = null
  if (!s) return
  enCours.value = `maj-${s.id}`
  try {
    const b = await api<Budget>(`/budgets/${s.id}/appliquer-simulation`, { method: 'POST' })
    succes.value = `${b.reference} mis à jour depuis la simulation : il reste à approuver par le ${lDA.value}, le DG en a reçu une copie.`
    await charger()
  } catch (e) {
    erreur.value = messageErreurApi(e, 'La mise à jour a échoué.')
  } finally {
    enCours.value = ''
  }
}

async function supprimer() {
  const s = aSupprimer.value
  aSupprimer.value = null
  if (!s) return
  enCours.value = `sup-${s.id}`
  try {
    await api(`/budgets/${s.id}`, { method: 'DELETE' })
    succes.value = `Simulation ${s.reference} supprimée : ${s.simulationDeReference} n’a pas changé.`
    await charger()
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Suppression impossible.')
  } finally {
    enCours.value = ''
  }
}

const ecart = (s: Budget) => {
  const o = s.simulationDeId ? origines[s.simulationDeId] : null
  return o ? depenses(s) - depenses(o) : null
}
</script>

<template>
  <div>
    <CommunOngletsRubrique rubrique="budgets" />
    <div class="page-head">
      <div>
        <h1 class="page-title">Simulations de budget</h1>
        <p class="page-sub">Brouillons de travail des budgets envoyés au {{ lDA }} : simulez, puis mettez à jour le budget envoyé</p>
      </div>
      <v-btn variant="text" prepend-icon="mdi-arrow-left" to="/budgets">Budgets</v-btn>
    </div>

    <v-alert type="info" variant="tonal" density="compact" class="mb-4" icon="mdi-flask-outline">
      Une simulation est une copie en brouillon d’un budget envoyé au {{ lDA }} (ou à vérifier par le DFIN) : elle ne suit pas le
      circuit et le budget envoyé ne change pas pendant que vous la modifiez. Une fois au point, le comptable ou le DFIN
      <strong>met à jour le budget envoyé</strong> : ses lignes sont remplacées, il reste à approuver par le {{ lDA }} — seul
      à l’approuver — et le DG en reçoit une copie en lecture seule.
    </v-alert>
    <v-alert v-if="erreur" type="error" variant="tonal" class="mb-4" closable @click:close="erreur = ''">{{ erreur }}</v-alert>
    <v-alert v-if="succes" type="success" variant="tonal" class="mb-4" closable @click:close="succes = ''">{{ succes }}</v-alert>

    <v-card class="classroom-card mb-4">
      <div class="pa-4 pb-2 font-weight-bold">Simulations en cours ({{ simulations.length }})</div>
      <v-progress-linear v-if="chargement" indeterminate color="primary" />
      <div v-if="!chargement && !simulations.length" class="text-center text-medium-emphasis py-6">
        Aucune simulation en cours.
      </div>
      <div class="sim-grille">
        <div v-for="s in simulations" :key="s.id" class="sim-carte">
          <div class="d-flex align-center ga-2 flex-wrap">
            <v-icon icon="mdi-flask-outline" color="deep-purple" />
            <NuxtLink :to="`/budgets/${s.id}`" class="font-weight-bold">{{ s.intitule }}</NuxtLink>
            <v-spacer />
            <v-chip size="small" variant="tonal" :color="statutBudget(s.simulationDeStatut).color">
              {{ s.simulationDeReference }} · {{ statutBudget(s.simulationDeStatut).label }}
            </v-chip>
          </div>
          <div class="text-caption text-medium-emphasis mt-1">
            {{ s.libellePeriode }} · ouverte par {{ s.elaboreParNom || '—' }} le {{ new Date(s.dateCreation).toLocaleDateString('fr-FR') }}
          </div>
          <div class="sim-chiffres">
            <span>Dépenses simulées <b>{{ fmtMontant(depenses(s)) }} USD</b></span>
            <span v-if="s.simulationDeId && origines[s.simulationDeId]">Budget envoyé <b>{{ fmtMontant(depenses(origines[s.simulationDeId])) }} USD</b></span>
            <span v-if="ecart(s) !== null" :class="ecart(s)! > 0 ? 'text-error' : ecart(s)! < 0 ? 'text-success' : ''">
              Écart <b>{{ ecart(s)! > 0 ? '+' : '' }}{{ fmtMontant(ecart(s)) }} USD</b>
            </span>
          </div>
          <div v-if="!ENVOYES.includes(s.simulationDeStatut || '')" class="text-caption text-error mt-1">
            {{ s.simulationDeReference }} n’attend plus d’approbation : cette simulation ne peut plus le mettre à jour.
          </div>
          <div class="d-flex flex-wrap ga-2 mt-3">
            <v-btn size="small" color="primary" variant="tonal" prepend-icon="mdi-pencil" :to="`/budgets/${s.id}/modifier`">Modifier</v-btn>
            <v-btn size="small" color="deep-purple" prepend-icon="mdi-file-sync-outline" :disabled="!ENVOYES.includes(s.simulationDeStatut || '')"
              :loading="enCours === `maj-${s.id}`" @click="aConfirmer = s">Mettre à jour le budget envoyé</v-btn>
            <v-btn size="small" color="error" variant="text" prepend-icon="mdi-delete-outline" :loading="enCours === `sup-${s.id}`" @click="aSupprimer = s">Supprimer</v-btn>
          </div>
        </div>
      </div>
    </v-card>

    <v-card class="classroom-card">
      <div class="pa-4 pb-2 font-weight-bold">Budgets envoyés, sans simulation ({{ candidats.length }})</div>
      <div v-if="!chargement && !candidats.length" class="text-center text-medium-emphasis py-6">
        Aucun budget envoyé au {{ lDA }} ou au DFIN à simuler.
      </div>
      <v-list v-else density="comfortable">
        <v-list-item v-for="b in candidats" :key="b.id" :to="`/budgets/${b.id}`">
          <v-list-item-title class="font-weight-medium">{{ b.reference }} — {{ b.intitule }}</v-list-item-title>
          <v-list-item-subtitle>{{ b.libellePeriode }} · {{ statutBudget(b.statut).label }} · {{ fmtMontant(b.prevuDepenses) }} USD de dépenses</v-list-item-subtitle>
          <template #append>
            <v-btn size="small" color="deep-purple" variant="tonal" prepend-icon="mdi-flask-outline" :loading="enCours === `sim-${b.id}`"
              @click.prevent.stop="simuler(b.id)">Simuler</v-btn>
          </template>
        </v-list-item>
      </v-list>
    </v-card>

    <v-dialog :model-value="!!aConfirmer" max-width="520" @update:model-value="aConfirmer = null">
      <v-card v-if="aConfirmer">
        <v-card-title>Mettre à jour {{ aConfirmer.simulationDeReference }} ?</v-card-title>
        <v-card-text>
          Les lignes, l’intitulé et l’observation de la simulation remplacent ceux du budget envoyé. Il reste à approuver par le
          {{ lDA }} (le DG en reçoit une copie) ; la simulation est ensuite supprimée.
        </v-card-text>
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" @click="aConfirmer = null">Annuler</v-btn>
          <v-btn color="deep-purple" variant="flat" @click="appliquer">Mettre à jour</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>
    <v-dialog :model-value="!!aSupprimer" max-width="480" @update:model-value="aSupprimer = null">
      <v-card v-if="aSupprimer">
        <v-card-title>Supprimer la simulation ?</v-card-title>
        <v-card-text>{{ aSupprimer.reference }} sera supprimée ; {{ aSupprimer.simulationDeReference }} ne change pas.</v-card-text>
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" @click="aSupprimer = null">Annuler</v-btn>
          <v-btn color="error" variant="flat" @click="supprimer">Supprimer</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>
  </div>
</template>

<style scoped>
.sim-grille { display: grid; gap: 12px; padding: 0 16px 16px; grid-template-columns: repeat(auto-fill, minmax(340px, 1fr)); }
@media (max-width: 600px) { .sim-grille { grid-template-columns: 1fr; padding: 0 12px 12px; } }
.sim-carte { border: 1px solid var(--hairline); border-left: 4px solid #673ab7; border-radius: 12px; padding: 14px; }
.sim-chiffres { display: flex; flex-wrap: wrap; gap: 4px 16px; font-size: 0.82rem; margin-top: 8px; }
.sim-chiffres b { font-variant-numeric: tabular-nums; }
</style>
