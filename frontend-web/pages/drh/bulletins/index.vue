<script setup lang="ts">
import { useExerciceStore } from '~/stores/exercice'
definePageMeta({ module: 'DRH_PAIE' })

interface Employe {
  id: number
  matricule: string
  nomComplet: string
  poste?: string | null
  affectation?: string | null
  salaireBaseUsd: number
  nombreEnfants: number
}

interface Bulletin {
  id: number
  employeId: number
  employeMatricule: string
  employeNomComplet: string
  mois: number
  annee: number
  salaireNet: number
  netFc: number
  dateImpression: string | null
  statut: 'BROUILLON' | 'VALIDE' | 'ANNULE'
  pieceReference: string | null
  pieceStatut: string | null
  /** Vrai dès la clôture de la période, avec ou sans pièce comptable (voir Paramètres de paie). */
  cloture: boolean
}

/** Écarts au droit congolais — consultatif, n'influence aucun montant. */
interface Conformite {
  avertissements: string[]
  smigMensuelUsd: number
  allocationFamilialeMinimumUsd: number
  plafondRetenuesUsd: number
  tauxHoraireUsd: number
  heureSup30Usd: number
  heureSup60Usd: number
  heureSup100Usd: number
}

interface Resultat {
  salaireBrut: number
  indemniteLogement: number
  indemniteTransport: number
  cnssOuvriere: number
  cnssPatronale: number
  onem: number
  inpp: number
  ipr: number
  salaireNet: number
  tauxChangeApplique: number
  netFc: number
  conformite: Conformite | null
  // Législation congolaise (16/11/2026) : bases, CNSS par branche, INPP selon l'effectif, personnes à charge.
  appointements?: number
  baseImposableInss?: number
  baseImposableIpr?: number
  allocationExoneree?: number
  cnssPatronalePension?: number
  cnssPatronalePf?: number
  cnssPatronaleRp?: number
  tauxInppApplique?: number
  effectif?: number | null
  personnesACharge?: number
}

/** Avance ouverte de l'agent (audit DRH du 15/11/2026, D-06) : solde de son compte d'avances non encore retenu. */
interface AvanceOuverte {
  compte: string | null
  solde: number
}

const MOIS = [
  'Janvier', 'Février', 'Mars', 'Avril', 'Mai', 'Juin',
  'Juillet', 'Août', 'Septembre', 'Octobre', 'Novembre', 'Décembre',
]

const api = useApi()
const dialogues = useDialogues()
const auth = useAuthStore()
const canWrite = computed(() => auth.hasAnyRole(['RESP_DRH']))

const aujourdhui = new Date()
// Ancien exercice choisi dans la barre du haut : son mois de décembre ; sinon le mois en cours.
const exerciceConsulte = useExerciceStore()
// Une notification (demande de clôture…) ouvre la page sur son mois : ?mois=12&annee=2026.
const route = useRoute()
const moisDemande = Number(route.query.mois) || 0
const anneeDemandee = Number(route.query.annee) || 0
const mois = ref(moisDemande >= 1 && moisDemande <= 12 ? moisDemande : exerciceConsulte.enConsultation ? 12 : aujourdhui.getMonth() + 1)
const annee = ref(anneeDemandee > 2000 ? anneeDemandee : exerciceConsulte.enConsultation ? exerciceConsulte.anneeChoisie : aujourdhui.getFullYear())

const loading = ref(false)
const saving = ref(false)
const clôturant = ref(false)
const comptabilisant = ref(false)
const exportEnCours = ref(false)
const erreur = ref('')
const succes = ref('')
const bulletins = ref<Bulletin[]>([])
const employes = ref<Employe[]>([])
const dialog = ref(false)
const resultat = ref<Resultat | null>(null)
const simulating = ref(false)
// L'IPR et le net en FC dependent du taux du jour (ConversionDeviseService,
// reutilise tel quel — voir plan DRH) : sans taux, calculerIpr renvoie 0 par
// securite plutot que de planter, ce qui sous-evaluerait silencieusement
// l'impot si on laissait creer un bulletin dans cet etat.
const tauxChange = ref(0)

const formVide = () => ({
  employeId: null as number | null,
  mois: mois.value,
  annee: annee.value,
  salaireBaseUsd: null as number | null,
  presencePct: 100,
  conge: 0, heuresSupplementaires: 0, allocationFamiliale: 0,
  primeDiplome: 0, primeAnciennete: 0, primeRendement: 0,
  avanceSalaire: 0, pret: 0,
  datePaiement: new Date().toISOString().slice(0, 10),
  dateImpression: '' as string,
})
const form = reactive(formVide())
// Poste/affectation viennent du dossier employe : simple rappel a la
// selection, pas un champ du bulletin (rien a saisir ni a enregistrer ici).
const employeSelectionne = computed(() => employes.value.find(e => e.id === form.employeId) ?? null)

async function charger() {
  loading.value = true
  erreur.value = ''
  try {
    // La liste des employés relève d'un autre module (DRH_PERSONNEL) et ne
    // sert qu'au formulaire de création : la demander en consultation seule
    // renvoyait un 403 à un utilisateur pourtant légitimement sur la page,
    // qui voyait « Accès refusé » sur un écran qu'il a le droit de lire.
    const [b, e, taux] = await Promise.all([
      api<Bulletin[]>('/drh/bulletins', { params: { mois: mois.value, annee: annee.value } }),
      !canWrite.value || employes.value.length
        ? Promise.resolve(employes.value)
        : api<Employe[]>('/drh/employes'),
      api<{ taux: number }>('/admin/taux-change').catch(() => ({ taux: 0 })),
    ])
    bulletins.value = b
    employes.value = e
    tauxChange.value = taux.taux || 0
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Impossible de charger les bulletins.')
  } finally {
    loading.value = false
  }
}
onMounted(charger)
watch([mois, annee], charger)

// ── Demande de clôture (18/12/2026) : le DRH demande au DFIN de clôturer le mois ; tant qu'elle est en attente,
// les bulletins du mois sont verrouillés. Le DFIN clôture ou rejette la demande en motivant. ──
interface DemandeCloture { mois: number, annee: number, statut: 'EN_ATTENTE' | 'REJETEE' | 'ACCEPTEE' | null,
  demandePar: string | null, demandeLe: string | null, motifRejet: string | null, traitePar: string | null, traiteLe: string | null }
const demande = ref<DemandeCloture | null>(null)
const demandeEnAttente = computed(() => demande.value?.statut === 'EN_ATTENTE')
// Le DRH ne crée ni ne modifie plus rien tant que la clôture est demandée.
const peutEditer = computed(() => canWrite.value && !demandeEnAttente.value)
const brouillons = computed(() => bulletins.value.filter(b => b.statut === 'BROUILLON').length)
const demandeEnCours = ref(false)
const rejet = reactive({ ouvert: false, motif: '', envoi: false })
const dateHeure = (iso: string | null) => iso ? new Date(iso).toLocaleString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' }) : ''
async function chargerDemande() {
  try {
    demande.value = await api<DemandeCloture>('/drh/bulletins/demande-cloture', { params: { mois: mois.value, annee: annee.value } })
  } catch {
    demande.value = null
  }
}
onMounted(chargerDemande)
watch([mois, annee], chargerDemande)
async function demanderCloture() {
  const confirme = await dialogues.confirmer({
    titre: `Demander la clôture de ${MOIS[mois.value - 1].toLowerCase()} ${annee.value} ?`,
    message: 'Le DFIN est notifié. Jusqu\'à sa décision, vous ne pourrez plus créer ni modifier de bulletin pour ce mois.',
    bouton: 'Demander la clôture',
  })
  if (!confirme) return
  demandeEnCours.value = true
  erreur.value = ''
  try {
    demande.value = await api<DemandeCloture>('/drh/bulletins/demande-cloture', { method: 'POST', params: { mois: mois.value, annee: annee.value } })
    succes.value = 'Clôture demandée : le DFIN est notifié.'
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'La demande de clôture n\'a pas été envoyée.')
  } finally {
    demandeEnCours.value = false
  }
}
async function rejeterDemande() {
  rejet.envoi = true
  erreur.value = ''
  try {
    demande.value = await api<DemandeCloture>('/drh/bulletins/demande-cloture/rejeter', { method: 'POST',
      params: { mois: mois.value, annee: annee.value }, body: { motif: rejet.motif.trim() } })
    rejet.ouvert = false
    succes.value = 'Demande de clôture rejetée : la DRH est notifiée et peut corriger les bulletins.'
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Le rejet n\'a pas été enregistré.')
    rejet.ouvert = false
  } finally {
    rejet.envoi = false
  }
}

const avanceOuverte = ref<AvanceOuverte | null>(null)

function onEmployeChange() {
  const emp = employes.value.find(e => e.id === form.employeId)
  if (emp) form.salaireBaseUsd = emp.salaireBaseUsd
  resultat.value = null
  chargerAvanceOuverte()
}

// Préremplit l'avance à retenir avec l'avance ouverte de l'agent (modifiable, à la baisse seulement : le serveur
// refuse une retenue supérieure).
async function chargerAvanceOuverte() {
  avanceOuverte.value = null
  const id = form.employeId
  if (!id) return
  try {
    const a = await api<AvanceOuverte>(`/drh/employes/${id}/avance-ouverte`)
    if (form.employeId !== id) return
    avanceOuverte.value = a
    form.avanceSalaire = Number(a.solde) || 0
  } catch {
    avanceOuverte.value = null
  }
}

const avanceDepassee = computed(() => avanceOuverte.value !== null
  && Number(form.avanceSalaire || 0) > Number(avanceOuverte.value.solde || 0))

function ouvrirAjout() {
  Object.assign(form, formVide())
  avanceOuverte.value = null
  resultat.value = null
  erreur.value = ''
  dialog.value = true
}

function corpsRequete() {
  return {
    employeId: form.employeId,
    mois: form.mois,
    annee: form.annee,
    salaireBaseUsd: form.salaireBaseUsd,
    presencePct: form.presencePct,
    conge: form.conge, heuresSupplementaires: form.heuresSupplementaires,
    allocationFamiliale: form.allocationFamiliale, primeDiplome: form.primeDiplome,
    primeAnciennete: form.primeAnciennete, primeRendement: form.primeRendement,
    avanceSalaire: form.avanceSalaire, pret: form.pret,
    datePaiement: form.datePaiement,
    dateImpression: form.dateImpression || null,
  }
}

async function simuler() {
  if (!form.employeId || form.salaireBaseUsd === null) {
    erreur.value = 'Sélectionnez un employé.'
    return
  }
  simulating.value = true
  erreur.value = ''
  try {
    resultat.value = await api<Resultat>('/drh/bulletins/simuler', { method: 'POST', body: corpsRequete() })
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Échec de la simulation.')
  } finally {
    simulating.value = false
  }
}

async function enregistrer() {
  if (!form.employeId || form.salaireBaseUsd === null) {
    erreur.value = 'Sélectionnez un employé.'
    return
  }
  if (avanceDepassee.value) {
    erreur.value = `L'avance à retenir dépasse l'avance ouverte de l'agent (${fmtUsd(avanceOuverte.value?.solde ?? 0)}).`
    return
  }
  if (!(tauxChange.value > 0)) {
    erreur.value = "Aucun taux de change n'est défini : l'IPR et le net en francs congolais seraient "
      + "calculés à zéro. Demandez à un administrateur d'enregistrer le taux du jour avant de créer ce bulletin."
    return
  }
  saving.value = true
  erreur.value = ''
  try {
    await api('/drh/bulletins', { method: 'POST', body: corpsRequete() })
    succes.value = 'Bulletin créé en brouillon.'
    dialog.value = false
    await charger()
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "Échec de l'enregistrement.")
  } finally {
    saving.value = false
  }
}

async function action(b: Bulletin, verbe: 'valider' | 'devalider' | 'annuler') {
  saving.value = true
  erreur.value = ''
  try {
    await api(`/drh/bulletins/${b.id}/${verbe}`, { method: 'POST' })
    await charger()
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "Échec de l'opération.")
  } finally {
    saving.value = false
  }
}

async function supprimer(b: Bulletin) {
  const confirme = await dialogues.confirmer({
    titre: `Supprimer le bulletin de ${b.employeNomComplet} ?`,
    message: [`Bulletin de ${MOIS[b.mois - 1]} ${b.annee}.`, 'Cette action est irréversible.'],
    bouton: 'Supprimer définitivement',
    nature: 'danger',
    icone: 'mdi-trash-can-outline',
  })
  if (!confirme) return
  saving.value = true
  erreur.value = ''
  try {
    await api(`/drh/bulletins/${b.id}`, { method: 'DELETE' })
    succes.value = 'Bulletin supprimé définitivement.'
    await charger()
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Échec de la suppression.')
  } finally {
    saving.value = false
  }
}

async function cloturer() {
  clôturant.value = true
  erreur.value = ''
  try {
    const res = await api<Bulletin[]>('/drh/bulletins/cloturer', { method: 'POST', params: { mois: mois.value, annee: annee.value } })
    // Mode de comptabilisation (Paramètres de paie) : la réponse dit si la pièce de paie a été écrite.
    succes.value = res.some(b => b.pieceReference)
      ? `${res.length} bulletin(s) clôturé(s) et paie constatée en comptabilité (journal de paie). La DRH peut créer la note de paie du mois.`
      : `${res.length} bulletin(s) clôturé(s), sans écriture (comptabilisation manuelle) : comptabilisez la paie du mois par le bouton « Comptabiliser la paie ». La DRH peut créer la note de paie du mois.`
    await charger()
    await chargerDemande()
    await reglement.value?.charger()
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Échec de la clôture.')
  } finally {
    clôturant.value = false
  }
}

/**
 * Mode de comptabilisation manuel (audit DRH du 15/11/2026, D-01) : le DFIN écrit la pièce de paie d'un mois
 * clôturé au journal PAIE.
 */
async function comptabiliser() {
  const confirme = await dialogues.confirmer({
    titre: `Comptabiliser la paie de ${MOIS[mois.value - 1]} ${annee.value} ?`,
    message: [
      `${aComptabiliser.value} bulletin(s) clôturé(s) seront constatés au journal PAIE, au dernier jour du mois :`
        + ' charges de personnel, IPR, CNSS, INPP, ONEM et net à payer au compte de chaque agent.',
      "La pièce ne s'annule ensuite qu'en rouvrant le mois.",
    ],
    bouton: 'Comptabiliser',
    nature: 'attention',
    icone: 'mdi-book-check-outline',
  })
  if (!confirme) return
  comptabilisant.value = true
  erreur.value = ''
  try {
    const res = await api<Bulletin[]>('/drh/bulletins/comptabiliser', { method: 'POST', params: { mois: mois.value, annee: annee.value } })
    succes.value = `Paie de ${MOIS[mois.value - 1]} ${annee.value} comptabilisée : ${res.length} bulletin(s), pièce ${res[0]?.pieceReference ?? ''}.`
    await charger()
    await reglement.value?.charger()
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Échec de la comptabilisation de la paie.')
  } finally {
    comptabilisant.value = false
  }
}

async function exporterExcel() {
  exportEnCours.value = true
  erreur.value = ''
  try {
    await telechargerFichier(api, `/drh/bulletins/export?mois=${mois.value}&annee=${annee.value}`,
      `DEBOURS_MBSC_${String(mois.value).padStart(2, '0')}-${annee.value}.xlsx`)
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Impossible de générer le classeur.')
  } finally {
    exportEnCours.value = false
  }
}

const statutMeta: Record<string, { label: string; bg: string; color: string }> = {
  BROUILLON: { label: 'Brouillon', bg: '#f3f4f6', color: '#6b7280' },
  VALIDE: { label: 'Validé', bg: '#dbeafe', color: '#1d4ed8' },
  ANNULE: { label: 'Annulé', bg: '#fee2e2', color: '#b91c1c' },
}

const fmtUsd = (v: number) => new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' }).format(v || 0)
const fmtFc = (v: number) => new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(v || 0) + ' FC'

const reglement = ref<{ charger: () => Promise<void> } | null>(null)

const validables = computed(() => bulletins.value.filter(b => b.statut === 'VALIDE' && !b.cloture).length)
// Mois clôturé (tous les bulletins validés) dont des bulletins n'ont pas encore de pièce : mode manuel.
const aComptabiliser = computed(() => {
  const valides = bulletins.value.filter(b => b.statut === 'VALIDE')
  if (!valides.length || valides.some(b => !b.cloture)) return 0
  return valides.filter(b => !b.pieceReference).length
})
</script>

<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">Bulletins de paie</h1>
        <p class="page-sub">Calcul du salaire net, cotisations et IPR — la clôture verrouille le mois, puis la note de paie et les notes fiscales règlent la paie et la comptabilisent (SYSCOHADA)</p>
      </div>
      <div class="d-flex ga-2">
        <v-btn color="success" variant="tonal" rounded="lg" prepend-icon="mdi-file-excel-outline"
          :loading="exportEnCours" :disabled="!bulletins.length" @click="exporterExcel">
          DEBOURS MBSC
        </v-btn>
        <!-- La DRH saisit et valide les bulletins ; le DFIN clôture le mois, ce qui constate la paie en comptabilité
             (audit SYSCOHADA du 10/11/2026, C-14). -->
        <v-btn v-if="auth.hasRole('DFIN')" color="primary" variant="tonal" rounded="lg" prepend-icon="mdi-lock-check-outline"
          :loading="clôturant" :disabled="validables === 0" @click="cloturer">
          Clôturer la période ({{ validables }})
        </v-btn>
        <v-btn v-if="auth.hasRole('DFIN') && aComptabiliser > 0" color="primary" variant="flat" rounded="lg"
          prepend-icon="mdi-book-check-outline" :loading="comptabilisant" @click="comptabiliser">
          Comptabiliser la paie
        </v-btn>
        <v-btn v-if="auth.hasRole('DFIN') && demandeEnAttente" color="error" variant="tonal" rounded="lg"
          prepend-icon="mdi-close-octagon-outline" @click="Object.assign(rejet, { ouvert: true, motif: '' })">
          Rejeter la demande
        </v-btn>
        <v-btn v-if="canWrite && !demandeEnAttente" color="primary" variant="tonal" rounded="lg" prepend-icon="mdi-send-check-outline"
          :loading="demandeEnCours" :disabled="validables === 0 || brouillons > 0"
          :title="brouillons > 0 ? 'Validez ou annulez d\'abord les bulletins en brouillon' : validables === 0 ? 'Aucun bulletin validé à clôturer' : ''"
          @click="demanderCloture">
          Demander la clôture au DFIN
        </v-btn>
        <v-btn v-if="peutEditer" color="success" variant="flat" rounded="lg" prepend-icon="mdi-plus" @click="ouvrirAjout">
          Nouveau bulletin
        </v-btn>
      </div>
    </div>

    <v-alert v-if="succes" type="success" variant="tonal" class="mb-4" closable @click:close="succes = ''">{{ succes }}</v-alert>
    <v-alert v-if="erreur && !dialog" type="error" variant="tonal" class="mb-4" closable @click:close="erreur = ''">{{ erreur }}</v-alert>
    <v-alert v-if="!loading && !(tauxChange > 0)" type="warning" variant="tonal" class="mb-4">
      Aucun taux de change n'est défini : l'IPR et le net en FC seraient calculés à zéro. Demandez à un
      administrateur d'enregistrer le taux du jour avant de créer un bulletin.
    </v-alert>

    <v-alert v-if="demandeEnAttente" type="info" variant="tonal" class="mb-4" icon="mdi-lock-clock">
      <strong>Clôture demandée au DFIN</strong><template v-if="demande?.demandePar"> par {{ demande.demandePar }}</template>
      le {{ dateHeure(demande?.demandeLe ?? null) }}.
      <template v-if="auth.hasRole('DFIN')">Clôturez la période, ou rejetez la demande en motivant pour que la DRH corrige les bulletins.</template>
      <template v-else>Les bulletins du mois sont verrouillés jusqu'à la décision du DFIN.</template>
    </v-alert>
    <v-alert v-else-if="demande?.statut === 'REJETEE'" type="warning" variant="tonal" class="mb-4">
      <strong>Clôture rejetée par le DFIN</strong><template v-if="demande.traitePar"> ({{ demande.traitePar }})</template>
      le {{ dateHeure(demande.traiteLe) }} : {{ demande.motifRejet }}
      <template v-if="canWrite"> Corrigez les bulletins, puis redemandez la clôture.</template>
    </v-alert>

    <div class="d-flex ga-3 mb-4">
      <v-select v-model="mois" :items="MOIS.map((m, i) => ({ title: m, value: i + 1 }))" label="Mois" variant="outlined"
        density="comfortable" rounded="lg" hide-details style="max-width: 200px" />
      <v-text-field v-model.number="annee" type="number" label="Année" variant="outlined" density="comfortable"
        rounded="lg" hide-details style="max-width: 140px" />
    </div>

    <DrhReglementPaie ref="reglement" :mois="mois" :annee="annee" :can-write="canWrite" @change="charger" />

    <v-card class="classroom-card">
      <v-data-table
        :headers="[
          { title: 'Matricule', key: 'employeMatricule' },
          { title: 'Employé', key: 'employeNomComplet' },
          { title: 'Salaire net (USD)', key: 'salaireNet', align: 'end' },
          { title: 'Salaire net (FC)', key: 'netFc', align: 'end' },
          { title: 'Statut', key: 'statut' },
          { title: 'Pièce', key: 'pieceReference' },
          { title: 'Actions', key: 'actions', sortable: false, align: 'end' },
        ]"
        :items="bulletins"
        :loading="loading"
        items-per-page="25"
      >
        <template #item.salaireNet="{ item }">{{ fmtUsd(item.salaireNet) }}</template>
        <template #item.netFc="{ item }">{{ fmtFc(item.netFc) }}</template>
        <template #item.statut="{ item }">
          <span class="chip-soft" :style="{ background: statutMeta[item.statut]?.bg, color: statutMeta[item.statut]?.color }">
            {{ statutMeta[item.statut]?.label ?? item.statut }}
          </span>
        </template>
        <template #item.pieceReference="{ item }">
          <span v-if="item.pieceReference">{{ item.pieceReference }}</span>
          <span v-else-if="item.cloture" class="text-medium-emphasis font-italic">Non comptabilisé</span>
          <span v-else>—</span>
        </template>
        <template #item.actions="{ item }">
          <v-btn size="small" variant="text" icon="mdi-eye-outline" title="Détail" :to="`/drh/bulletins/${item.id}`" />
          <template v-if="peutEditer && !item.cloture">
            <v-btn v-if="item.statut === 'BROUILLON'" size="small" variant="text" color="success"
              icon="mdi-check-circle-outline" title="Valider" @click="action(item, 'valider')" />
            <v-btn v-if="item.statut === 'VALIDE'" size="small" variant="text" icon="mdi-undo"
              title="Repasser en brouillon" @click="action(item, 'devalider')" />
            <v-btn v-if="item.statut !== 'ANNULE'" size="small" variant="text" color="error"
              icon="mdi-close-circle-outline" title="Annuler" @click="action(item, 'annuler')" />
          </template>
          <v-btn v-if="peutEditer && item.statut === 'ANNULE'" size="small" variant="text" color="error"
            icon="mdi-delete-forever-outline" title="Supprimer définitivement" @click="supprimer(item)" />
        </template>
        <template #no-data>
          <div class="pa-6 text-center text-medium-emphasis">Aucun bulletin pour cette période.</div>
        </template>
      </v-data-table>
    </v-card>

    <v-dialog v-model="dialog" max-width="820" scrollable>
      <v-card>
        <v-card-title>Nouveau bulletin de paie</v-card-title>
        <v-divider />
        <v-card-text>
          <v-alert v-if="erreur" type="error" variant="tonal" density="compact" class="mb-3">{{ erreur }}</v-alert>
          <v-row>
            <v-col cols="12" md="6">
              <v-autocomplete v-model="form.employeId" :items="employes.map(e => ({ title: `${e.matricule} — ${e.nomComplet}`, value: e.id }))"
                label="Employé *" variant="outlined" density="comfortable" clearable @update:model-value="onEmployeChange" />
              <p v-if="employeSelectionne && (employeSelectionne.poste || employeSelectionne.affectation)" class="text-caption text-medium-emphasis mt-1 mb-0">
                <template v-if="employeSelectionne.poste">{{ employeSelectionne.poste }}</template>
                <template v-if="employeSelectionne.poste && employeSelectionne.affectation"> · </template>
                <template v-if="employeSelectionne.affectation">{{ employeSelectionne.affectation }}</template>
              </p>
            </v-col>
            <v-col cols="12" md="4"><v-text-field v-model="form.datePaiement" type="date" label="Date de paiement" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="4">
              <v-text-field v-model="form.dateImpression" type="date" label="Date d'impression" variant="outlined" density="comfortable"
                hint="Laisser vide = date réelle du jour d'impression. À renseigner pour un bulletin reconstitué a posteriori." persistent-hint />
            </v-col>
            <v-col cols="12" md="4"><v-text-field v-model.number="form.presencePct" type="number" suffix="%" label="Présence *" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="4"><v-text-field v-model.number="form.salaireBaseUsd" type="number" label="Salaire de base (USD) *" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="4"><v-text-field v-model.number="form.conge" type="number" label="Congé" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="4"><v-text-field v-model.number="form.heuresSupplementaires" type="number" label="Heures supplémentaires" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="4">
              <v-text-field v-model.number="form.allocationFamiliale" type="number" label="Allocation familiale"
                variant="outlined" density="comfortable"
                :hint="resultat?.conformite && resultat.conformite.allocationFamilialeMinimumUsd > 0
                  ? `Minimum légal : ${fmtUsd(resultat.conformite.allocationFamilialeMinimumUsd)}`
                  : undefined"
                :persistent-hint="!!resultat?.conformite && resultat.conformite.allocationFamilialeMinimumUsd > 0" />
            </v-col>
            <v-col cols="12" md="4"><v-text-field v-model.number="form.primeDiplome" type="number" label="Prime diplôme" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="4"><v-text-field v-model.number="form.primeAnciennete" type="number" label="Prime ancienneté" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="4"><v-text-field v-model.number="form.primeRendement" type="number" label="Prime rendement" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="6">
              <v-text-field v-model.number="form.avanceSalaire" type="number" label="Avance sur salaire à déduire"
                variant="outlined" density="comfortable" min="0"
                :error-messages="avanceDepassee ? 'Supérieure à l\'avance ouverte de l\'agent' : undefined" />
              <p v-if="avanceOuverte" class="text-caption text-medium-emphasis mt-1 mb-0">
                <template v-if="avanceOuverte.compte">
                  Avance ouverte : <strong>{{ fmtUsd(avanceOuverte.solde) }}</strong> (compte {{ avanceOuverte.compte }}).
                  Seule une avance versée par une note de frais imputée à ce compte peut être retenue.
                </template>
                <template v-else>
                  Cet agent n'a pas encore de compte d'avances : enregistrez sa fiche pour en ouvrir un.
                </template>
              </p>
            </v-col>
            <v-col cols="12" md="6"><v-text-field v-model.number="form.pret" type="number" label="Prêt à déduire" variant="outlined" density="comfortable" /></v-col>
          </v-row>

          <v-btn variant="tonal" color="primary" prepend-icon="mdi-calculator-variant-outline" :loading="simulating" class="mb-3" @click="simuler">
            Simuler le calcul
          </v-btn>

          <v-card v-if="resultat" variant="tonal" color="teal" class="pa-4 mb-2">
            <v-row dense>
              <v-col cols="6" md="4"><span class="calc-label">Salaire brut</span><br><strong>{{ fmtUsd(resultat.salaireBrut) }}</strong></v-col>
              <v-col cols="6" md="4"><span class="calc-label">Indemnité logement</span><br><strong>{{ fmtUsd(resultat.indemniteLogement) }}</strong></v-col>
              <v-col cols="6" md="4"><span class="calc-label">Indemnité transport</span><br><strong>{{ fmtUsd(resultat.indemniteTransport) }}</strong></v-col>
              <v-col v-if="resultat.appointements != null" cols="6" md="4"><span class="calc-label">Appointements</span><br><strong>{{ fmtUsd(resultat.appointements) }}</strong></v-col>
              <v-col v-if="resultat.baseImposableInss != null" cols="6" md="4"><span class="calc-label">Base cotisable (CNSS, ONEM, INPP)</span><br><strong>{{ fmtUsd(resultat.baseImposableInss) }}</strong></v-col>
              <v-col v-if="resultat.baseImposableIpr != null" cols="6" md="4"><span class="calc-label">Base IPR</span><br><strong>{{ fmtUsd(resultat.baseImposableIpr) }}</strong></v-col>
              <v-col cols="6" md="4"><span class="calc-label">CNSS salariale</span><br><strong>{{ fmtUsd(resultat.cnssOuvriere) }}</strong></v-col>
              <v-col cols="6" md="4">
                <span class="calc-label">CNSS patronale</span><br><strong>{{ fmtUsd(resultat.cnssPatronale) }}</strong>
                <span v-if="resultat.cnssPatronalePension != null" class="calc-label d-block">
                  pensions {{ fmtUsd(resultat.cnssPatronalePension) }} · PF {{ fmtUsd(resultat.cnssPatronalePf ?? 0) }}
                  · RP {{ fmtUsd(resultat.cnssPatronaleRp ?? 0) }}
                </span>
              </v-col>
              <v-col cols="6" md="4"><span class="calc-label">ONEM</span><br><strong>{{ fmtUsd(resultat.onem) }}</strong></v-col>
              <v-col cols="6" md="4">
                <span class="calc-label">INPP</span><br><strong>{{ fmtUsd(resultat.inpp) }}</strong>
                <span v-if="resultat.tauxInppApplique != null" class="calc-label d-block">
                  taux {{ (Number(resultat.tauxInppApplique) * 100).toLocaleString('fr-FR') }} %<template v-if="resultat.effectif"> · {{ resultat.effectif }} employé(s)</template>
                </span>
              </v-col>
              <v-col cols="6" md="4">
                <span class="calc-label">IPR</span><br><strong>{{ fmtUsd(resultat.ipr) }}</strong>
                <span v-if="resultat.personnesACharge != null" class="calc-label d-block">
                  {{ resultat.personnesACharge }} personne(s) à charge
                </span>
              </v-col>
              <v-col cols="6" md="4"><span class="calc-label">Taux de change appliqué</span><br><strong>{{ resultat.tauxChangeApplique }}</strong></v-col>
              <v-col cols="12" md="6"><span class="calc-label">Salaire net (USD)</span><br><strong class="text-h6">{{ fmtUsd(resultat.salaireNet) }}</strong></v-col>
              <v-col cols="12" md="6"><span class="calc-label">Salaire net (FC)</span><br><strong class="text-h6">{{ fmtFc(resultat.netFc) }}</strong></v-col>
            </v-row>
          </v-card>

          <!-- Conformité RDC : purement consultatif, n'empêche jamais
               l'enregistrement et ne corrige aucun montant saisi. -->
          <template v-if="resultat?.conformite">
            <v-alert v-if="resultat.conformite.avertissements.length" type="warning" variant="tonal"
              rounded="lg" density="comfortable" class="mb-3">
              <div class="text-subtitle-2 mb-1">Écarts au droit du travail congolais</div>
              <ul class="conformite-liste">
                <li v-for="(a, i) in resultat.conformite.avertissements" :key="i">{{ a }}</li>
              </ul>
              <div class="text-caption mt-2">
                Signalement indicatif : vous pouvez enregistrer ce bulletin tel quel.
              </div>
            </v-alert>

            <v-card variant="tonal" class="pa-3 mb-2">
              <div class="text-caption font-weight-bold mb-2">Références légales (indicatif)</div>
              <v-row dense>
                <v-col cols="6" md="3"><span class="calc-label">SMIG mensuel</span><br>{{ fmtUsd(resultat.conformite.smigMensuelUsd) }}</v-col>
                <v-col cols="6" md="3"><span class="calc-label">Plafond retenues</span><br>{{ fmtUsd(resultat.conformite.plafondRetenuesUsd) }}</v-col>
                <v-col cols="6" md="3"><span class="calc-label">Alloc. familiale min.</span><br>{{ fmtUsd(resultat.conformite.allocationFamilialeMinimumUsd) }}</v-col>
                <v-col cols="6" md="3"><span class="calc-label">Taux horaire</span><br>{{ fmtUsd(resultat.conformite.tauxHoraireUsd) }}</v-col>
                <v-col cols="6" md="3"><span class="calc-label">Heure sup +30 %</span><br>{{ fmtUsd(resultat.conformite.heureSup30Usd) }}</v-col>
                <v-col cols="6" md="3"><span class="calc-label">Heure sup +60 %</span><br>{{ fmtUsd(resultat.conformite.heureSup60Usd) }}</v-col>
                <v-col cols="6" md="3"><span class="calc-label">Repos / férié +100 %</span><br>{{ fmtUsd(resultat.conformite.heureSup100Usd) }}</v-col>
              </v-row>
              <div class="text-caption text-medium-emphasis mt-2">
                Le montant des heures supplémentaires reste saisi manuellement : ces taux servent à le vérifier.
              </div>
            </v-card>
          </template>
        </v-card-text>
        <v-divider />
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" :disabled="saving" @click="dialog = false">Annuler</v-btn>
          <v-btn color="success" variant="flat" :loading="saving" @click="enregistrer">Enregistrer</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <!-- Le DFIN rejette la demande de clôture, avec un motif -->
    <v-dialog v-model="rejet.ouvert" max-width="520">
      <v-card rounded="xl">
        <v-card-title class="pt-5 px-6">Rejeter la demande de clôture</v-card-title>
        <v-card-text class="px-6">
          <p class="mb-3">La DRH est notifiée avec votre motif et peut de nouveau corriger les bulletins de {{ MOIS[mois - 1].toLowerCase() }} {{ annee }}.</p>
          <v-textarea v-model="rejet.motif" label="Motif du rejet *" rows="3" auto-grow variant="outlined" counter="500"
            :rules="[v => !!v?.trim() || 'Le motif est obligatoire']" />
        </v-card-text>
        <v-card-actions class="px-6 pb-5">
          <v-spacer />
          <v-btn variant="text" :disabled="rejet.envoi" @click="rejet.ouvert = false">Annuler</v-btn>
          <v-btn color="error" variant="flat" :loading="rejet.envoi" :disabled="!rejet.motif.trim()" @click="rejeterDemande">Rejeter</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>
  </div>
</template>

<style scoped>
.calc-label { font-size: 0.7rem; color: var(--ink-soft); text-transform: uppercase; letter-spacing: 0.4px; }
.conformite-liste { margin: 0; padding-left: 18px; font-size: 0.82rem; }
.conformite-liste li + li { margin-top: 4px; }
</style>
