<script setup lang="ts">
import { useNotificationsStore } from '~/stores/notifications'
definePageMeta({ module: 'PATRIMOINE' })

/**
 * Consommables (fournitures consommées en interne), V157 :
 *  - création simplifiée : nom, type, unité, prix d'achat, seuil et facture proforma (image ou PDF) ; le serveur
 *    attribue le code et crée les sous-comptes de stock (33x) et d'achat (604x) propres au consommable ;
 *  - achat groupé : plusieurs consommables et leurs quantités ; la validation crée une note de frais soumise au DFIN
 *    (DFIN, DA, DFIN, caisse). Au paiement, les quantités entrent en stock et cette page se met à jour ; un retour de
 *    fonds sur la note (depuis la note elle-même) annule tout ou partie de l'achat et ressort la quantité du stock.
 */
interface Consommable {
  id: number
  code: string
  libelle: string
  type: string | null
  typeLibelle: string | null
  uniteMesure: string | null
  prixAchat: number | null
  devise: 'USD' | 'CDF'
  stockMin: number
  actif: boolean
  compteStock: string | null
  compteAchat: string | null
  proformaNom: string | null
  proformaType: string | null
  quantite: number
  valeur: number
  sousSeuil: boolean
  /** Achat en cours : quantité demandée par des notes pas encore payées (badge retiré au paiement par la caisse). */
  quantiteEnAchat: number
  notesEnAchat: string | null
}

// Fournitures NON STOCKABLES (605x) : l'achat passe en charge au règlement, sans compte de stock ni variation.
const TYPES = [
  { value: 'FOURNITURES_BUREAU', title: 'Fournitures de bureau', comptes: '6055' },
  { value: 'PRODUITS_ENTRETIEN', title: "Fournitures d'entretien", comptes: '6054' },
  // Comptes directs (02/12/2026) : le compte détaillé s'il existe, sinon celui du type ; pas de sous-compte propre.
  { value: 'PRODUITS_NETTOYAGE', title: 'Produits de nettoyage', comptes: '6054', detaille: '60541', nomDetaille: 'Produits de nettoyage' },
  { value: 'MATIERES_COMBUSTIBLES', title: 'Matières combustibles', comptes: '6042', detaille: '604213', nomDetaille: 'Carburant GROUPE Electro' },
  { value: 'CARBURANT', title: 'Carburant et autres énergies', comptes: '6053' },
  { value: 'EAU', title: 'Eau', comptes: '6051', detaille: '60511', nomDetaille: 'Eau' },
  { value: 'ELECTRICITE', title: 'Électricité', comptes: '6052', detaille: '60521', nomDetaille: 'Facture SNEL' },
  { value: 'PETIT_MATERIEL', title: 'Petit matériel et outillage', comptes: '6056' },
]
const TYPES_PROFORMA = ['image/jpeg', 'image/png', 'image/webp', 'application/pdf']

const api = useApi()
const auth = useAuthStore()
const parametresStore = useParametresStore()
const canWrite = computed(() => auth.hasAnyRole(['LOGISTIQUE', 'GEST_PATRIMOINE', 'DFIN', 'ADMIN']))
const loading = ref(false)
const erreur = ref('')
const succes = ref('')
const consommables = ref<Consommable[]>([])

/** @param silencieux rafraîchissement en arrière-plan (badges d'achat) : sans barre de chargement ni effacer l'erreur. */
async function charger(silencieux = false) {
  if (!silencieux) {
    loading.value = true
    erreur.value = ''
  }
  try {
    const [liste, t] = await Promise.all([
      api<Consommable[]>('/patrimoine/consommables'),
      api<{ taux: number }>('/admin/taux-change').catch(() => ({ taux: 0 })),
    ])
    consommables.value = liste
    taux.value = Number(t.taux) || 0
  } catch (e: any) {
    if (!silencieux) erreur.value = messageErreurApi(e, 'Impossible de charger les consommables.')
  } finally {
    loading.value = false
  }
}
// Badge « Achat en cours » à jour sans recharger la page (02/12/2026) : après un achat (voir validerAchat), à chaque
// notification d'une note de frais reçue en direct (paiement par la caisse...) et au retour sur l'onglet.
const notificationsStore = useNotificationsStore()
watch(() => notificationsStore.notifications[0]?.id, (id, avant) => {
  const n = notificationsStore.notifications[0]
  if (id && id !== avant && (n?.lien ?? '').startsWith('/notes-frais')) void charger(true)
})
function auPremierPlan() { if (document.visibilityState === 'visible') void charger(true) }
// Paiement par la caisse : aucune notification n'arrive au logisticien ; un relevé toutes les 30 s (onglet visible) retire
// le badge quand la note est payée.
let releve: ReturnType<typeof setInterval> | null = null
onMounted(() => {
  document.addEventListener('visibilitychange', auPremierPlan)
  releve = setInterval(() => {
    if (document.visibilityState === 'visible' && consommables.value.some(c => Number(c.quantiteEnAchat) > 0)) void charger(true)
  }, 30_000)
})
onUnmounted(() => {
  document.removeEventListener('visibilitychange', auPremierPlan)
  if (releve) clearInterval(releve)
})
onMounted(() => {
  charger()
  parametresStore.charger()
  window.addEventListener('beforeprint', () => { lignesParPage.value = -1 })
  window.addEventListener('afterprint', () => { lignesParPage.value = 25 })
})

const usd = (v: number | null | undefined) =>
  new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', maximumFractionDigits: 2 }).format(Number(v || 0))
const fc = (v: number | null | undefined) =>
  `${new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(Number(v || 0))} FC`
/** Montant dans sa devise : USD ($) ou CDF (FC). */
const prix = (v: number | null | undefined, devise?: string | null) => (devise === 'CDF' ? fc(v) : usd(v))
const taux = ref(0)
const fmtQte = (v: number) => new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 3 }).format(Number(v || 0))

// ── Filtres ───────────────────────────────────────────────────────────────
const filtreRecherche = ref('')
const filtreType = ref('TOUS')
const filtreSousSeuil = ref(false)
const liste = computed(() => {
  const q = filtreRecherche.value.trim().toLowerCase()
  return consommables.value.filter((c) => {
    if (q && !c.code.toLowerCase().includes(q) && !c.libelle.toLowerCase().includes(q)) return false
    if (filtreType.value !== 'TOUS' && c.type !== filtreType.value) return false
    if (filtreSousSeuil.value && !c.sousSeuil) return false
    return true
  })
})
const valeurTotale = computed(() => consommables.value.reduce((s, c) => s + Number(c.valeur || 0), 0))
const sousSeuil = computed(() => consommables.value.filter(c => c.sousSeuil))

const lignesParPage = ref(25)
const dateImpression = ref('')
function imprimer() {
  dateImpression.value = new Date().toLocaleString('fr-FR', { dateStyle: 'medium', timeStyle: 'short' })
  window.print()
}

// ── Création / modification ────────────────────────────────────────────────
const form = reactive({
  ouvert: false, id: null as number | null, libelle: '', type: 'FOURNITURES_BUREAU', uniteMesure: '',
  prixAchat: null as number | null, devise: 'USD' as 'USD' | 'CDF', stockMin: 0 as number | null, proforma: null as File | null, enCours: false, erreur: '',
})
const proformaInvalide = computed(() => !!form.proforma
  && (!TYPES_PROFORMA.includes(form.proforma.type) || form.proforma.size > 15 * 1024 * 1024))
const formValide = computed(() => form.libelle.trim() && form.type && Number(form.prixAchat) > 0 && !proformaInvalide.value)

function ouvrirCreation() {
  Object.assign(form, { ouvert: true, id: null, libelle: '', type: 'FOURNITURES_BUREAU', uniteMesure: '', prixAchat: null,
    devise: 'USD', stockMin: 0, proforma: null, enCours: false, erreur: '' })
}
function ouvrirModification(c: Consommable) {
  Object.assign(form, { ouvert: true, id: c.id, libelle: c.libelle, type: c.type ?? 'FOURNITURES_BUREAU',
    uniteMesure: c.uniteMesure ?? '', prixAchat: c.prixAchat, devise: c.devise ?? 'USD', stockMin: c.stockMin, proforma: null, enCours: false, erreur: '' })
}
async function envoyerProforma(id: number, f: File) {
  const fd = new FormData()
  fd.append('fichier', f)
  await api(`/patrimoine/consommables/${id}/proforma`, { method: 'POST', body: fd })
}
async function enregistrer() {
  if (!formValide.value) return
  form.enCours = true
  form.erreur = ''
  const body = { libelle: form.libelle.trim(), type: form.type, uniteMesure: form.uniteMesure.trim() || null,
    prixAchat: form.prixAchat, devise: form.devise, stockMin: form.stockMin || 0 }
  try {
    const c = form.id
      ? await api<Consommable>(`/patrimoine/consommables/${form.id}`, { method: 'PUT', body })
      : await api<Consommable>('/patrimoine/consommables', { method: 'POST', body })
    if (form.proforma) await envoyerProforma(c.id, form.proforma)
    succes.value = form.id
      ? `${c.code} modifié.`
      : `${c.code} « ${c.libelle} » créé, avec son compte de charge ${c.compteAchat}.`
    form.ouvert = false
    await charger()
  } catch (e: any) {
    form.erreur = messageErreurApi(e, "Le consommable n'a pas été enregistré.")
  } finally {
    form.enCours = false
  }
}

async function voirProforma(c: Consommable) {
  try {
    const blob = await api<Blob>(`/patrimoine/consommables/${c.id}/proforma`, { responseType: 'blob' })
    window.open(URL.createObjectURL(blob), '_blank')
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "Impossible d'ouvrir la proforma.")
  }
}

// ── Achat groupé → note de frais ───────────────────────────────────────────
interface LigneAchat { consommableId: number | null, quantite: number | null, observation: string }
const achat = reactive({
  ouvert: false, lignes: [] as LigneAchat[], objet: '', justification: '', enCours: false, erreur: '',
  /** Frais d'achat facultatifs (transport, manutention…), toujours en francs. */
  frais: null as number | null,
})
const achetables = computed(() => consommables.value.filter(c => c.actif && Number(c.prixAchat) > 0))
const parId = computed(() => new Map(consommables.value.map(c => [c.id, c])))
function ouvrirAchat(pre?: Consommable) {
  Object.assign(achat, { ouvert: true, objet: '', justification: '', enCours: false, erreur: '', frais: null,
    lignes: [{ consommableId: pre?.id ?? null, quantite: null, observation: '' }] })
}
function ajouterLigne() { achat.lignes.push({ consommableId: null, quantite: null, observation: '' }) }
function retirerLigne(i: number) { achat.lignes.splice(i, 1) }
const consoDe = (l: LigneAchat) => (l.consommableId ? parId.value.get(l.consommableId) : undefined)
const montantLigne = (l: LigneAchat) => {
  const c = consoDe(l)
  return c && l.quantite ? Number(c.prixAchat) * Number(l.quantite) : 0
}
// Devise de la note : celle des prix si elle est commune, sinon USD (prix en francs convertis au taux du jour).
const deviseAchat = computed(() => {
  const d = new Set(achat.lignes.map(l => consoDe(l)?.devise).filter(Boolean))
  return d.size === 1 ? [...d][0] as 'USD' | 'CDF' : 'USD'
})
const deviseMixte = computed(() => new Set(achat.lignes.map(l => consoDe(l)?.devise).filter(Boolean)).size > 1)
const fraisAchat = computed(() => (Number(achat.frais) > 0 ? Number(achat.frais) : 0))
/** Frais dans la devise de la note : convertis au taux du jour si la note est en dollars. */
const fraisDansLaNote = computed(() => (deviseAchat.value === 'CDF' ? fraisAchat.value : (taux.value > 0 ? fraisAchat.value / taux.value : 0)))
const totalAchat = computed(() => achat.lignes.reduce((s, l) => {
  const m = montantLigne(l)
  return s + (deviseAchat.value === 'USD' && consoDe(l)?.devise === 'CDF' ? (taux.value > 0 ? m / taux.value : 0) : m)
}, 0) + fraisDansLaNote.value)
const dejaChoisis = (i: number) => new Set(achat.lignes.filter((_, j) => j !== i).map(l => l.consommableId))
const achatValide = computed(() => achat.lignes.length > 0
  && achat.lignes.every(l => l.consommableId && Number(l.quantite) > 0)
  && new Set(achat.lignes.map(l => l.consommableId)).size === achat.lignes.length
  && !(Number(achat.frais) < 0))
async function validerAchat() {
  if (!achatValide.value) return
  achat.enCours = true
  achat.erreur = ''
  try {
    const r = await api<{ noteId: number, reference: string, montant: number }>('/patrimoine/consommables/achats', {
      method: 'POST',
      body: {
        lignes: achat.lignes.map(l => ({ consommableId: l.consommableId, quantite: l.quantite, observation: l.observation.trim() || null })),
        objet: achat.objet.trim() || null,
        justificationBudget: achat.justification.trim() || null,
        fraisAchat: fraisAchat.value > 0 ? fraisAchat.value : null,
      },
    })
    achat.ouvert = false
    noteCreee.value = { ...r, devise: deviseAchat.value }
    void charger(true)   // badge « Achat en cours » affiché tout de suite
  } catch (e: any) {
    achat.erreur = messageErreurApi(e, "L'achat n'a pas été enregistré.")
  } finally {
    achat.enCours = false
  }
}
const noteCreee = ref<{ noteId: number, reference: string, montant: number, devise: string } | null>(null)
</script>

<template>
  <div>
    <CommunOngletsRubrique rubrique="consommables" />
    <div class="page-head no-print">
      <div>
        <h1 class="page-title">Consommables</h1>
        <p class="page-sub">Fournitures consommées en interne — achat par note de frais, stock, valeur et seuils</p>
      </div>
      <div class="d-flex ga-2 flex-wrap">
        <v-btn v-if="liste.length" color="error" variant="tonal" rounded="lg" prepend-icon="mdi-printer-outline" @click="imprimer">
          Imprimer
        </v-btn>
        <v-btn variant="tonal" color="primary" rounded="lg" prepend-icon="mdi-package-variant-remove" to="/patrimoine/sorties-consommables">
          Sorties
        </v-btn>
        <v-btn v-if="canWrite && achetables.length" color="success" variant="flat" rounded="lg" prepend-icon="mdi-cart-outline" @click="ouvrirAchat()">
          Acheter
        </v-btn>
        <v-btn v-if="canWrite" color="primary" rounded="lg" prepend-icon="mdi-plus" @click="ouvrirCreation">
          Nouveau consommable
        </v-btn>
      </div>
    </div>

    <!-- En-tête d'impression : masquée à l'écran, visible uniquement sur le papier. -->
    <div class="etat-print-header print-entete">
      <div class="etat-print-header__brand print-entete__marque">
        <div class="etat-print-header__logo print-entete__logo" :class="{ 'etat-print-header__logo--image': parametresStore.parametres.logoUrl }">
          <img v-if="parametresStore.parametres.logoUrl" :src="parametresStore.parametres.logoUrl" alt="Logo">
          <v-icon v-else icon="mdi-finance" size="16" color="white" />
        </div>
        <div>
          <span class="etat-print-header__company print-entete__nom">{{ parametresStore.parametres.nom }}</span>
          <span class="etat-print-header__doc">Consommables</span>
        </div>
      </div>
      <div class="etat-print-header__meta print-entete__meta">
        <span>Imprimé le : {{ dateImpression }}</span>
      </div>
    </div>

    <v-alert v-if="erreur" type="error" variant="tonal" class="mb-4 no-print" closable @click:close="erreur = ''">{{ erreur }}</v-alert>
    <v-alert v-if="succes" type="success" variant="tonal" class="mb-4 no-print" closable @click:close="succes = ''">{{ succes }}</v-alert>
    <v-alert v-if="noteCreee" type="success" variant="tonal" class="mb-4 no-print" closable @click:close="noteCreee = null">
      Note de frais <NuxtLink :to="`/notes-frais/${noteCreee.noteId}`" class="font-weight-bold">{{ noteCreee.reference }}</NuxtLink>
      créée ({{ prix(noteCreee.montant, noteCreee.devise) }}) et soumise au DFIN. Les quantités entreront en stock au paiement par la caisse ;
      pour annuler tout ou partie de l'achat, faites un retour de fonds depuis la note.
    </v-alert>

    <v-alert v-if="!loading && consommables.length === 0" type="info" variant="tonal" class="mb-4 no-print">
      Aucun consommable enregistré.<template v-if="canWrite"> Créez-en un avec <strong>Nouveau consommable</strong> : nom, type,
      prix et seuil suffisent, les comptes sont créés automatiquement.</template>
    </v-alert>

    <v-row v-if="consommables.length" class="mb-2 no-print">
      <v-col cols="6" md="4">
        <v-card class="classroom-card pa-4">
          <div class="kpi-label">Références</div>
          <div class="kpi-value">{{ consommables.length }}</div>
        </v-card>
      </v-col>
      <v-col cols="6" md="4">
        <v-card class="classroom-card pa-4">
          <div class="kpi-label">Valeur de suivi (hors bilan)</div>
          <div class="kpi-value">{{ usd(valeurTotale) }}</div>
        </v-card>
      </v-col>
      <v-col cols="12" md="4">
        <v-card class="classroom-card pa-4">
          <div class="kpi-label">Sous le seuil</div>
          <div class="kpi-value" :class="sousSeuil.length ? 'text-error' : 'text-success'">{{ sousSeuil.length }}</div>
        </v-card>
      </v-col>
    </v-row>

    <v-alert v-if="sousSeuil.length" type="warning" variant="tonal" class="mb-4">
      <strong>{{ sousSeuil.length }} consommable(s) à réapprovisionner :</strong>
      {{ sousSeuil.map(s => s.libelle).join(', ') }}
    </v-alert>

    <v-card v-if="consommables.length" class="classroom-card pa-4 mb-4 no-print">
      <v-row align="center" dense>
        <v-col cols="12" md="5">
          <v-text-field v-model="filtreRecherche" label="Rechercher (code, libellé)" variant="outlined"
            density="comfortable" hide-details prepend-inner-icon="mdi-magnify" clearable />
        </v-col>
        <v-col cols="7" md="4">
          <v-select v-model="filtreType" :items="[{ title: 'Tous les types', value: 'TOUS' }, ...TYPES]"
            label="Type" variant="outlined" density="comfortable" hide-details />
        </v-col>
        <v-col cols="5" md="3">
          <v-switch v-model="filtreSousSeuil" label="Sous le seuil" color="warning" density="comfortable" hide-details />
        </v-col>
      </v-row>
    </v-card>

    <v-card class="classroom-card">
      <v-data-table
        class="table-cartes"
        :headers="[
          { title: 'Code', key: 'code' },
          { title: 'Libellé', key: 'libelle' },
          { title: 'Type', key: 'typeLibelle' },
          { title: 'Prix d\'achat', key: 'prixAchat', align: 'end' },
          { title: 'En stock', key: 'quantite', align: 'end' },
          { title: 'Valeur', key: 'valeur', align: 'end' },
          { title: 'Seuil', key: 'stockMin', align: 'end' },
          { title: '', key: 'actions', sortable: false, align: 'end' },
        ]"
        :items="liste"
        :loading="loading"
        :items-per-page="lignesParPage"
      >
        <template #[`item.code`]="{ item }"><code>{{ item.code }}</code></template>
        <template #[`item.libelle`]="{ item }">
          <div class="d-flex align-center flex-wrap ga-2">
            <span class="font-weight-medium">{{ item.libelle }}</span>
            <v-chip v-if="Number(item.quantiteEnAchat) > 0" size="x-small" color="warning" variant="tonal" prepend-icon="mdi-cart-clock"
              :title="`Achat en attente de paiement par la caisse : ${item.notesEnAchat || ''}`">
              Achat en cours · {{ fmtQte(item.quantiteEnAchat) }} {{ item.uniteMesure || '' }}
            </v-chip>
          </div>
          <div class="text-caption text-medium-emphasis">
            Compte {{ item.compteAchat || '—' }}<template v-if="Number(item.quantiteEnAchat) > 0 && item.notesEnAchat"> · note {{ item.notesEnAchat }}</template>
          </div>
        </template>
        <template #[`item.typeLibelle`]="{ item }">{{ item.typeLibelle || '—' }}</template>
        <template #[`item.prixAchat`]="{ item }">
          {{ item.prixAchat == null ? '—' : prix(item.prixAchat, item.devise) }}<span v-if="item.uniteMesure" class="text-medium-emphasis"> / {{ item.uniteMesure }}</span>
        </template>
        <template #[`item.quantite`]="{ item }">
          <span :class="item.sousSeuil ? 'text-error font-weight-bold' : ''">{{ fmtQte(item.quantite) }} {{ item.uniteMesure || '' }}</span>
        </template>
        <template #[`item.valeur`]="{ item }">{{ usd(item.valeur) }}</template>
        <template #[`item.stockMin`]="{ item }">{{ fmtQte(item.stockMin) }}</template>
        <template #[`item.actions`]="{ item }">
          <div class="d-flex justify-end ga-1 no-print">
            <v-btn v-if="item.proformaNom" icon="mdi-file-document-outline" size="small" variant="text" :title="`Proforma : ${item.proformaNom}`" @click="voirProforma(item)" />
            <v-btn v-if="canWrite && item.actif && Number(item.prixAchat) > 0" icon="mdi-cart-plus" size="small" variant="text" color="success" title="Acheter" @click="ouvrirAchat(item)" />
            <v-btn v-if="canWrite" icon="mdi-pencil" size="small" variant="text" title="Modifier" @click="ouvrirModification(item)" />
          </div>
        </template>
        <template #no-data>
          <div class="pa-6 text-center text-medium-emphasis">
            {{ consommables.length ? 'Aucun consommable ne correspond aux filtres.' : 'Aucun consommable pour l\'instant.' }}
          </div>
        </template>
      </v-data-table>
    </v-card>

    <!-- Création / modification -->
    <v-dialog v-model="form.ouvert" max-width="560">
      <v-card class="classroom-card pa-2">
        <v-card-title>{{ form.id ? 'Modifier le consommable' : 'Nouveau consommable' }}</v-card-title>
        <v-card-text>
          <v-alert v-if="form.erreur" type="error" variant="tonal" class="mb-3">{{ form.erreur }}</v-alert>
          <v-text-field v-model="form.libelle" label="Nom *" variant="outlined" density="comfortable" autofocus />
          <v-select v-model="form.type" :items="TYPES" label="Type *" variant="outlined" density="comfortable"
            :disabled="!!form.id" :hint="form.id ? 'Le type fixe les comptes : il ne change plus après la création.' : (() => { const t: any = TYPES.find(x => x.value === form.type); return t?.detaille
              ? `Compte de charge : ${t.detaille} « ${t.nomDetaille} » (créé sous ${t.comptes} s’il manque)`
              : `Compte de charge : sous-compte de ${t?.comptes} (fournitures non stockables)` })()"
            persistent-hint class="mb-3" />
          <v-row dense>
            <v-col cols="12" sm="6">
              <v-text-field v-model.number="form.prixAchat" type="number" min="0" :step="form.devise === 'CDF' ? 1 : 0.01"
                :label="`Prix d'achat (${form.devise === 'CDF' ? 'FC' : '$'}) *`" variant="outlined" density="comfortable">
                <template #append-inner>
                  <v-btn-toggle v-model="form.devise" mandatory density="compact" rounded="lg" color="primary" variant="outlined" class="devise-toggle">
                    <v-btn value="USD" size="small">$</v-btn>
                    <v-btn value="CDF" size="small">FC</v-btn>
                  </v-btn-toggle>
                </template>
              </v-text-field>
            </v-col>
            <v-col cols="12" sm="6">
              <v-text-field v-model="form.uniteMesure" label="Unité (rame, litre, pièce…)" variant="outlined" density="comfortable" />
            </v-col>
          </v-row>
          <v-text-field v-model.number="form.stockMin" type="number" min="0" label="Seuil (stock minimum)" variant="outlined" density="comfortable"
            hint="Sous ce seuil, le consommable est signalé à réapprovisionner." persistent-hint class="mb-3" />
          <v-file-input v-model="form.proforma" label="Facture proforma (image ou PDF)" accept="image/jpeg,image/png,image/webp,application/pdf"
            prepend-icon="" prepend-inner-icon="mdi-file-document-outline" variant="outlined" density="comfortable" show-size
            :error-messages="proformaInvalide ? 'Image (JPEG, PNG, WebP) ou PDF de 15 Mo au plus.' : []"
            :hint="form.id ? 'Remplace la proforma actuelle si vous en choisissez une.' : 'Facultative.'" persistent-hint />
          <v-alert v-if="!form.id" type="info" variant="tonal" density="compact" class="mt-4">
            Le code et le compte de charge (605x, fournitures non stockables) sont créés automatiquement : l'achat passe
            directement en charge, sans stock comptable ni variation. Les quantités sont suivies ici dès que la caisse paie la note.
          </v-alert>
        </v-card-text>
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" @click="form.ouvert = false">Annuler</v-btn>
          <v-btn color="primary" variant="flat" :loading="form.enCours" :disabled="!formValide" @click="enregistrer">Enregistrer</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <!-- Achat groupé -->
    <v-dialog v-model="achat.ouvert" max-width="820" scrollable>
      <v-card class="classroom-card pa-2">
        <v-card-title>Acheter des consommables</v-card-title>
        <v-card-text>
          <v-alert v-if="achat.erreur" type="error" variant="tonal" class="mb-3">{{ achat.erreur }}</v-alert>
          <div v-for="(l, i) in achat.lignes" :key="i" class="ligne-achat">
            <v-autocomplete v-model="l.consommableId" :items="achetables.filter(c => !dejaChoisis(i).has(c.id))"
              item-value="id" :item-title="(c: Consommable) => `${c.libelle} — ${prix(c.prixAchat, c.devise)}${c.uniteMesure ? ' / ' + c.uniteMesure : ''}`"
              label="Consommable *" variant="outlined" density="comfortable" hide-details class="ligne-achat__conso" />
            <v-text-field v-model.number="l.quantite" type="number" min="0" step="any" label="Quantité *" variant="outlined"
              density="comfortable" hide-details class="ligne-achat__qte"
              :suffix="l.consommableId ? (parId.get(l.consommableId)?.uniteMesure || '') : ''" />
            <div class="ligne-achat__montant">{{ prix(montantLigne(l), consoDe(l)?.devise) }}</div>
            <v-btn icon="mdi-close" size="small" variant="text" :disabled="achat.lignes.length === 1" title="Retirer" @click="retirerLigne(i)" />
            <v-text-field v-model="l.observation" label="Observation (facultative)" variant="outlined" density="compact" hide-details class="ligne-achat__obs" />
          </div>
          <v-btn variant="tonal" color="primary" rounded="lg" prepend-icon="mdi-plus" class="mb-4" @click="ajouterLigne">Ajouter un consommable</v-btn>
          <v-text-field v-model.number="achat.frais" type="number" min="0" step="any" variant="outlined" density="comfortable"
            class="mb-2" prepend-inner-icon="mdi-truck-outline" suffix="FC"
            label="Frais d'achat (facultatif)" placeholder="Transport, manutention…"
            :hint="deviseAchat === 'CDF' ? 'En francs. Une ligne « Frais d’achat » dans la note, répartie au paiement sur les consommables achetés.'
              : `En francs, convertis au taux du jour dans la note en dollars (≈ ${prix(fraisDansLaNote, 'USD')}). Une ligne « Frais d’achat » dans la note, répartie au paiement sur les consommables achetés.`"
            persistent-hint />
          <v-text-field v-model="achat.objet" label="Objet de la note (facultatif)" placeholder="Achat de consommables : …" variant="outlined" density="comfortable" class="mb-2" />
          <v-textarea v-model="achat.justification" label="Justification si l'achat dépasse le budget (facultative)" rows="2" auto-grow variant="outlined" density="comfortable" />
          <div class="d-flex justify-space-between align-center mt-2">
            <span class="text-medium-emphasis text-body-2">Une note de frais est créée et soumise au DFIN, puis DA, DFIN et caisse.</span>
            <span class="text-h6 font-weight-bold">{{ prix(totalAchat, deviseAchat) }}</span>
          </div>
          <v-alert v-if="deviseMixte" type="info" variant="tonal" density="compact" class="mt-2">
            Prix en dollars et en francs : la note sera en dollars, les prix en francs convertis au taux du jour
            <template v-if="taux">({{ new Intl.NumberFormat('fr-FR').format(taux) }} FC pour 1 $)</template>.
          </v-alert>
        </v-card-text>
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" @click="achat.ouvert = false">Annuler</v-btn>
          <v-btn color="success" variant="flat" prepend-icon="mdi-check" :loading="achat.enCours" :disabled="!achatValide" @click="validerAchat">
            Valider l'achat
          </v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>
  </div>
</template>

<style scoped>
.kpi-label { font-size: 0.72rem; color: var(--ink-soft); text-transform: uppercase; letter-spacing: 0.5px; }
.kpi-value { font-size: 1.25rem; font-weight: 700; color: var(--ink); margin-top: 4px; }
.ligne-achat {
  display: grid; grid-template-columns: minmax(0, 1fr) 140px 110px 40px; gap: 8px; align-items: center;
  padding: 12px; margin-bottom: 10px; border-radius: 14px; background: color-mix(in srgb, var(--color-primary) 5%, transparent);
}
.ligne-achat__obs { grid-column: 1 / -1; }
.devise-toggle { height: 30px; }
.devise-toggle .v-btn { min-width: 36px; padding: 0 8px; }
.ligne-achat__montant { text-align: right; font-weight: 700; }
@media (max-width: 599px) {
  .ligne-achat { grid-template-columns: 1fr 1fr 40px; }
  .ligne-achat__conso { grid-column: 1 / -1; }
}
</style>
