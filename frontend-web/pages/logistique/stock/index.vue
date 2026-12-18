<script setup lang="ts">
// Voir /logistique/articles : le module en LECTURE du caissier sert la vente,
// pas la consultation des ecrans logistiques.
definePageMeta({ module: 'LOGISTIQUE', roles: ['LOGISTIQUE', 'DFIN', 'DA', 'DG', 'COMPTABLE', 'GEST_PATRIMOINE', 'RESP_CUISINE', 'RESP_BAR', 'ADMIN'] })

interface Niveau {
  articleCode: string
  articleLibelle: string
  uniteMesure?: string
  entrepotCode: string
  quantite: number
  valeurTotale: number
  coutMoyen: number
  stockMin: number
  sousSeuil: boolean
}

interface Article { id: number; code: string; libelle: string; type: 'MARCHANDISE' | 'SERVICE' }
interface Entrepot { id: number; code: string; nom: string; actif: boolean }

const api = useApi()
const auth = useAuthStore()
const parametresStore = useParametresStore()
const loading = ref(false)
const exportEnCours = ref(false)
const erreur = ref('')
const niveaux = ref<Niveau[]>([])

const canWrite = computed(() => auth.hasAnyRole(['LOGISTIQUE', 'ADMIN']))

async function charger() {
  loading.value = true
  erreur.value = ''
  try {
    niveaux.value = await api<Niveau[]>('/logistique/stock')
  } catch (e: any) {
    erreur.value = e?.data?.message || 'Impossible de charger l\'état du stock.'
  } finally {
    loading.value = false
  }
}
// ── Impression PDF et export Excel ────────────────────────────────────────────────────────────
// Cet écran n'a pas de filtre : les deux reprennent tout le tableau. Ils relancent d'abord le chargement,
// pour que le document et le fichier correspondent à ce que l'écran montre à cet instant.

// Le tableau paginé ne rend que la page courante dans le DOM : sans bascule vers « toutes les
// lignes » au moment d'imprimer, seule la première page sortirait sur le PDF.
const lignesParPage = ref(25)
const dateImpression = ref('')

function avantImpression() {
  lignesParPage.value = -1
  dateImpression.value = new Date().toLocaleString('fr-FR', { dateStyle: 'medium', timeStyle: 'short' })
}
function apresImpression() {
  lignesParPage.value = 25
}

async function imprimer() {
  await charger()
  if (erreur.value) return
  await nextTick()
  window.print()
}

async function exporterExcel() {
  exportEnCours.value = true
  try {
    await charger()
    if (erreur.value) return
    await telechargerFichier(api, '/logistique/stock/export',
      `Etat_du_stock_${new Date().toISOString().slice(0, 10)}.xlsx`)
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "Impossible de générer le fichier Excel de l'état du stock.")
  } finally {
    exportEnCours.value = false
  }
}

onMounted(() => {
  charger()
  parametresStore.charger()
  window.addEventListener('beforeprint', avantImpression)
  window.addEventListener('afterprint', apresImpression)
})
onBeforeUnmount(() => {
  window.removeEventListener('beforeprint', avantImpression)
  window.removeEventListener('afterprint', apresImpression)
})

const valeurTotale = computed(() => niveaux.value.reduce((s, n) => s + (n.valeurTotale || 0), 0))
const nbAlertes = computed(() => niveaux.value.filter(n => n.sousSeuil).length)

function fmt(v: number) {
  return new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 2 }).format(v)
}

// ── Ajouter du stock = demande d'achat (29/11/2026) ──────────────────────
// Comme la demande d'achat de boissons : plus d'entrée directe ni de compte de contrepartie. La demande crée une note de
// frais d'achat (une ligne par article, au prix unitaire × quantité, avec son entrepôt), plus le transport et la
// manutention s'il y en a, soumise au DFIN. Le stock n'augmente qu'au paiement de la note par la caisse.
interface ArticleAchat extends Article { soumisTva?: boolean, prixAchat?: number | null, uniteMesure?: string | null, fournisseurId?: number | null, entrepotId?: number | null, actif?: boolean }
interface LignePanier { articleId: number, libelle: string, unite: string | null, entrepotId: number, entrepotNom: string, quantite: number, prixUnitaire: number, soumisTva: boolean }
const dialog = ref(false)
const saving = ref(false)
const erreurDialog = ref('')
const succes = ref('')
const articles = ref<ArticleAchat[]>([])
const entrepots = ref<Entrepot[]>([])
const fournisseurs = ref<{ id: number, nom: string, code: string | null }[]>([])
const tauxChange = ref(0)
// Taux de TVA du système (paramètres), en % ; 0 si l'entreprise n'est pas assujettie : la case TVA est alors masquée.
const tauxTva = ref(0)
const chargementRef = ref(false)
const panier = ref<LignePanier[]>([])

const form = reactive({
  // Fournisseur choisi parmi les fiches enregistrées (pas de saisie libre).
  fournisseurId: null as number | null,
  devise: 'USD' as 'USD' | 'CDF',
  articleId: null as number | null,
  entrepotId: null as number | null,
  quantite: null as number | null,
  prixUnitaire: null as number | null,
  soumisTva: false,
  fraisApproche: null as number | null,
  description: '',
})

// Articles de l'entrepôt choisi : ceux qui y sont rattachés, ou qui y ont déjà du stock.
const articlesOptions = computed(() => {
  const entrepot = entrepots.value.find(e => e.id === form.entrepotId)
  const enStockIci = new Set(niveaux.value.filter(n => entrepot && n.entrepotCode === entrepot.code).map(n => n.articleCode))
  return articles.value
    .filter(a => a.type === 'MARCHANDISE' && a.actif !== false)
    .filter(a => !!entrepot && (a.entrepotId === entrepot.id || enStockIci.has(a.code)))
    .map(a => ({ title: `${a.code} — ${a.libelle}`, value: a.id }))
})
// Entrepôt changé : l'article choisi qui n'y est pas est retiré de la ligne en cours.
watch(() => form.entrepotId, () => {
  if (form.articleId && !articlesOptions.value.some(o => o.value === form.articleId)) form.articleId = null
})
const entrepotsActifs = computed(() => entrepots.value.filter(e => e.actif))
const entrepotsOptions = computed(() => entrepotsActifs.value.map(e => ({ title: `${e.code} — ${e.nom}`, value: e.id })))
const tvaLigne = (l: LignePanier) => l.soumisTva ? Math.round(l.quantite * l.prixUnitaire * tauxTva.value) / 100 : 0
const totalArticles = computed(() => panier.value.reduce((t, l) => t + l.quantite * l.prixUnitaire, 0))
const totalTva = computed(() => panier.value.reduce((t, l) => t + tvaLigne(l), 0))
// Les prix saisis sont hors taxe : la TVA s'ajoute par-dessus (comme le calcule le serveur au taux du jour).
const totalDemande = computed(() => totalArticles.value + totalTva.value + (Number(form.fraisApproche) || 0))
const fmtDevise = (v: number) => `${fmt(v)} ${form.devise === 'USD' ? 'USD' : 'FC'}`

async function ouvrirAjout() {
  Object.assign(form, { fournisseurId: null, devise: 'USD', articleId: null, entrepotId: null, quantite: null, prixUnitaire: null, soumisTva: false,
    fraisApproche: null, description: '' })
  panier.value = []
  erreurDialog.value = ''
  dialog.value = true
  chargementRef.value = true
  try {
    const [arts, ents, fours, taux, tva] = await Promise.all([
      api<ArticleAchat[]>('/logistique/articles'),
      api<Entrepot[]>('/logistique/entrepots'),
      api<{ id: number, nom: string, code: string | null }[]>('/fournisseurs').catch(() => []),
      api<{ taux: number }>('/admin/taux-change').catch(() => ({ taux: 0 })),
      api<{ taux: number }>('/admin/taux-tva').catch(() => ({ taux: 0 })),
    ])
    tauxTva.value = Number(tva.taux) || 0
    articles.value = arts
    entrepots.value = ents
    fournisseurs.value = fours
    tauxChange.value = Number(taux.taux) || 0
    form.entrepotId = entrepotsActifs.value[0]?.id ?? null
  } catch (e: any) {
    erreurDialog.value = e?.data?.message || 'Impossible de charger articles et entrepôts.'
  } finally {
    chargementRef.value = false
  }
}

// Article choisi : prix d'achat connu (enregistré en francs) proposé dans la devise de la demande, et son fournisseur
// habituel proposé si aucun n'est encore saisi.
watch(() => form.articleId, (id) => {
  const a = articles.value.find(x => x.id === id)
  if (!a) return
  form.soumisTva = tauxTva.value > 0 && a.soumisTva !== false
  if (a.prixAchat && tauxChange.value > 0) {
    form.prixUnitaire = Math.round((form.devise === 'USD' ? a.prixAchat / tauxChange.value : a.prixAchat) * 100) / 100
  }
  if (!form.fournisseurId && a.fournisseurId) form.fournisseurId = a.fournisseurId
})

const ligneEnCours = computed(() => !!form.articleId || !!form.quantite)
function ajouterLigne() {
  erreurDialog.value = ''
  const a = articles.value.find(x => x.id === form.articleId)
  const e = entrepots.value.find(x => x.id === form.entrepotId)
  if (!a || !e || !form.quantite || form.quantite <= 0 || !form.prixUnitaire || form.prixUnitaire <= 0) {
    erreurDialog.value = 'Article, entrepôt, quantité et prix unitaire (positifs) sont obligatoires.'
    return
  }
  if (panier.value.some(l => l.articleId === a.id && l.entrepotId === e.id)) {
    erreurDialog.value = `« ${a.libelle} » est déjà dans la demande pour cet entrepôt : retirez la ligne pour la modifier.`
    return
  }
  panier.value.push({ articleId: a.id, libelle: a.libelle, unite: a.uniteMesure ?? null, entrepotId: e.id, entrepotNom: e.nom,
    quantite: Number(form.quantite), prixUnitaire: Number(form.prixUnitaire), soumisTva: tauxTva.value > 0 && form.soumisTva })
  Object.assign(form, { articleId: null, quantite: null, prixUnitaire: null, soumisTva: false })
}

async function envoyerDemande() {
  erreurDialog.value = ''
  if (ligneEnCours.value) {
    erreurDialog.value = "Une ligne est en cours de saisie : cliquez sur « Ajouter à la demande », ou videz-la."
    return
  }
  if (!panier.value.length) {
    erreurDialog.value = 'Ajoutez au moins un article à la demande.'
    return
  }
  if (!form.fournisseurId) {
    erreurDialog.value = 'Choisissez le fournisseur (bénéficiaire du paiement).'
    return
  }
  saving.value = true
  try {
    const note = await api<{ reference: string, montant: number, devise: string }>('/logistique/achats', {
      method: 'POST',
      body: {
        fournisseurId: form.fournisseurId,
        devise: form.devise,
        lignes: panier.value.map(l => ({ articleId: l.articleId, entrepotId: l.entrepotId, quantite: l.quantite, prixUnitaire: l.prixUnitaire, soumisTva: l.soumisTva })),
        fraisApproche: form.fraisApproche || null,
        description: form.description || null,
      },
    })
    dialog.value = false
    succes.value = `Demande d'achat ${note.reference} envoyée au DFIN (${fmt(note.montant)} ${note.devise === 'USD' ? 'USD' : 'FC'}). `
      + 'Le stock augmentera au paiement de la note par la caisse.'
  } catch (e: any) {
    erreurDialog.value = messageErreurApi(e, "La demande d'achat n'a pas été envoyée.")
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div>
    <CommunOngletsRubrique rubrique="stock" />
    <div class="page-head no-print">
      <div>
        <h1 class="page-title">État du stock</h1>
        <p class="page-sub">Quantités et valorisation au coût moyen pondéré (CMP)</p>
      </div>
      <div class="d-flex ga-2 flex-wrap">
        <v-btn color="success" variant="flat" rounded="lg" prepend-icon="mdi-file-excel-outline"
               :loading="exportEnCours" :disabled="loading" @click="exporterExcel">
          Exporter en Excel
        </v-btn>
        <v-btn color="error" variant="tonal" rounded="lg" prepend-icon="mdi-file-pdf-box"
               :disabled="loading || exportEnCours" @click="imprimer">
          Imprimer en PDF
        </v-btn>
        <v-btn v-if="canWrite" color="primary" variant="flat" rounded="lg"
               prepend-icon="mdi-plus-box-outline" @click="ouvrirAjout">
          Ajouter du stock
        </v-btn>
      </div>
    </div>

    <!-- En-tête d'impression (visible uniquement sur le document imprimé) -->
    <div class="etat-print-header print-entete">
      <div class="etat-print-header__brand print-entete__marque">
        <div class="etat-print-header__logo print-entete__logo" :class="{ 'etat-print-header__logo--image': parametresStore.parametres.logoUrl }">
          <img v-if="parametresStore.parametres.logoUrl" :src="parametresStore.parametres.logoUrl" alt="Logo">
          <v-icon v-else icon="mdi-finance" size="16" color="white" />
        </div>
        <div>
          <span class="etat-print-header__company print-entete__nom">{{ parametresStore.parametres.nom }}</span>
          <span class="etat-print-header__doc">État du stock</span>
          <span class="etat-print-header__service">Quantités et valorisation au coût moyen pondéré (CMP)</span>
        </div>
      </div>
      <div class="etat-print-header__meta print-entete__meta">
        <span>Imprimé le : {{ dateImpression }}</span>
      </div>
    </div>

    <v-alert v-if="erreur" type="error" variant="tonal" class="mb-4 no-print">{{ erreur }}</v-alert>
    <v-alert v-if="succes" type="success" variant="tonal" class="mb-4 no-print" closable @click:close="succes = ''">{{ succes }}</v-alert>

    <v-row class="mb-2">
      <v-col cols="6" md="4">
        <v-card class="classroom-card pa-4">
          <div class="kpi-label">Valeur totale du stock</div>
          <div class="kpi-value">{{ fmt(valeurTotale) }} USD</div>
        </v-card>
      </v-col>
      <v-col cols="6" md="4">
        <v-card class="classroom-card pa-4">
          <div class="kpi-label">Alertes seuil</div>
          <div class="kpi-value">{{ nbAlertes }}</div>
        </v-card>
      </v-col>
    </v-row>

    <v-card class="classroom-card">
      <v-data-table
        :headers="[
          { title: 'Article', key: 'articleCode' },
          { title: 'Libellé', key: 'articleLibelle' },
          { title: 'Entrepôt', key: 'entrepotCode' },
          { title: 'Quantité', key: 'quantite', align: 'end' },
          { title: 'CMP', key: 'coutMoyen', align: 'end' },
          { title: 'Valeur', key: 'valeurTotale', align: 'end' },
          { title: 'Seuil', key: 'sousSeuil' },
        ]"
        :items="niveaux"
        :loading="loading"
        :items-per-page="lignesParPage"
        class="table-impression-compacte"
        no-data-text="Aucun article en stock. Utilisez « Ajouter du stock » pour la première entrée."
      >
        <template #item.quantite="{ item }">{{ fmt(item.quantite) }} {{ item.uniteMesure || '' }}</template>
        <template #item.coutMoyen="{ item }">{{ fmt(item.coutMoyen) }}</template>
        <template #item.valeurTotale="{ item }">{{ fmt(item.valeurTotale) }}</template>
        <template #item.sousSeuil="{ item }">
          <v-chip :color="item.sousSeuil ? 'warning' : 'success'" size="small" variant="flat">
            {{ item.sousSeuil ? 'Sous seuil' : 'OK' }}
          </v-chip>
        </template>
      </v-data-table>
    </v-card>

    <!-- ── Ajouter du stock : demande d'achat (note de frais) ─────── -->
    <v-dialog v-model="dialog" max-width="760" scrollable>
      <v-card class="classroom-card">
        <v-card-title class="pt-5 px-6">
          <div class="text-h6 font-weight-bold">Ajouter du stock — demande d'achat</div>
          <div class="text-caption text-medium-emphasis text-wrap">
            Une note de frais d'achat est créée et envoyée au DFIN ; le stock augmente au paiement de la note par la caisse.
          </div>
        </v-card-title>
        <v-card-text class="px-6">
          <v-alert v-if="erreurDialog" type="error" variant="tonal" density="compact" class="mb-4">{{ erreurDialog }}</v-alert>

          <div class="d-flex flex-wrap ga-3 mb-1">
            <v-autocomplete v-model="form.fournisseurId" :items="fournisseurs" item-value="id"
              :item-title="(f: { nom: string, code: string | null }) => f.code ? `${f.nom} (${f.code})` : f.nom" label="Fournisseur *"
              prepend-inner-icon="mdi-truck-outline" variant="outlined" density="comfortable" style="min-width: 260px; flex: 1"
              hint="Bénéficiaire du paiement, choisi parmi les fournisseurs enregistrés" persistent-hint
              no-data-text="Aucun fournisseur : créez-le depuis Logistique › Fournisseurs" />
            <v-btn-toggle v-model="form.devise" mandatory color="primary" variant="outlined" density="comfortable" rounded="lg" style="height: 48px">
              <v-btn value="USD">USD</v-btn><v-btn value="CDF">FC</v-btn>
            </v-btn-toggle>
          </div>

          <p class="sa-section">Articles achetés</p>
          <v-select v-model="form.entrepotId" :items="entrepotsOptions" label="Entrepôt" prepend-inner-icon="mdi-warehouse"
            variant="outlined" density="comfortable" hide-details class="mb-3" />
          <div class="sa-ligne">
            <v-checkbox v-if="tauxTva > 0" v-model="form.soumisTva" :label="`TVA ${tauxTva} %`" density="comfortable" hide-details
              class="sa-ligne__tva" />
            <v-autocomplete v-model="form.articleId" :items="articlesOptions" :loading="chargementRef" label="Article"
              no-data-text="Aucun article dans cet entrepôt" variant="outlined" density="comfortable" hide-details class="sa-ligne__article" />
            <v-text-field v-model.number="form.quantite" type="number" label="Quantité" variant="outlined" density="comfortable"
              hide-details class="sa-ligne__nombre" />
            <v-text-field v-model.number="form.prixUnitaire" type="number" :label="`Prix unitaire (${form.devise === 'USD' ? 'USD' : 'FC'})`"
              variant="outlined" density="comfortable" hide-details class="sa-ligne__nombre" />
            <v-btn color="primary" variant="tonal" height="48" prepend-icon="mdi-plus" @click="ajouterLigne">Ajouter à la demande</v-btn>
          </div>

          <v-table v-if="panier.length" density="compact" class="mt-3">
            <thead><tr><th v-if="tauxTva > 0">TVA</th><th>Article</th><th>Entrepôt</th><th class="text-end">Quantité</th><th class="text-end">Prix unitaire</th><th class="text-end">Total</th><th /></tr></thead>
            <tbody>
              <tr v-for="(l, i) in panier" :key="`${l.articleId}-${l.entrepotId}`">
                <td v-if="tauxTva > 0"><v-checkbox v-model="l.soumisTva" density="compact" hide-details :aria-label="`Soumis à la TVA : ${l.libelle}`" /></td>
                <td>{{ l.libelle }}</td>
                <td class="text-caption">{{ l.entrepotNom }}</td>
                <td class="text-end text-no-wrap">{{ fmt(l.quantite) }} {{ l.unite || '' }}</td>
                <td class="text-end text-no-wrap">{{ fmtDevise(l.prixUnitaire) }}</td>
                <td class="text-end text-no-wrap font-weight-bold">{{ fmtDevise(l.quantite * l.prixUnitaire) }}<div v-if="l.soumisTva" class="text-caption font-weight-regular text-medium-emphasis">+ TVA {{ fmtDevise(tvaLigne(l)) }}</div></td>
                <td class="text-end"><v-btn icon="mdi-close" size="x-small" variant="text" color="error" @click="panier.splice(i, 1)" /></td>
              </tr>
            </tbody>
          </v-table>
          <p v-else class="text-caption text-medium-emphasis mt-2">Choisissez un article, sa quantité et son prix (hors taxe), puis « Ajouter à la demande ». Plusieurs articles peuvent être achetés sur la même note.</p>

          <p class="sa-section">Frais d'achat</p>
          <v-text-field v-model.number="form.fraisApproche" type="number" :label="`Transport et manutention (${form.devise === 'USD' ? 'USD' : 'FC'})`"
            prepend-inner-icon="mdi-truck-delivery-outline" variant="outlined" density="comfortable"
            hint="Facultatif : réparti sur le coût d'entrée en stock des articles" persistent-hint class="mb-3" />
          <v-textarea v-model="form.description" label="Description (facultatif)" rows="2" variant="outlined" density="comfortable" class="mb-2" />

          <div class="sa-total">
            <span>Articles (HT) : <strong>{{ fmtDevise(totalArticles) }}</strong></span>
            <span v-if="totalTva > 0">TVA ({{ tauxTva }} %) : <strong>{{ fmtDevise(totalTva) }}</strong></span>
            <span v-if="form.fraisApproche">Transport et manutention : <strong>{{ fmtDevise(Number(form.fraisApproche)) }}</strong></span>
            <span class="sa-total__general">Total de la demande : <strong>{{ fmtDevise(totalDemande) }}</strong></span>
          </div>
        </v-card-text>
        <v-card-actions class="px-6 pb-5">
          <v-spacer />
          <v-btn variant="text" @click="dialog = false">Annuler</v-btn>
          <v-btn color="primary" variant="flat" :loading="saving" :disabled="!panier.length" prepend-icon="mdi-send" @click="envoyerDemande">
            Envoyer la demande d'achat
          </v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>
  </div>
</template>

<style scoped>
.kpi-label { font-size: 0.72rem; color: var(--ink-soft); text-transform: uppercase; letter-spacing: 0.5px; }
.sa-section { font-size: 0.72rem; font-weight: 700; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ink-soft); margin: 18px 0 8px; }
.sa-ligne { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.sa-ligne__article { flex: 2 1 220px; }
.sa-ligne__nombre { flex: 1 1 110px; }
.sa-ligne__tva { flex: 0 0 auto; }
.sa-total { display: flex; flex-wrap: wrap; gap: 6px 18px; justify-content: flex-end; font-size: 0.88rem; margin-top: 6px; }
.sa-total__general { font-size: 1rem; }
.kpi-value { font-size: 1.25rem; font-weight: 700; color: var(--ink); margin-top: 4px; }
</style>
