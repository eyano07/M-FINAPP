<script setup lang="ts">
// Le caissier a LOGISTIQUE en LECTURE pour charger le catalogue depuis
// « Nouvelle vente » (V29), pas pour consulter les ecrans du domaine : la
// garde par roles l'exclut sans retirer la permission de module.
definePageMeta({ module: 'LOGISTIQUE', roles: ['LOGISTIQUE', 'DFIN', 'DA', 'DG', 'COMPTABLE', 'GEST_PATRIMOINE', 'RESP_CUISINE', 'RESP_BAR', 'ADMIN'] })

import type { ArticleCatalogue } from '~/components/logistique/FormulaireArticle.vue'

// 16/11/2026 : cette page ne montre plus que les ARTICLES À VENDRE (marchandises stockées, minerais compris). Les
// services vendables ont leur page (Logistique › Services), les consommables la leur (Patrimoine › Consommables),
// la carte du restaurant (plats, boissons, provisions) reste au module Restaurant et les biens durables de
// l'entreprise (immobilier, matériel roulant…) sont des immobilisations (Patrimoine › Immobilisations).
type Article = ArticleCatalogue & {
  vendable: boolean
  categorie?: string | null
  entrepotNom?: string | null
  compteStockLibelle?: string | null
  compteChargeLibelle?: string | null
  compteProduitLibelle?: string | null
  compteAchatLibelle?: string | null
}
interface NiveauStock { articleId: number, entrepotCode: string, quantite: number, valeurTotale: number, coutMoyen: number, quantiteDisponible: number }

const api = useApi()
const auth = useAuthStore()
const parametresStore = useParametresStore()
const loading = ref(false)
const erreur = ref('')
const articles = ref<Article[]>([])
const tauxChange = ref(1)
const formulaire = ref<{ ouvrir: (a?: ArticleCatalogue) => void } | null>(null)

const canWrite = computed(() => auth.hasAnyRole(['LOGISTIQUE', 'DFIN', 'ADMIN']))

// ── Filtres (écran + impression, qui n'imprime que le résultat filtré) ────
const filtreRecherche = ref('')
const filtreStatut = ref<'TOUS' | 'ACTIFS' | 'INACTIFS'>('TOUS')

const articlesFiltres = computed(() => {
  const q = filtreRecherche.value.trim().toLowerCase()
  return articles.value.filter((a) => {
    if (q && !a.code.toLowerCase().includes(q) && !a.libelle.toLowerCase().includes(q)) return false
    if (filtreStatut.value === 'ACTIFS' && !a.actif) return false
    if (filtreStatut.value === 'INACTIFS' && a.actif) return false
    return true
  })
})

const resumeFiltres = computed(() => {
  const parts: string[] = []
  if (filtreStatut.value !== 'TOUS') parts.push(filtreStatut.value === 'ACTIFS' ? 'Actifs' : 'Inactifs')
  if (filtreRecherche.value.trim()) parts.push(`« ${filtreRecherche.value.trim()} »`)
  return parts.length ? parts.join(' · ') : 'Tous les articles à vendre'
})

// Le tableau pagine ne rend que la page courante dans le DOM : sans bascule
// vers "toutes les lignes" au moment d'imprimer, seule la 1re page sortirait
// sur le papier — meme mecanique que balance-verification/index.vue.
const lignesParPage = ref(15)
const dateImpression = ref('')
function imprimer() {
  dateImpression.value = new Date().toLocaleString('fr-FR', { dateStyle: 'medium', timeStyle: 'short' })
  window.print()
}

async function charger() {
  loading.value = true
  erreur.value = ''
  try {
    const [arts, tauxData] = await Promise.all([
      api<Article[]>('/logistique/articles'),
      api<{ taux: number }>('/admin/taux-change').catch(() => ({ taux: 0 })) /* 0 et non 1 : un repli a 1 affichait les
        montants FC tels quels comme des USD (surevaluation d'un facteur
        egal au taux, ~2800x) sans que rien ne le signale. A 0, les
        convertisseurs (tous gardes par `taux > 0`) renvoient 0, valeur
        manifestement fausse plutot que plausible. */,
    ])
    articles.value = arts.filter(a => a.type === 'MARCHANDISE')
    // 0 et non 1 : evite d'enregistrer un prix FC egal au prix USD.
    tauxChange.value = tauxData.taux || 0
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Impossible de charger les articles.')
  } finally {
    loading.value = false
  }
}
onMounted(() => {
  charger()
  window.addEventListener('beforeprint', () => { lignesParPage.value = -1 })
  window.addEventListener('afterprint', () => { lignesParPage.value = 15 })
})

// ── Fiche de détail d'un article (clic sur sa ligne) : informations, stock et comptes d'imputation ─────────
// Comptes de TVA communs à tous les articles soumis : 4431 TVA facturée sur ventes (VenteService.COMPTE_TVA_FACTUREE),
// 4452 TVA récupérable sur achats (NoteFraisService.COMPTE_TVA_ACHATS).
const detail = reactive({ ouvert: false, article: null as Article | null, stock: [] as NiveauStock[], chargement: false })
async function ouvrirDetail(a: Article) {
  Object.assign(detail, { ouvert: true, article: a, stock: [], chargement: true })
  try {
    const niveaux = await api<NiveauStock[]>('/logistique/stock')
    if (detail.article?.id === a.id) detail.stock = niveaux.filter(n => n.articleId === a.id)
  } catch {
    detail.stock = []
  } finally {
    detail.chargement = false
  }
}
function clicLigne(ev: MouseEvent, { item }: { item: Article }) {
  if ((ev.target as HTMLElement).closest('button, a, input')) return
  ouvrirDetail(item)
}
const stockTotal = computed(() => ({
  quantite: detail.stock.reduce((t, n) => t + Number(n.quantite || 0), 0),
  valeur: detail.stock.reduce((t, n) => t + Number(n.valeurTotale || 0), 0),
}))
const comptesDetail = computed(() => {
  const a = detail.article
  if (!a) return []
  const lignes = [
    { role: 'Vente', icone: 'mdi-cash-register', numero: a.compteProduitNumero, libelle: a.compteProduitLibelle,
      usage: 'Crédité à la vente (chiffre d\'affaires).' },
    { role: 'Achat', icone: 'mdi-cart-arrow-down', numero: a.compteAchatNumero, libelle: a.compteAchatLibelle,
      usage: 'Débité au paiement d\'un achat de marchandise.' },
    { role: 'Stock', icone: 'mdi-warehouse', numero: a.compteStockNumero, libelle: a.compteStockLibelle,
      usage: 'Débité à l\'entrée en stock, crédité à la sortie (valeur au coût moyen).' },
    { role: 'Variation de stock', icone: 'mdi-swap-vertical', numero: a.compteChargeNumero, libelle: a.compteChargeLibelle,
      usage: 'Contrepartie du stock : coût des marchandises vendues.' },
  ]
  if (a.soumisTva) {
    lignes.push(
      { role: 'TVA collectée', icone: 'mdi-percent-outline', numero: '4431', libelle: 'TVA facturée sur ventes', usage: 'Créditée à la vente.' },
      { role: 'TVA récupérable', icone: 'mdi-percent-outline', numero: '4452', libelle: 'TVA récupérable sur achats', usage: 'Débitée à l\'achat.' },
    )
  }
  return lignes
})
const fmtQte = (n: number) => new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 3 }).format(n || 0)
const fmtUSDBrut = (n: number) => new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' }).format(n || 0)

const fmtUSD = (fc?: number) =>
  fc == null ? '—'
    : new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', maximumFractionDigits: 2 })
        .format(tauxChange.value > 0 ? fc / tauxChange.value : 0)
</script>

<template>
  <div>
    <CommunOngletsRubrique rubrique="catalogue" />
    <div class="page-head no-print">
      <div>
        <h1 class="page-title">Articles</h1>
        <p class="page-sub">Marchandises stockées destinées à la vente · les services ont leur page, le patrimoine reste au module Patrimoine</p>
      </div>
      <div class="d-flex ga-2">
        <v-btn v-if="articlesFiltres.length" color="error" variant="tonal" rounded="lg"
          prepend-icon="mdi-printer-outline" @click="imprimer">
          Imprimer
        </v-btn>
        <v-btn color="primary" variant="tonal" rounded="lg" prepend-icon="mdi-hand-extended-outline" to="/logistique/services">
          Services
        </v-btn>
        <v-btn v-if="canWrite" color="primary" prepend-icon="mdi-plus" rounded="lg" @click="formulaire?.ouvrir()">
          Nouvel article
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
          <span class="etat-print-header__doc">Articles à vendre</span>
          <span class="etat-print-header__service">{{ resumeFiltres }}</span>
        </div>
      </div>
      <div class="etat-print-header__meta print-entete__meta">
        <span>Imprimé le : {{ dateImpression }}</span>
      </div>
    </div>

    <v-alert v-if="erreur" type="error" variant="tonal" class="mb-4 no-print" closable @click:close="erreur = ''">
      {{ erreur }}
    </v-alert>

    <v-card class="classroom-card pa-4 mb-4 no-print">
      <v-row align="center" dense>
        <v-col cols="12" md="8">
          <v-text-field v-model="filtreRecherche" label="Rechercher (code, libellé)" variant="outlined"
            density="comfortable" hide-details prepend-inner-icon="mdi-magnify" clearable />
        </v-col>
        <v-col cols="12" md="4">
          <v-select v-model="filtreStatut" :items="[
            { title: 'Tous statuts', value: 'TOUS' },
            { title: 'Actifs', value: 'ACTIFS' },
            { title: 'Inactifs', value: 'INACTIFS' },
          ]" label="Statut" variant="outlined" density="comfortable" hide-details />
        </v-col>
      </v-row>
    </v-card>

    <v-card class="classroom-card">
      <v-data-table
        :headers="[
          { title: 'Code', key: 'code' },
          { title: 'Libellé', key: 'libelle' },
          { title: 'Unité', key: 'uniteMesure' },
          { title: 'Prix de vente', key: 'prixVente', align: 'end' },
          { title: 'TVA', key: 'soumisTva', align: 'center' },
          { title: 'Compte produit', key: 'compteProduitNumero' },
          { title: 'Actif', key: 'actif' },
          { title: '', key: 'actions', sortable: false },
        ]"
        :items="articlesFiltres"
        :loading="loading"
        :items-per-page="lignesParPage"
        hover class="table-articles" @click:row="clicLigne"
      >
        <template #item.libelle="{ item }">
          {{ item.libelle }}
          <v-chip v-if="item.minerais" color="amber-darken-3" size="x-small" variant="tonal" class="ml-1">
            Minerais
          </v-chip>
        </template>
        <template #item.prixVente="{ item }">
          <span :class="item.prixVente ? 'font-weight-medium' : 'text-medium-emphasis'">
            {{ fmtUSD(item.prixVente) }}
          </span>
        </template>
        <template #item.soumisTva="{ item }">
          <v-chip :color="item.soumisTva ? 'primary' : 'grey'" size="x-small" variant="tonal">
            {{ item.soumisTva ? 'Soumis' : 'Exonéré' }}
          </v-chip>
        </template>
        <template #item.compteProduitNumero="{ item }">
          <code v-if="item.compteProduitNumero" class="text-caption">{{ item.compteProduitNumero }}</code>
          <v-tooltip v-else text="Sans compte de produit, l'article ne peut pas être vendu" location="top">
            <template #activator="{ props }">
              <v-icon v-bind="props" icon="mdi-alert-outline" size="16" color="warning" />
            </template>
          </v-tooltip>
        </template>
        <template #item.actif="{ item }">
          <v-chip :color="item.actif ? 'success' : 'grey'" size="small" variant="flat">
            {{ item.actif ? 'Oui' : 'Non' }}
          </v-chip>
        </template>
        <template #item.actions="{ item }">
          <v-btn v-if="canWrite" class="no-print" size="small" variant="text" icon="mdi-pencil" @click="formulaire?.ouvrir(item)" />
        </template>
      </v-data-table>
    </v-card>

    <v-dialog v-model="detail.ouvert" max-width="820" scrollable>
      <v-card v-if="detail.article" class="pa-2">
        <v-card-title class="d-flex align-center flex-wrap ga-2 font-weight-bold">
          <v-icon icon="mdi-package-variant-closed" color="primary" />{{ detail.article.libelle }}
          <v-spacer />
          <v-chip size="small" variant="tonal" :color="detail.article.soumisTva ? 'primary' : 'grey'">{{ detail.article.soumisTva ? 'Soumis à TVA' : 'Exonéré de TVA' }}</v-chip>
          <v-chip size="small" variant="flat" :color="detail.article.actif ? 'success' : 'grey'">{{ detail.article.actif ? 'Actif' : 'Inactif' }}</v-chip>
        </v-card-title>
        <v-card-subtitle><code>{{ detail.article.code }}</code><span v-if="detail.article.minerais"> · Minerais</span></v-card-subtitle>
        <v-card-text>
          <div class="art-grille">
            <div><span>Unité</span><strong>{{ detail.article.uniteMesure || '—' }}</strong></div>
            <div><span>Catégorie</span><strong>{{ detail.article.categorie || '—' }}</strong></div>
            <div><span>Entrepôt</span><strong>{{ detail.article.entrepotNom || '—' }}</strong></div>
            <div><span>Fournisseur habituel</span><strong>{{ detail.article.fournisseurNom || '—' }}</strong></div>
            <div><span>Prix de vente (HT)</span><strong>{{ fmtUSD(detail.article.prixVente) }}</strong></div>
            <div><span>Prix d'achat indicatif</span><strong>{{ fmtUSD(detail.article.prixAchat) }}</strong></div>
            <div><span>Stock minimum</span><strong>{{ fmtQte(detail.article.stockMin) }}</strong></div>
            <div><span>En stock</span><strong>{{ detail.chargement ? '…' : `${fmtQte(stockTotal.quantite)} ${detail.article.uniteMesure || ''}` }}</strong></div>
            <div><span>Valeur du stock</span><strong>{{ detail.chargement ? '…' : fmtUSDBrut(stockTotal.valeur) }}</strong></div>
          </div>

          <h4 class="art-titre"><v-icon icon="mdi-book-open-variant" size="18" />Comptes de l'article</h4>
          <div class="art-comptes">
            <div v-for="c in comptesDetail" :key="c.role" class="art-compte">
              <v-icon :icon="c.icone" size="18" class="art-compte__icone" />
              <div class="art-compte__texte">
                <span class="art-compte__role">{{ c.role }}</span>
                <span class="art-compte__usage">{{ c.usage }}</span>
              </div>
              <div class="art-compte__numero">
                <code v-if="c.numero">{{ c.numero }}</code>
                <span v-else class="text-warning">Non défini</span>
                <span v-if="c.libelle" class="art-compte__libelle">{{ c.libelle }}</span>
              </div>
            </div>
          </div>

          <template v-if="detail.stock.length > 1">
            <h4 class="art-titre"><v-icon icon="mdi-warehouse" size="18" />Stock par entrepôt</h4>
            <div v-for="n in detail.stock" :key="n.entrepotCode" class="art-stock">
              <span>{{ n.entrepotCode }}</span><span>{{ fmtQte(n.quantite) }}</span><span>CMP {{ fmtUSDBrut(n.coutMoyen) }}</span><strong>{{ fmtUSDBrut(n.valeurTotale) }}</strong>
            </div>
          </template>
        </v-card-text>
        <v-card-actions>
          <v-btn v-if="canWrite" variant="text" prepend-icon="mdi-pencil" @click="formulaire?.ouvrir(detail.article); detail.ouvert = false">Modifier</v-btn>
          <v-spacer /><v-btn variant="text" @click="detail.ouvert = false">Fermer</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <LogistiqueFormulaireArticle ref="formulaire" type="MARCHANDISE" :taux-change="tauxChange" @enregistre="charger" />
  </div>
</template>

<style scoped>
.table-articles :deep(tbody tr) { cursor: pointer; }
.art-grille { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 10px 16px; margin-bottom: 18px; }
.art-grille > div { display: flex; flex-direction: column; gap: 2px; padding: 8px 12px; border-radius: 12px; background: rgba(var(--v-theme-on-surface), .04); }
.art-grille span { font-size: .72rem; text-transform: uppercase; letter-spacing: .5px; opacity: .65; }
.art-grille strong { font-size: .92rem; }
.art-titre { display: flex; align-items: center; gap: 6px; margin: 16px 0 8px; font-size: .95rem; }
.art-comptes { display: flex; flex-direction: column; gap: 6px; }
.art-compte { display: flex; align-items: center; gap: 12px; padding: 8px 12px; border-radius: 12px; border: 1px solid rgba(var(--v-theme-on-surface), .1); }
.art-compte__icone { color: rgb(var(--v-theme-primary)); }
.art-compte__texte { flex: 1; display: flex; flex-direction: column; min-width: 0; }
.art-compte__role { font-weight: 700; font-size: .9rem; }
.art-compte__usage { font-size: .76rem; opacity: .7; }
.art-compte__numero { display: flex; flex-direction: column; align-items: flex-end; text-align: right; }
.art-compte__numero code { font-size: .95rem; font-weight: 700; }
.art-compte__libelle { font-size: .74rem; opacity: .75; }
.art-stock { display: grid; grid-template-columns: 1fr auto auto auto; gap: 16px; padding: 6px 12px; font-size: .85rem; border-bottom: 1px dashed rgba(var(--v-theme-on-surface), .12); }
@media (max-width: 600px) { .art-compte { flex-wrap: wrap; } .art-compte__numero { align-items: flex-start; text-align: left; } }
</style>
