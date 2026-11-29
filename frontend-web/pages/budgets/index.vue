<script setup lang="ts">
const rolesStore = useRolesStore()
// CAISSIER a COMPTABILITE en LECTURE (pour Balance/Compte de resultat
// uniquement) mais ne voit pas les Budgets.
definePageMeta({ module: 'BUDGET', roles: ['ADMIN', 'DFIN', 'DA', 'DG', 'COMPTABLE', 'CAISSIER'] })

interface BudgetResume {
  id: number
  reference: string
  intitule: string
  exercice: number
  statut: string
  numeroRevision: number
  elaboreParNom?: string
  approuveParNom?: string
  prevuProduits: number
  prevuCharges: number
  prevuInvestissements: number
  realiseProduits: number
  realiseCharges: number
  realiseInvestissements: number
  totalPrevu: number
  totalRealise: number
  tauxExecution: number | null
  nombreLignes: number
  duree: string
  periode: number
  libellePeriode: string
  /** PRINCIPAL ou SECONDAIRE (projet...), V162. */
  typeBudget?: 'PRINCIPAL' | 'SECONDAIRE'
  moisDebut: number
  moisFin: number
  nombreServices: number
  montantDepassement: number
  nombreDepassements: number
  servicesEnDepassement: string[]
}

useHead({ title: 'Budgets' })
const api = useApi()
const auth = useAuthStore()
const loading = ref(false)
const erreur = ref('')
const budgets = ref<BudgetResume[]>([])
const filtreExercice = ref<number | null>(null)

// L'administrateur dispose des droits du DFIN et du DA (le serveur l'accepte aussi).
// Élaboration : le comptable ou le DFIN (le DA approuve, le DFIN met en exécution).
const peutElaborer = computed(() => auth.hasAnyRole(['COMPTABLE', 'DFIN']))

async function charger() {
  loading.value = true
  erreur.value = ''
  try {
    budgets.value = await api<BudgetResume[]>('/budgets')
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Impossible de charger les budgets.')
  } finally {
    loading.value = false
  }
}
onMounted(charger)

// Un budget remplacé par sa révision n'est plus affiché : il reste consultable depuis la révision qui le remplace.
const visibles = computed(() => budgets.value.filter(b => b.statut !== 'REMPLACE'))
const exercices = computed(() => [...new Set(visibles.value.map(b => b.exercice))].sort((a, b) => b - a))
const affiches = computed(() => visibles.value.filter(b => !filtreExercice.value || b.exercice === filtreExercice.value))
const aDesBudgetsEnExecution = computed(() => budgets.value.some(b => b.statut === 'EN_EXECUTION'))
// Budget qui contrôle les notes de frais du mois en cours : annuel, ou de la période qui contient ce mois.
const aujourdhui = new Date()
const moisCourant = aujourdhui.getMonth() + 1
const libelleMoisCourant = `${MOIS_LONGS[aujourdhui.getMonth()].toLowerCase()} ${aujourdhui.getFullYear()}`
const enExecution = computed(() => budgets.value.find(b => b.statut === 'EN_EXECUTION' && b.typeBudget !== 'SECONDAIRE' && b.exercice === aujourdhui.getFullYear()
  && dansLaPeriode(moisCourant, b.moisDebut || 1, b.moisFin || 12)))
// Budgets qui couvriraient le mois en cours mais n'en contrôlent pas encore les dépenses : approuvés (à mettre en
// exécution) d'abord, puis soumis (à approuver).
const enAttente = computed(() => budgets.value
  .filter(b => ['APPROUVE', 'SOUMIS', 'A_VERIFIER_DFIN'].includes(b.statut) && b.typeBudget !== 'SECONDAIRE' && b.exercice === aujourdhui.getFullYear()
    && dansLaPeriode(moisCourant, b.moisDebut || 1, b.moisFin || 12))
  .sort((a, b) => (a.statut === 'APPROUVE' ? 0 : 1) - (b.statut === 'APPROUVE' ? 0 : 1)))
const enDepassement = computed(() => budgets.value.filter(b => b.statut === 'EN_EXECUTION' && (Number(b.montantDepassement) > 0 || b.servicesEnDepassement?.length)))
const resultatPrevu = (b: BudgetResume) => centimes(b.prevuProduits - b.prevuCharges)
// Seul un budget mis en exécution (même remplacé ou clôturé depuis) a un taux d'exécution qui a un sens.
// Un budget remplacé par sa révision ne contrôle plus rien : son exécution est celle de la révision (pas de suivi ici).
const aEteExecute = (b: BudgetResume) => ['EN_EXECUTION', 'CLOTURE'].includes(b.statut)
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">Budgets</h1>
        <p class="page-sub">Budgets de l’exercice, d’un semestre, d’un trimestre ou d’un mois, ventilés par mois et répartis au besoin par service, élaborés par {{ rolesStore.libelle('DFIN') }}, approuvés par {{ rolesStore.libelle('DA') }}, suivis sur le grand livre</p>
      </div>
      <div class="d-flex flex-wrap ga-2">
        <v-btn v-if="aDesBudgetsEnExecution" variant="tonal" color="primary" prepend-icon="mdi-sigma" height="44" to="/budgets/consolide">Budget consolidé</v-btn>
        <v-btn variant="tonal" prepend-icon="mdi-account-group-outline" height="44" to="/budgets/services">Services</v-btn>
        <v-btn v-if="peutElaborer" color="primary" prepend-icon="mdi-plus" height="44" to="/budgets/nouveau">Nouveau budget</v-btn>
      </div>
    </div>

    <v-alert v-if="erreur" type="error" variant="tonal" class="mb-4" closable @click:close="erreur = ''">{{ erreur }}</v-alert>

    <v-alert v-if="!loading && !enExecution" type="warning" variant="tonal" class="mb-4" icon="mdi-calendar-alert">
      Aucun budget n’est en exécution pour {{ libelleMoisCourant }} : toute note de frais de ce mois sera
      signalée « hors budget ». Elle suit le circuit normal, mais le {{ rolesStore.libelle('DA') }} devra motiver sa validation.
      <template v-if="enAttente.length">
        <div v-for="b in enAttente" :key="`att-${b.id}`" class="mt-2">
          <strong>{{ b.reference }} — {{ b.intitule }} ({{ b.libellePeriode }})</strong> :
          <template v-if="b.statut === 'APPROUVE'">approuvé, il reste à le mettre en exécution (bouton « Mettre en exécution » sur sa page<template v-if="enAttente.filter(x => x.statut === 'APPROUVE').length > 1"> ; un seul budget à la fois sur un même mois</template>).</template>
          <template v-else>soumis, il attend l’approbation du {{ rolesStore.libelle('DA') }}.</template>{{ ' ' }}<NuxtLink :to="`/budgets/${b.id}`">Ouvrir le budget</NuxtLink>
        </div>
      </template>
      <span v-else-if="peutElaborer">Créez un budget — pour l’exercice, ou seulement pour un semestre, un trimestre ou un mois (ex. décembre) —,
        faites-le approuver par le {{ rolesStore.libelle('DA') }}, puis démarrez-le.</span>
    </v-alert>

    <v-alert v-for="b in enDepassement" :key="`dep-${b.id}`" type="error" variant="tonal" class="mb-4" icon="mdi-alert-octagon-outline">
      <strong>Dépassement budgétaire — {{ b.intitule }} ({{ b.libellePeriode }})</strong> :
      <template v-if="Number(b.montantDepassement) > 0">le budget consolidé est dépassé de {{ fmtMontant(b.montantDepassement) }} USD
        sur {{ b.nombreDepassements }} ligne{{ b.nombreDepassements > 1 ? 's' : '' }}</template><template v-if="Number(b.montantDepassement) > 0 && b.servicesEnDepassement?.length"> ; </template>
      <template v-if="b.servicesEnDepassement?.length">service{{ b.servicesEnDepassement.length > 1 ? 's' : '' }} en dépassement : {{ b.servicesEnDepassement.join(', ') }}</template>.
      <NuxtLink :to="`/budgets/${b.id}`">Voir le détail</NuxtLink>
    </v-alert>

    <div v-if="exercices.length > 1" class="d-flex align-center ga-2 mb-3">
      <v-chip-group v-model="filtreExercice" selected-class="text-primary" column>
        <v-chip :value="null" variant="outlined">Tous</v-chip>
        <v-chip v-for="e in exercices" :key="e" :value="e" variant="outlined">{{ e }}</v-chip>
      </v-chip-group>
    </div>

    <v-skeleton-loader v-if="loading" type="card, card, card" />

    <v-row v-else>
      <v-col v-for="b in affiches" :key="b.id" cols="12" md="6" lg="4">
        <v-card class="classroom-card pa-4 bud-carte" height="100%" :to="`/budgets/${b.id}`">
          <div class="d-flex align-start flex-wrap ga-2 mb-1">
            <div class="flex-grow-1" style="min-width: 0; flex-basis: 60%">
              <div class="text-caption text-medium-emphasis">
                {{ b.reference }}<span v-if="b.numeroRevision"> · révision n° {{ b.numeroRevision }}</span>
              </div>
              <div class="text-subtitle-1 font-weight-bold bud-titre" :title="b.intitule">{{ b.intitule }}</div>
              <v-chip v-if="b.typeBudget === 'SECONDAIRE'" size="x-small" color="deep-purple" variant="tonal" prepend-icon="mdi-briefcase-outline" class="mt-1">
                Budget secondaire
              </v-chip>
            </div>
            <v-chip :color="statutBudget(b.statut).color" size="small" variant="tonal" class="bud-statut" :prepend-icon="statutBudget(b.statut).icon">
              {{ statutBudget(b.statut).label }}
            </v-chip>
          </div>
          <div class="text-caption text-medium-emphasis mb-1">
            <v-icon icon="mdi-calendar-range" size="13" class="mr-1" />{{ b.duree && b.duree !== 'ANNUEL' ? `${DUREES.find(d => d.value === b.duree)?.title.split(' ')[0]} · ` : '' }}{{ b.libellePeriode || `Exercice ${b.exercice}` }}
            · {{ b.nombreLignes }} ligne(s)<template v-if="b.nombreServices"> · {{ b.nombreServices }} service{{ b.nombreServices > 1 ? 's' : '' }}</template>
          </div>
          <div class="mb-3 d-flex flex-wrap ga-1">
            <v-chip v-if="b.statut !== 'REMPLACE' && Number(b.montantDepassement) > 0" size="x-small" color="error" variant="flat" prepend-icon="mdi-alert-octagon-outline">
              Dépassement {{ fmtEntier(b.montantDepassement) }} USD
            </v-chip>
            <v-chip v-for="s in (b.statut === 'REMPLACE' ? [] : b.servicesEnDepassement || [])" :key="s" size="x-small" color="error" variant="tonal" prepend-icon="mdi-account-alert-outline">
              {{ s }}
            </v-chip>
          </div>

          <div class="bud-chiffres">
            <div>
              <span>Produits prévus</span>
              <strong>{{ fmtEntier(b.prevuProduits) }}</strong>
            </div>
            <div>
              <span>Charges prévues</span>
              <strong>{{ fmtEntier(b.prevuCharges) }}</strong>
            </div>
            <div>
              <span>Résultat prévu</span>
              <strong :class="resultatPrevu(b) >= 0 ? 'text-success' : 'text-error'">{{ fmtEntier(resultatPrevu(b)) }}</strong>
            </div>
          </div>

          <template v-if="aEteExecute(b)">
            <div class="d-flex justify-space-between text-caption mt-3 mb-1">
              <span>Dépenses réalisées : {{ fmtEntier(b.totalRealise) }} / {{ fmtEntier(b.totalPrevu) }} USD</span>
              <strong :class="Number(b.tauxExecution || 0) > 100 ? 'text-error' : ''">{{ fmtTaux(b.tauxExecution) }}</strong>
            </div>
            <v-progress-linear
              :model-value="Math.min(100, Number(b.tauxExecution || 0))"
              :color="Number(b.tauxExecution || 0) > 100 ? 'error' : 'primary'"
              height="8"
              rounded
            />
          </template>
          <div v-else-if="b.statut === 'REMPLACE'" class="text-caption text-medium-emphasis mt-3">
            Dépenses prévues : {{ fmtEntier(b.totalPrevu) }} USD — remplacé : le suivi est sur la révision
          </div>
          <div v-else class="text-caption text-medium-emphasis mt-3">
            Dépenses prévues : {{ fmtEntier(b.totalPrevu) }} USD — pas encore en exécution
          </div>
        </v-card>
      </v-col>
    </v-row>

    <v-empty-state
      v-if="!loading && visibles.length === 0"
      icon="mdi-chart-box-outline"
      title="Aucun budget"
      text="Aucun budget prévisionnel n'a encore été créé."
    />
  </div>
</template>

<style scoped>
.bud-titre { overflow-wrap: anywhere; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
.bud-statut { flex-shrink: 0; max-width: none; }
.bud-statut :deep(.v-chip__content) { overflow: visible; text-overflow: clip; }
.bud-carte { transition: box-shadow 0.15s; }
.bud-carte:hover { box-shadow: 0 6px 18px rgba(15, 23, 42, 0.08); }
.bud-chiffres { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; }
.bud-chiffres div { background: var(--surface-2); border-radius: 8px; padding: 8px; }
.bud-chiffres span { display: block; font-size: 0.68rem; color: var(--ink-soft); }
.bud-chiffres strong { font-size: 0.95rem; font-variant-numeric: tabular-nums; }
</style>
