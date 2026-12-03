<script setup lang="ts">
/**
 * Un projet (27/11/2026) : liste de besoins (envoyée au comptable), fiche de stock projet (entrées par les achats payés
 * sur ses comptes « Projet … », sorties, transferts, ajustements — aucune pièce comptable), acquisitions affectées et
 * dépenses en argent. Impression de la fiche et export Excel.
 */
definePageMeta({ module: 'LOGISTIQUE', roles: ['LOGISTIQUE', 'GEST_PATRIMOINE', 'COMPTABLE', 'DFIN', 'DA', 'DG', 'ADMIN'] })

interface Projet {
  id: number, code: string, nom: string, description: string | null, statut: string, motifRetour: string | null,
  budgetId: number | null, budgetReference: string | null, budgetStatut: string | null, nombreBesoins: number,
  prevuUsd: number, payeUsd: number
}
interface Article {
  id: number, designation: string, unite: string | null, quantitePrevue: number, prixEstimeUsd: number, nature: 'ACHAT' | 'ACQUISITION',
  devisePrix?: 'USD' | 'CDF', prixSaisi?: number | null,
  compteNumero: string | null, compteLibelle: string | null, entrees: number, sorties: number, solde: number, valeurUsd: number, payeUsd: number,
  /** Acquisition amortie (fiche d'immobilisation amortissable) : elle ne revient pas au stock des projets. */
  amortissable: boolean
}
interface Mouvement {
  id: number, designation: string, date: string, type: string, quantite: number, montantUsd: number, noteId: number | null,
  noteReference: string | null, projetLie: string | null, commentaire: string | null, auteur: string | null
}
interface Acquisition { id: number, reference: string, libelle: string, compte: string | null, dateAcquisition: string | null, valeurUsd: number, statut: string }
interface NoteLiee { id: number, reference: string, objet: string, statut: string, montantUsd: number }
interface Depenses { prevuBudget: number | null, prevuBesoins: number, engage: number, paye: number, reste: number, notes: NoteLiee[] }
interface Detail { projet: Projet, articles: Article[], mouvements: Mouvement[], acquisitions: Acquisition[], depenses: Depenses }

const route = useRoute()
const id = computed(() => Number(route.params.id))
const api = useApi()
const auth = useAuthStore()
const parametresStore = useParametresStore()
const peutEcrire = computed(() => auth.hasRole('LOGISTIQUE'))
// Comptable (ou DFIN) : valide l'état de besoins en créant le budget du projet (page Projets à budgéter).
const peutBudgeter = computed(() => auth.hasAnyRole(['COMPTABLE', 'DFIN']))
const detail = ref<Detail | null>(null)
const tous = ref<Projet[]>([])
const onglet = ref('stock')
const erreur = ref('')
const succes = ref('')
const occupe = ref(false)

useHead({ title: computed(() => (detail.value ? `Projet ${detail.value.projet.code} — ${detail.value.projet.nom}` : 'Projet')) })

// Besoins modifiables en brouillon, retournés, et encore après l'envoi au comptable tant qu'il n'a pas créé le budget.
const modifiable = computed(() => ['BROUILLON', 'RETOURNE', 'ENVOYE'].includes(detail.value?.projet.statut || ''))
const dejaEnvoye = computed(() => detail.value?.projet.statut === 'ENVOYE')
// Le comptable (ou le DFIN) modifie aussi les besoins d'un projet envoyé, avant de créer son budget (02/12/2026).
// Projet budgété dont le budget n'est pas encore approuvé (03/12/2026) : le comptable modifie ici les besoins, et le budget
// envoyé au DFIN ou au DA est mis à jour (au lieu de passer par la simulation du budget).
const budgetModifiable = computed(() => detail.value?.projet.statut === 'BUDGETE'
  && ['BROUILLON', 'A_VERIFIER_DFIN', 'SOUMIS'].includes(detail.value?.projet.budgetStatut || ''))
const edition = computed(() => (peutEcrire.value && modifiable.value) || (peutBudgeter.value && (dejaEnvoye.value || budgetModifiable.value)))
const parLeComptable = computed(() => !peutEcrire.value && peutBudgeter.value)
const supprimable = computed(() => ['BROUILLON', 'RETOURNE'].includes(detail.value?.projet.statut || ''))

async function charger() {
  erreur.value = ''
  try {
    const [d, l, t] = await Promise.all([api<Detail>(`/logistique/projets/${id.value}`), api<Projet[]>('/logistique/projets'),
      api<{ taux: number }>('/admin/taux-change').catch(() => ({ taux: 0 }))])
    detail.value = d
    tous.value = l
    tauxDuJour.value = Number(t.taux) || 0
    besoins.value = d.articles.map(a => ({ id: a.id, designation: a.designation, unite: a.unite || '', quantite: Number(a.quantitePrevue),
      enFc: a.devisePrix === 'CDF', prix: Number(a.devisePrix === 'CDF' && a.prixSaisi != null ? a.prixSaisi : a.prixEstimeUsd), nature: a.nature }))
    if (!besoins.value.length && edition.value) { onglet.value = 'besoins'; ajouterBesoin() }
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Projet introuvable.')
  }
}
onMounted(() => { charger(); parametresStore.charger() })

// ── Besoins ──────────────────────────────────────────────────────────────
// Prix saisi en dollars ou, case « FC » cochée, en francs : le total est toujours en dollars, au taux du jour.
interface Besoin { id?: number | null, designation: string, unite: string, quantite: number | null, prix: number | null, enFc: boolean, nature: 'ACHAT' | 'ACQUISITION' }
const besoins = ref<Besoin[]>([])
const tauxDuJour = ref(0)
function ajouterBesoin() { besoins.value.push({ designation: '', unite: '', quantite: 1, prix: 0, enFc: false, nature: 'ACHAT' }) }
/** Prix unitaire en dollars (francs convertis au taux du jour). */
const prixUsd = (b: Besoin) => (b.enFc ? (tauxDuJour.value > 0 ? (Number(b.prix) || 0) / tauxDuJour.value : 0) : Number(b.prix) || 0)
const totalLigne = (b: Besoin) => (Number(b.quantite) || 0) * prixUsd(b)
const totalBesoins = computed(() => besoins.value.reduce((t, b) => t + totalLigne(b), 0))
const fcSansTaux = computed(() => besoins.value.some(b => b.enFc) && tauxDuJour.value <= 0)
const besoinsValides = computed(() => !fcSansTaux.value && besoins.value.every(b => b.designation.trim() && Number(b.quantite) > 0 && Number(b.prix) >= 0))

async function enregistrerBesoins(puisEnvoyer = false) {
  occupe.value = true
  erreur.value = ''
  try {
    const chemin = parLeComptable.value ? `/budgets/projets/${id.value}/besoins` : `/logistique/projets/${id.value}/besoins`
    await api(chemin, { method: 'PUT', body: { besoins: besoins.value.map(b => ({
      designation: b.designation.trim(), unite: b.unite.trim() || null, quantite: Number(b.quantite), prixEstimeUsd: Number(b.prix),
      devise: b.enFc ? 'CDF' : 'USD', nature: b.nature, id: b.id ?? null })) } })
    if (puisEnvoyer) {
      await api(`/logistique/projets/${id.value}/envoyer`, { method: 'POST' })
      succes.value = 'Projet envoyé au comptable, qui va créer son budget.'
    } else {
      succes.value = parLeComptable.value && budgetModifiable.value ? 'Besoins modifiés et budget du projet mis à jour : la logistique est prévenue.'
        : parLeComptable.value ? 'Besoins modifiés : la logistique est prévenue.'
        : dejaEnvoye.value ? 'Besoins modifiés : le comptable est prévenu.' : 'Besoins enregistrés.'
    }
    await charger()
  } catch (e) {
    erreur.value = messageErreurApi(e, "Les besoins n'ont pas été enregistrés.")
  } finally {
    occupe.value = false
  }
}

// ── Mouvements de stock ──────────────────────────────────────────────────
const mv = reactive({ ouvert: false, type: 'SORTIE' as 'SORTIE' | 'AJUSTEMENT' | 'RETOUR' | 'TRANSFERT', article: null as Article | null,
  quantite: null as number | null, projetCibleId: null as number | null, commentaire: '', enCours: false })
function ouvrirMouvement(a: Article, type: 'SORTIE' | 'AJUSTEMENT' | 'RETOUR' | 'TRANSFERT') {
  Object.assign(mv, { ouvert: true, type, article: a, quantite: type === 'RETOUR' ? Number(a.solde) : null, projetCibleId: null, commentaire: '' })
}
const autresProjets = computed(() => tous.value.filter(p => p.id !== id.value && p.statut !== 'CLOTURE'))
async function enregistrerMouvement() {
  if (!mv.article) return
  mv.enCours = true
  try {
    detail.value = await api<Detail>(`/logistique/projets/${id.value}/mouvements`, { method: 'POST', body: {
      articleId: mv.article.id, type: mv.type, quantite: Number(mv.quantite), projetCibleId: mv.projetCibleId, commentaire: mv.commentaire || null } })
    mv.ouvert = false
    succes.value = 'Mouvement enregistré.'
  } catch (e) {
    erreur.value = messageErreurApi(e, "Le mouvement n'a pas été enregistré.")
    mv.ouvert = false
  } finally {
    mv.enCours = false
  }
}

// ── Affectations : annuler ou ajuster (03/12/2026) ──────────────────────
const affectationModifiable = (m: Mouvement) => peutEcrire.value && m.type === 'AFFECTATION' && detail.value?.projet.statut !== 'CLOTURE'
async function annulerAffectation(m: Mouvement) {
  if (!(await dialogues.confirmer({ titre: 'Annuler cette affectation ?', bouton: 'Annuler l’affectation', nature: 'attention',
    message: `${fmtQ(m.quantite)} « ${m.designation} » (${fmt(m.montantUsd)} USD) retournent au stock commun des projets, comme s’ils n’avaient jamais été affectés.` }))) return
  try {
    detail.value = await api<Detail>(`/logistique/projets/${id.value}/affectations/${m.id}`, { method: 'DELETE' })
    succes.value = 'Affectation annulée : le bien est revenu au stock commun des projets.'
  } catch (e) {
    erreur.value = messageErreurApi(e, "L'affectation n'a pas été annulée.")
  }
}
async function ajusterAffectation(m: Mouvement) {
  const saisie = await dialogues.saisir({ titre: `Ajuster l’affectation — ${m.designation}`, libelle: 'Nouvelle quantité affectée',
    message: `Actuellement ${fmtQ(m.quantite)}. Plus : pris dans le stock commun des projets ; moins : rendu au stock commun.`,
    obligatoire: true, multiligne: false, inputmode: 'decimal', placeholder: String(m.quantite), bouton: 'Ajuster' })
  if (saisie == null) return
  const quantite = Number(String(saisie).replace(',', '.'))
  if (!(quantite > 0)) { erreur.value = 'La quantité doit être positive (pour tout rendre, annulez l’affectation).'; return }
  try {
    detail.value = await api<Detail>(`/logistique/projets/${id.value}/affectations/${m.id}`, { method: 'PUT', body: { quantite } })
    succes.value = 'Affectation ajustée.'
  } catch (e) {
    erreur.value = messageErreurApi(e, "L'affectation n'a pas été ajustée.")
  }
}

// ── Acquisitions ─────────────────────────────────────────────────────────
const acq = reactive({ ouvert: false, liste: [] as Acquisition[], choix: null as number | null, enCours: false })
async function ouvrirAffectation() {
  acq.ouvert = true
  acq.choix = null
  acq.liste = await api<Acquisition[]>('/logistique/projets/acquisitions-affectables').catch(() => [])
}
async function affecterAcquisition(immoId: number, projetId: number | null) {
  acq.enCours = true
  try {
    await api(`/logistique/projets/acquisitions/${immoId}/affectation`, { method: 'POST', body: { projetId } })
    acq.ouvert = false
    await charger()
  } catch (e) {
    erreur.value = messageErreurApi(e, "L'affectation a échoué.")
  } finally {
    acq.enCours = false
  }
}

// ── Actions ──────────────────────────────────────────────────────────────
const dialogues = useDialogues()
async function cloturer() {
  if (!(await dialogues.confirmer({ titre: 'Clôturer le projet ?', message: 'Sa fiche de stock reste consultable ; plus aucun transfert ne pourra le viser.', bouton: 'Clôturer' }))) return
  await api(`/logistique/projets/${id.value}/cloturer`, { method: 'POST' }).catch(e => { erreur.value = messageErreurApi(e, 'Clôture impossible.') })
  await charger()
}
async function supprimer() {
  if (!(await dialogues.confirmer({ titre: 'Supprimer ce projet ?', message: 'Le projet et sa liste de besoins seront supprimés.', bouton: 'Supprimer', nature: 'danger' }))) return
  try {
    await api(`/logistique/projets/${id.value}`, { method: 'DELETE' })
    await navigateTo('/logistique/projets')
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Suppression impossible.')
  }
}
const exportEnCours = ref(false)
async function exporter() {
  exportEnCours.value = true
  try {
    await telechargerFichier(api, `/logistique/projets/${id.value}/export`, `Projet_${detail.value?.projet.code}_${new Date().toISOString().slice(0, 10)}.xlsx`)
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Export impossible.')
  } finally {
    exportEnCours.value = false
  }
}
const dateImpression = ref('')
function imprimer() {
  dateImpression.value = new Date().toLocaleString('fr-FR', { dateStyle: 'medium', timeStyle: 'short' })
  nextTick(() => window.print())
}

const STATUTS: Record<string, { libelle: string, couleur: string }> = {
  BROUILLON: { libelle: 'Brouillon', couleur: 'grey' }, ENVOYE: { libelle: 'Envoyé au comptable', couleur: 'blue' },
  RETOURNE: { libelle: 'Retourné', couleur: 'warning' }, BUDGETE: { libelle: 'Budgété', couleur: 'success' },
  CLOTURE: { libelle: 'Clôturé', couleur: 'deep-purple' },
}
const TYPES: Record<string, string> = {
  ACHAT: 'Achat payé', AFFECTATION: 'Affecté au projet', AFFECTATION_SORTIE: 'Affecté (sortie du stock)', RETOUR_STOCK: 'Retour au stock des projets', RETOUR_STOCK_ENTREE: 'Retour d’un projet', SORTIE: 'Sortie', TRANSFERT_SORTIE: 'Transfert sortant', TRANSFERT_ENTREE: 'Transfert entrant',
  RETOUR_FONDS: 'Retour de fonds', AJUSTEMENT: 'Ajustement',
}
const fmt = (v: number | null | undefined) => new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(Number(v || 0))
const fmtQ = (v: number | null | undefined) => new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 3 }).format(Number(v || 0))
const fmtDate = (d: string | null) => (d ? new Date(d).toLocaleDateString('fr-FR') : '—')
const totalValeur = computed(() => (detail.value?.articles || []).reduce((t, a) => t + Number(a.valeurUsd), 0))
</script>

<template>
  <div v-if="detail" class="projet">
    <div class="page-head no-print">
      <div style="min-width: 0">
        <h1 class="page-title">{{ detail.projet.nom }}
          <v-chip size="small" variant="tonal" :color="STATUTS[detail.projet.statut]?.color || STATUTS[detail.projet.statut]?.couleur" class="ml-2 align-middle">
            {{ STATUTS[detail.projet.statut]?.libelle }}</v-chip>
        </h1>
        <p class="page-sub">{{ detail.projet.code }}<template v-if="detail.projet.budgetReference"> · budget
          <NuxtLink v-if="auth.hasAnyRole(['COMPTABLE', 'DFIN', 'DA', 'DG', 'ADMIN', 'CAISSIER'])" :to="`/budgets/${detail.projet.budgetId}`">{{ detail.projet.budgetReference }}</NuxtLink>
          <template v-else>{{ detail.projet.budgetReference }}</template></template>
          <template v-if="detail.projet.description"> · {{ detail.projet.description }}</template></p>
      </div>
      <div class="d-flex flex-wrap ga-2 justify-end">
        <v-btn v-if="peutBudgeter && detail.projet.statut === 'ENVOYE'" color="primary" variant="flat" rounded="lg"
          prepend-icon="mdi-file-document-plus-outline" :to="`/budgets/projets?creer=${detail.projet.id}`">Créer le budget</v-btn>
        <v-btn variant="tonal" rounded="lg" prepend-icon="mdi-printer-outline" @click="imprimer">Imprimer</v-btn>
        <v-btn color="success" variant="tonal" rounded="lg" prepend-icon="mdi-file-excel-outline" :loading="exportEnCours" @click="exporter">Excel</v-btn>
        <v-btn v-if="peutEcrire && detail.projet.statut === 'BUDGETE'" variant="tonal" rounded="lg" prepend-icon="mdi-archive-outline" @click="cloturer">Clôturer</v-btn>
        <v-btn v-if="peutEcrire && supprimable" variant="text" color="error" rounded="lg" prepend-icon="mdi-delete-outline" @click="supprimer">Supprimer</v-btn>
        <v-btn variant="text" prepend-icon="mdi-arrow-left" to="/logistique/projets">Projets</v-btn>
      </div>
    </div>

    <!-- En-tête d'impression -->
    <div class="etat-print-header print-entete">
      <div class="etat-print-header__brand print-entete__marque">
        <div>
          <span class="etat-print-header__company print-entete__nom">{{ parametresStore.parametres.nom }}</span>
          <span class="etat-print-header__doc">Fiche de stock projet — {{ detail.projet.code }} {{ detail.projet.nom }}</span>
        </div>
      </div>
      <div class="etat-print-header__meta print-entete__meta">
        <span>Budget : <strong>{{ detail.projet.budgetReference || '—' }}</strong></span>
        <span>Imprimé le : {{ dateImpression }}</span>
      </div>
    </div>

    <v-alert v-if="erreur" type="error" variant="tonal" class="mb-4 no-print" closable @click:close="erreur = ''">{{ erreur }}</v-alert>
    <v-alert v-if="succes" type="success" variant="tonal" class="mb-4 no-print" closable @click:close="succes = ''">{{ succes }}</v-alert>
    <v-alert v-if="detail.projet.statut === 'RETOURNE' && detail.projet.motifRetour" type="warning" variant="tonal" class="mb-4">
      Retourné par le comptable : {{ detail.projet.motifRetour }}
    </v-alert>

    <!-- Dépenses en un coup d'œil -->
    <div class="kpis mb-4">
      <div class="kpi"><span>Prévu</span><strong>{{ fmt(detail.depenses.prevuBudget ?? detail.depenses.prevuBesoins) }}</strong>
        <small>{{ detail.depenses.prevuBudget != null ? 'au budget' : 'besoins estimés' }}</small></div>
      <div class="kpi"><span>Engagé</span><strong>{{ fmt(detail.depenses.engage) }}</strong><small>biens disponibles dans le stock des projets</small></div>
      <div class="kpi"><span>Exécuté</span><strong>{{ fmt(detail.depenses.paye) }}</strong><small>biens affectés au projet</small></div>
      <div class="kpi" :class="{ 'kpi--negatif': detail.depenses.reste < 0 }"><span>Reste</span><strong>{{ fmt(detail.depenses.reste) }}</strong><small>USD</small></div>
      <div class="kpi"><span>Valeur en stock</span><strong>{{ fmt(totalValeur) }}</strong><small>USD</small></div>
    </div>

    <v-tabs v-model="onglet" color="primary" class="mb-3 no-print">
      <v-tab value="besoins" prepend-icon="mdi-format-list-checks">Besoins</v-tab>
      <v-tab value="stock" prepend-icon="mdi-package-variant">Fiche de stock</v-tab>
      <v-tab value="acquisitions" prepend-icon="mdi-office-building-cog-outline">Acquisitions</v-tab>
      <v-tab value="depenses" prepend-icon="mdi-cash-multiple">Dépenses</v-tab>
    </v-tabs>

    <!-- Besoins -->
    <v-card v-show="onglet === 'besoins'" class="classroom-card mb-4 bloc">
      <div class="pa-4 pb-2 bloc-titre">Liste des besoins</div>
      <v-table density="compact">
        <thead><tr><th>Désignation</th><th>Nature</th><th>Unité</th><th class="text-end">Quantité</th><th class="text-end">Prix estimé</th><th class="text-center">FC</th><th class="text-end">Total (USD)</th><th v-if="edition" /></tr></thead>
        <tbody v-if="edition">
          <tr v-for="(b, i) in besoins" :key="i">
            <td><v-text-field v-model="b.designation" density="compact" variant="outlined" hide-details placeholder="ex. Ciment 50 kg" /></td>
            <td style="width: 170px"><v-select v-model="b.nature" :items="[{ title: 'Achat divers', value: 'ACHAT' }, { title: 'Acquisition', value: 'ACQUISITION' }]" density="compact" variant="outlined" hide-details /></td>
            <td style="width: 110px"><v-text-field v-model="b.unite" density="compact" variant="outlined" hide-details placeholder="sac" /></td>
            <td style="width: 110px"><v-text-field v-model.number="b.quantite" type="number" density="compact" variant="outlined" hide-details /></td>
            <td style="width: 150px"><v-text-field v-model.number="b.prix" type="number" density="compact" variant="outlined" hide-details
              :suffix="b.enFc ? 'FC' : 'USD'" /></td>
            <td class="text-center" style="width: 60px"><v-checkbox-btn v-model="b.enFc" density="compact" title="Prix saisi en francs (converti en dollars au taux du jour)" /></td>
            <td class="text-end text-no-wrap">{{ fmt(totalLigne(b)) }}</td>
            <td><v-btn icon="mdi-delete-outline" size="small" variant="text" color="error" @click="besoins.splice(i, 1)" /></td>
          </tr>
        </tbody>
        <tbody v-else>
          <tr v-for="a in detail.articles" :key="a.id">
            <td>{{ a.designation }}<div v-if="a.compteNumero" class="text-caption text-medium-emphasis">{{ a.compteNumero }} · {{ a.compteLibelle }}</div></td>
            <td>{{ a.nature === 'ACHAT' ? 'Achat divers' : 'Acquisition' }}</td>
            <td>{{ a.unite || '—' }}</td>
            <td class="text-end">{{ fmtQ(a.quantitePrevue) }}</td>
            <td class="text-end text-no-wrap">{{ a.devisePrix === 'CDF' && a.prixSaisi != null ? `${fmt(a.prixSaisi)} FC` : `${fmt(a.prixEstimeUsd)} USD` }}</td>
            <td class="text-center">{{ a.devisePrix === 'CDF' ? '✓' : '' }}</td>
            <td class="text-end">{{ fmt(a.quantitePrevue * a.prixEstimeUsd) }}</td>
          </tr>
        </tbody>
        <tfoot><tr class="font-weight-bold"><td colspan="6">Total estimé (USD)<span v-if="tauxDuJour > 0" class="text-caption text-medium-emphasis font-weight-regular"> · taux du jour {{ fmt(tauxDuJour) }} FC pour 1 USD</span>
          <span v-if="fcSansTaux" class="text-caption text-error font-weight-regular"> · aucun taux du jour : impossible de convertir les prix en FC</span></td><td class="text-end">{{ fmt(edition ? totalBesoins : detail.projet.prevuUsd) }}</td><td v-if="edition" /></tr></tfoot>
      </v-table>
      <div v-if="edition" class="pa-4 d-flex flex-wrap ga-2 no-print">
        <v-btn variant="tonal" prepend-icon="mdi-plus" @click="ajouterBesoin">Ajouter un besoin</v-btn>
        <v-spacer />
        <span v-if="parLeComptable && budgetModifiable" class="text-caption text-medium-emphasis align-self-center">
          Le budget {{ detail.projet.budgetReference }} n'est pas encore approuvé : vos modifications le mettent à jour
          (le {{ detail.projet.budgetStatut === 'SOUMIS' ? 'DA' : 'DFIN' }} en est prévenu) et la logistique est prévenue.
        </span>
        <span v-else-if="parLeComptable" class="text-caption text-medium-emphasis align-self-center">
          Modifiable jusqu'à la création du budget : la logistique est prévenue de chaque changement.
        </span>
        <span v-else-if="dejaEnvoye" class="text-caption text-medium-emphasis align-self-center">
          Déjà chez le comptable : modifiable jusqu'à la création du budget, le comptable est prévenu de chaque changement.
        </span>
        <v-btn :variant="dejaEnvoye || budgetModifiable ? 'flat' : 'outlined'" :color="dejaEnvoye || budgetModifiable ? 'primary' : undefined" :loading="occupe"
          :disabled="!besoinsValides || ((dejaEnvoye || budgetModifiable) && !besoins.length)"
          prepend-icon="mdi-content-save-outline" @click="enregistrerBesoins(false)">{{ budgetModifiable ? 'Enregistrer et mettre à jour le budget' : dejaEnvoye ? 'Enregistrer les modifications' : 'Enregistrer' }}</v-btn>
        <v-btn v-if="!dejaEnvoye && !budgetModifiable" color="primary" :loading="occupe" :disabled="!besoinsValides || !besoins.length" prepend-icon="mdi-send" @click="enregistrerBesoins(true)">Envoyer au comptable</v-btn>
      </div>
      <p v-else-if="detail.projet.statut === 'ENVOYE'" class="pa-4 mb-0 text-medium-emphasis">En attente du comptable, qui crée le budget du projet.</p>
    </v-card>

    <!-- Fiche de stock -->
    <v-card v-show="onglet === 'stock'" class="classroom-card mb-4 bloc bloc--imprime">
      <div class="pa-4 pb-2 bloc-titre">Fiche de stock projet</div>
      <p class="px-4 text-caption text-medium-emphasis">Entrées : biens affectés au projet depuis le stock des projets. Sorties : biens utilisés, ajustements négatifs, retours au stock des projets. Séparée du stock global : aucune variation de stock, aucune écriture.</p>
      <v-table density="compact">
        <thead><tr><th>Désignation</th><th>Compte</th><th class="text-end">Prévu</th><th class="text-end">Entrées</th><th class="text-end">Sorties</th><th class="text-end">Solde</th><th class="text-end">Valeur (USD)</th><th v-if="peutEcrire" class="no-print" /></tr></thead>
        <tbody>
          <tr v-if="!detail.articles.length"><td colspan="8" class="text-center text-medium-emphasis py-4">Aucun article : les besoins deviennent des articles quand le budget est créé.</td></tr>
          <tr v-for="a in detail.articles" :key="a.id">
            <td>{{ a.designation }}<span v-if="a.unite" class="text-caption text-medium-emphasis"> ({{ a.unite }})</span>
              <v-chip v-if="a.nature === 'ACQUISITION'" size="x-small" variant="tonal" color="indigo" class="ml-1">Acquisition</v-chip></td>
            <td class="text-caption">{{ a.compteNumero || '—' }}</td>
            <td class="text-end">{{ fmtQ(a.quantitePrevue) }}</td>
            <td class="text-end">{{ fmtQ(a.entrees) }}</td>
            <td class="text-end">{{ fmtQ(a.sorties) }}</td>
            <td class="text-end font-weight-bold">{{ fmtQ(a.solde) }}</td>
            <td class="text-end">{{ fmt(a.valeurUsd) }}</td>
            <td v-if="peutEcrire" class="no-print text-no-wrap">
              <!-- Une acquisition ne sort pas : elle revient au stock des projets à la fin du projet (si elle n'est pas amortie). -->
              <v-btn v-if="a.nature !== 'ACQUISITION'" size="small" variant="text" :disabled="a.solde <= 0" @click="ouvrirMouvement(a, 'SORTIE')">Sortie</v-btn>
              <v-btn size="small" variant="text" @click="ouvrirMouvement(a, 'AJUSTEMENT')">Ajuster</v-btn>
              <v-btn v-if="!(a.nature === 'ACQUISITION' && a.amortissable)" size="small" variant="text" color="warning" :disabled="a.solde <= 0" @click="ouvrirMouvement(a, 'RETOUR')">Retour</v-btn>
              <span v-else class="text-caption text-medium-emphasis ml-2" title="Immobilisation amortie : elle reste au projet">Amortie</span>
            </td>
          </tr>
        </tbody>
        <tfoot><tr class="font-weight-bold"><td colspan="6">Valeur totale</td><td class="text-end">{{ fmt(totalValeur) }}</td><td v-if="peutEcrire" class="no-print" /></tr></tfoot>
      </v-table>
      <div class="pa-4 pb-2 bloc-titre">Mouvements</div>
      <v-table density="compact">
        <thead><tr><th>Date</th><th>Article</th><th>Mouvement</th><th class="text-end">Quantité</th><th class="text-end">Montant (USD)</th><th>Pièce / projet</th><th>Commentaire</th><th v-if="peutEcrire" class="no-print" /></tr></thead>
        <tbody>
          <tr v-if="!detail.mouvements.length"><td :colspan="peutEcrire ? 8 : 7" class="text-center text-medium-emphasis py-4">Aucun mouvement.</td></tr>
          <tr v-for="m in detail.mouvements" :key="m.id">
            <td class="text-no-wrap">{{ fmtDate(m.date) }}</td>
            <td>{{ m.designation }}</td>
            <td>{{ TYPES[m.type] || m.type }}</td>
            <td class="text-end" :class="m.quantite < 0 ? 'text-error' : 'text-success'">{{ m.quantite > 0 ? '+' : '' }}{{ fmtQ(m.quantite) }}</td>
            <td class="text-end">{{ fmt(m.montantUsd) }}</td>
            <td class="text-caption"><NuxtLink v-if="m.noteId" :to="`/notes-frais/${m.noteId}`">{{ m.noteReference }}</NuxtLink><template v-else>{{ m.projetLie || '—' }}</template></td>
            <td class="text-caption">{{ m.commentaire }}</td>
            <td v-if="peutEcrire" class="text-no-wrap no-print">
              <template v-if="affectationModifiable(m)">
                <v-btn size="small" variant="text" @click="ajusterAffectation(m)">Ajuster</v-btn>
                <v-btn size="small" variant="text" color="error" @click="annulerAffectation(m)">Annuler</v-btn>
              </template>
            </td>
          </tr>
        </tbody>
      </v-table>
    </v-card>

    <!-- Acquisitions -->
    <v-card v-show="onglet === 'acquisitions'" class="classroom-card mb-4 bloc">
      <div class="pa-4 pb-2 d-flex align-center">
        <span class="bloc-titre">Acquisitions affectées au projet</span><v-spacer />
        <v-btn v-if="peutEcrire" size="small" variant="tonal" prepend-icon="mdi-link-variant-plus" class="no-print" @click="ouvrirAffectation">Affecter une acquisition</v-btn>
      </div>
      <v-table density="compact">
        <thead><tr><th>Référence</th><th>Bien</th><th>Compte</th><th>Acquis le</th><th class="text-end">Valeur (USD)</th><th v-if="peutEcrire" class="no-print" /></tr></thead>
        <tbody>
          <tr v-if="!detail.acquisitions.length"><td colspan="6" class="text-center text-medium-emphasis py-4">Aucune acquisition affectée.</td></tr>
          <tr v-for="a in detail.acquisitions" :key="a.id">
            <td>{{ a.reference }}</td><td>{{ a.libelle }}</td><td class="text-caption">{{ a.compte }}</td>
            <td>{{ fmtDate(a.dateAcquisition) }}</td><td class="text-end">{{ fmt(a.valeurUsd) }}</td>
            <td v-if="peutEcrire" class="no-print" />
          </tr>
        </tbody>
      </v-table>
    </v-card>

    <!-- Dépenses -->
    <v-card v-show="onglet === 'depenses'" class="classroom-card mb-4 bloc">
      <div class="pa-4 pb-2 bloc-titre">Notes de frais du projet</div>
      <v-table density="compact">
        <thead><tr><th>Note</th><th>Objet</th><th>Statut</th><th class="text-end">Montant (USD)</th></tr></thead>
        <tbody>
          <tr v-if="!detail.depenses.notes.length"><td colspan="4" class="text-center text-medium-emphasis py-4">Aucune note sur les comptes du projet.</td></tr>
          <tr v-for="n in detail.depenses.notes" :key="n.id">
            <td><NuxtLink :to="`/notes-frais/${n.id}`">{{ n.reference }}</NuxtLink></td><td>{{ n.objet }}</td>
            <td class="text-caption">{{ n.statut }}</td><td class="text-end">{{ fmt(n.montantUsd) }}</td>
          </tr>
        </tbody>
      </v-table>
    </v-card>

    <!-- Mouvement -->
    <v-dialog v-model="mv.ouvert" max-width="480">
      <v-card v-if="mv.article" rounded="xl">
        <v-card-title class="pt-4 px-5">{{ mv.type === 'SORTIE' ? 'Sortie' : mv.type === 'RETOUR' ? 'Retour au stock des projets' : 'Ajustement' }} — {{ mv.article.designation }}</v-card-title>
        <v-card-text class="px-5">
          <p class="text-body-2 mb-3">En stock : <strong>{{ fmtQ(mv.article.solde) }} {{ mv.article.unite || '' }}</strong></p>
          <v-alert v-if="mv.type === 'RETOUR'" type="info" variant="tonal" density="compact" class="mb-3">
            Le bien quitte ce projet (chantier fermé, surplus) et revient dans le stock des projets : son exécuté diminue d'autant,
            et le logisticien pourra l'affecter à un autre projet.
          </v-alert>
          <v-text-field v-model.number="mv.quantite" type="number" :label="mv.type === 'AJUSTEMENT' ? 'Quantité (+ ou −)' : 'Quantité *'" variant="outlined" density="comfortable" class="mb-3"
            :hint="mv.type === 'AJUSTEMENT' ? 'En plus : pris dans le stock commun des projets ; en moins : rendu au stock commun.' : undefined" persistent-hint />
          <v-select v-if="mv.type === 'TRANSFERT'" v-model="mv.projetCibleId" :items="autresProjets" item-value="id" :item-title="(p: Projet) => `${p.code} — ${p.nom}`" label="Projet qui reçoit *" variant="outlined" density="comfortable" class="mb-3" />
          <v-textarea v-model="mv.commentaire" label="Commentaire" rows="2" variant="outlined" density="comfortable" />
        </v-card-text>
        <v-card-actions class="px-5 pb-4">
          <v-spacer /><v-btn variant="text" @click="mv.ouvert = false">Annuler</v-btn>
          <v-btn color="primary" variant="flat" :loading="mv.enCours" :disabled="!mv.quantite || (mv.type === 'TRANSFERT' && !mv.projetCibleId)" @click="enregistrerMouvement">Enregistrer</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <!-- Affecter une acquisition -->
    <v-dialog v-model="acq.ouvert" max-width="560">
      <v-card rounded="xl">
        <v-card-title class="pt-4 px-5">Affecter une acquisition au projet</v-card-title>
        <v-card-text class="px-5">
          <v-autocomplete v-model="acq.choix" :items="acq.liste" item-value="id" :item-title="(a: Acquisition) => `${a.reference} — ${a.libelle} (${fmt(a.valeurUsd)} USD)`"
            label="Immobilisation sans projet" variant="outlined" density="comfortable" no-data-text="Aucune acquisition libre" />
        </v-card-text>
        <v-card-actions class="px-5 pb-4">
          <v-spacer /><v-btn variant="text" @click="acq.ouvert = false">Annuler</v-btn>
          <v-btn color="primary" variant="flat" :disabled="!acq.choix" :loading="acq.enCours" @click="affecterAcquisition(acq.choix!, id)">Affecter</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>
  </div>
  <v-skeleton-loader v-else-if="!erreur" type="heading, card, table" />
  <v-alert v-else type="error" variant="tonal">{{ erreur }}</v-alert>
</template>

<style scoped>
.kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 12px; }
.kpi { display: flex; flex-direction: column; padding: 12px 14px; border-radius: 14px; background: rgba(var(--v-theme-surface), .7); border: 1px solid rgba(var(--v-border-color), .12); }
.kpi span { font-size: 12px; opacity: .7; }
.kpi strong { font-size: 18px; }
.kpi small { font-size: 11px; opacity: .6; }
.kpi--negatif strong { color: rgb(var(--v-theme-error)); }
.bloc-titre { font-weight: 700; }
@media print {
  .bloc { display: none !important; }
  .bloc--imprime { display: block !important; }
}
</style>
