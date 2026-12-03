<script setup lang="ts">
import { useDisplay } from 'vuetify'
import { estApplicationMobile } from '~/utils/applicationMobile'
import { Bar, Line, Doughnut } from 'vue-chartjs'
import { Chart as ChartJS } from 'chart.js'

definePageMeta({ module: 'BUDGET', roles: ['ADMIN', 'DFIN', 'DA', 'DG', 'COMPTABLE', 'CAISSIER'] })

const route = useRoute()
const api = useApi()
const auth = useAuthStore()
// Libellés des rôles choisis par l'administrateur (ex. « DA » affiché « DAF ») : textes, boutons et confirmations.
const rolesStore = useRolesStore()
const lDA = computed(() => rolesStore.libelle('DA'))
const lDFIN = computed(() => rolesStore.libelle('DFIN'))
const parametresStore = useParametresStore()
const id = computed(() => Number(route.params.id))

const budget = ref<any | null>(null)
const suivi = ref<any | null>(null)
const loading = ref(false)
const action = ref('')
const erreur = ref('')
const succes = ref('')

const { xs, smAndDown } = useDisplay()
useHead({ title: computed(() => (budget.value ? `Budget ${budget.value.reference} — ${budget.value.intitule}` : 'Budget')) })

// Circuit (26/11/2026) : le comptable ou le DFIN élabore et soumet, le DA approuve, le DFIN met en exécution et clôture.
const peutElaborer = computed(() => auth.hasAnyRole(['COMPTABLE', 'DFIN']))
const estDfin = computed(() => auth.hasRole('DFIN'))
const estDa = computed(() => auth.hasRole('DA'))
/** DG (30/11/2026) : reçoit en copie les budgets envoyés au DA, en lecture seule ; seul le DA approuve. */
const estDgLecture = computed(() => auth.hasRole('DG') && !auth.hasAnyRole(['DA', 'DFIN', 'COMPTABLE']))
/** Simulation (V175) : brouillon de travail d'un budget envoyé au DA, hors circuit. */
const estSimulation = computed(() => !!budget.value?.simulationDeId)
// Budget d'un projet (secondaire) : modifié depuis la liste des besoins du projet (Logistique → Projets).
const budgetProjet = computed(() => budget.value?.typeBudget === 'SECONDAIRE')
const simulable = computed(() => ['SOUMIS', 'A_VERIFIER_DFIN'].includes(budget.value?.statut) && !estSimulation.value)
// Application Android : les décisions du circuit seulement ; modifier, réviser, reprendre et supprimer se font sur le site.
const surSite = !estApplicationMobile()

// Révision (26/11/2026) : le budget qu'elle révise, pour montrer au DA ce qui a changé (comptes ajoutés, retirés, montants).
const budgetRevise = ref<any | null>(null)
/** Budget remplacé par sa révision : il ne contrôle plus rien, pas de suivi d'exécution (seulement ses lignes prévues). */
const remplace = computed(() => budget.value?.statut === 'REMPLACE')
/** Copies du budget à chaque soumission au DA (V165), de la première à la dernière. */
const soumissionsBudget = ref<any[]>([])

async function charger() {
  loading.value = true
  erreur.value = ''
  try {
    const [b, s] = await Promise.all([api<any>(`/budgets/${id.value}`), api<any>(`/budgets/${id.value}/suivi`)])
    budget.value = b
    suivi.value = s
    const [revise, copies] = await Promise.all([
      b.revisionDeId ? api<any>(`/budgets/${b.revisionDeId}`).catch(() => null) : null,
      api<any[]>(`/budgets/${id.value}/soumissions`).catch(() => []),
    ])
    budgetRevise.value = revise
    soumissionsBudget.value = copies
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Budget introuvable.')
  } finally {
    loading.value = false
  }
}
/**
 * Écart entre la révision et le budget révisé, ligne par ligne (compte + service) : ajoutée, retirée, montant modifié,
 * ou même montant réparti autrement sur les mois.
 */
interface Modification { cle: string, type: 'AJOUTEE' | 'RETIREE' | 'MODIFIEE' | 'VENTILATION', compteNumero: string,
  compteLibelle: string, serviceNom: string | null, avant: number, apres: number }
function comparer(lignesAvant: any[], lignesApres: any[]): Modification[] {
  const cle = (l: any) => `${l.compteNumero}|${l.serviceId ?? ''}`
  const avant = new Map<string, any>((lignesAvant || []).map((l: any) => [cle(l), l]))
  const apres = new Map<string, any>((lignesApres || []).map((l: any) => [cle(l), l]))
  const res: Modification[] = []
  const base = (l: any) => ({ compteNumero: l.compteNumero, compteLibelle: l.compteLibelle, serviceNom: l.serviceNom ?? null })
  for (const [k, l] of apres) {
    const a = avant.get(k)
    if (!a) res.push({ cle: k, type: 'AJOUTEE', ...base(l), avant: 0, apres: Number(l.montantPrevu) })
    else if (Number(a.montantPrevu) !== Number(l.montantPrevu)) res.push({ cle: k, type: 'MODIFIEE', ...base(l), avant: Number(a.montantPrevu), apres: Number(l.montantPrevu) })
    else if ((a.mensuel || []).some((v: any, i: number) => Number(v) !== Number(l.mensuel?.[i]))) res.push({ cle: k, type: 'VENTILATION', ...base(l), avant: Number(a.montantPrevu), apres: Number(l.montantPrevu) })
  }
  for (const [k, a] of avant) if (!apres.has(k)) res.push({ cle: k, type: 'RETIREE', ...base(a), avant: Number(a.montantPrevu), apres: 0 })
  return res.sort((x, y) => x.compteNumero.localeCompare(y.compteNumero))
}
const modifications = computed<Modification[]>(() =>
  budget.value && budgetRevise.value ? comparer(budgetRevise.value.lignes, budget.value.lignes) : [])
/**
 * Soumission de référence pour le DA : la précédente (budget soumis à nouveau après un rejet), ou la dernière si le
 * budget est revenu en brouillon (ce que le comptable ou le DFIN modifie depuis).
 */
const soumissionReference = computed(() => {
  const n = soumissionsBudget.value.length
  if (!budget.value || !n) return null
  if (budget.value.statut === 'BROUILLON') return soumissionsBudget.value[n - 1]
  return n >= 2 ? soumissionsBudget.value[n - 2] : null
})
/** Version envoyée qui porte ces modifications (soumise à nouveau, ou mise à jour depuis une simulation) : qui, quand. */
const soumissionModifiee = computed(() => {
  const n = soumissionsBudget.value.length
  if (!budget.value || n < 2 || budget.value.statut === 'BROUILLON') return null
  return soumissionsBudget.value[n - 1]
})
const modificationsSoumission = computed<Modification[]>(() =>
  soumissionReference.value ? comparer(soumissionReference.value.lignes, budget.value.lignes) : [])
const ecartSoumission = computed(() => modificationsSoumission.value.reduce((t, m) => t + m.apres - m.avant, 0))
const TYPES_MODIFICATION = {
  AJOUTEE: { libelle: 'Ajoutée', couleur: 'success', icone: 'mdi-plus-circle-outline' },
  RETIREE: { libelle: 'Retirée', couleur: 'error', icone: 'mdi-minus-circle-outline' },
  MODIFIEE: { libelle: 'Montant modifié', couleur: 'warning', icone: 'mdi-pencil-circle-outline' },
  VENTILATION: { libelle: 'Répartition mensuelle modifiée', couleur: 'info', icone: 'mdi-calendar-edit' },
} as const
const ecartTotal = computed(() => modifications.value.reduce((t, m) => t + m.apres - m.avant, 0))

// Chart.js ne se redimensionne pas de lui-même pour le papier : avant l'impression, chaque graphique est ramené
// à une demi-largeur de page A4 paysage (deux graphiques par rangée), puis rendu à sa taille d'écran après.
function graphiquesPourImpression() {
  for (const c of Object.values(ChartJS.instances)) c.resize(440, 165)
}
function graphiquesPourEcran() {
  for (const c of Object.values(ChartJS.instances)) c.resize()
}
onMounted(() => {
  if (route.query.misAJour) succes.value = `Budget mis à jour depuis la simulation : il reste à approuver par le ${lDA.value}, le DG en a reçu une copie.`
  charger()
  parametresStore.charger()
  document.documentElement.classList.add('print-paysage')
  window.addEventListener('beforeprint', graphiquesPourImpression)
  window.addEventListener('afterprint', graphiquesPourEcran)
})
onUnmounted(() => {
  document.documentElement.classList.remove('print-paysage')
  window.removeEventListener('beforeprint', graphiquesPourImpression)
  window.removeEventListener('afterprint', graphiquesPourEcran)
})

// ---------------------------------------------------------------------------------------------
// Circuit
// ---------------------------------------------------------------------------------------------
// Actions lourdes de conséquences : confirmation préalable.
const CONFIRMATIONS = computed<Record<string, { titre: string, texte: string, bouton: string, couleur: string }>>(() => ({
  soumettre: estDfin.value
    ? { titre: `Soumettre au ${lDA.value} ?`, texte: `Le budget part chez le ${lDA.value} pour approbation. Pour l’ajuster d’ici sa décision, ouvrez une simulation (brouillon de travail), puis mettez à jour le budget envoyé.`, bouton: 'Soumettre', couleur: 'blue' }
    : { titre: `Soumettre au ${lDFIN.value} ?`, texte: `Le ${lDFIN.value} le vérifie puis le transmet au ${lDA.value} pour approbation. Pour l’ajuster d’ici là, ouvrez une simulation (brouillon de travail), puis mettez à jour le budget envoyé.`, bouton: 'Soumettre', couleur: 'blue' },
  verifier: { titre: `Transmettre au ${lDA.value} ?`, texte: `Vous avez vérifié ce budget : il part chez le ${lDA.value} pour approbation.`, bouton: 'Transmettre au DA', couleur: 'orange' },
  demarrer: { titre: 'Mettre ce budget en exécution ?', texte: `Il contrôlera désormais les notes de frais de « ${budget.value?.libellePeriode || ''} » : toute dépense non budgétée ou en dépassement (y compris d’un service sur son enveloppe) sera signalée.`, bouton: 'Mettre en exécution', couleur: 'teal' },
  cloturer: { titre: 'Clôturer ce budget ?', texte: 'Il ne contrôlera plus les notes de frais et restera consultable.', bouton: 'Clôturer', couleur: 'brown' },
  'appliquer-simulation': {
    titre: `Mettre à jour ${budget.value?.simulationDeReference || 'le budget'} ?`,
    texte: `Les lignes, l’intitulé et l’observation de la simulation remplacent ceux du budget envoyé au ${lDA.value}. Il reste à approuver par le ${lDA.value} (le DG en reçoit une copie) ; la simulation est ensuite supprimée.`,
    bouton: 'Mettre à jour', couleur: 'deep-purple',
  },
}))
const actionAConfirmer = ref('')
function confirmerAction() {
  const chemin = actionAConfirmer.value
  actionAConfirmer.value = ''
  if (chemin) transition(chemin)
}

const dialogueMotif = ref<'' | 'rejeter' | 'approuver'>('')
const motif = ref('')

async function transition(chemin: string, corps: any = {}) {
  action.value = chemin
  erreur.value = ''
  succes.value = ''
  try {
    const b = await api<any>(`/budgets/${id.value}/${chemin}`, { method: 'POST', body: corps })
    if (chemin === 'reviser' || chemin === 'simulation') {
      await navigateTo(`/budgets/${b.id}/modifier`)
      return
    }
    if (chemin === 'appliquer-simulation') {
      await navigateTo(`/budgets/${b.id}?misAJour=1`)
      return
    }
    succes.value = {
      soumettre: estDfin.value ? `Budget soumis au ${lDA.value} pour approbation.` : `Budget soumis au ${lDFIN.value}, qui le vérifiera puis le transmettra au ${lDA.value}.`,
      verifier: `Budget vérifié : transmis au ${lDA.value} pour approbation.`,
      approuver: `Budget approuvé : le ${lDFIN.value} peut le mettre en exécution.`,
      rejeter: `Budget rejeté : le ${lDFIN.value} peut le reprendre et le corriger.`,
      reprendre: 'Budget repris en brouillon : il peut être modifié puis soumis à nouveau.',
      demarrer: `Budget en exécution : il contrôle désormais les notes de frais de « ${budget.value?.libellePeriode || ''} ».`,
      cloturer: 'Budget clôturé : il reste consultable.',
    }[chemin] || ''
    dialogueMotif.value = ''
    motif.value = ''
    await charger()
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Action impossible.')
  } finally {
    action.value = ''
  }
}

const confirmationSuppression = ref(false)
async function supprimer() {
  action.value = 'supprimer'
  try {
    await api(`/budgets/${id.value}`, { method: 'DELETE' })
    await navigateTo('/budgets')
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Suppression impossible.')
  } finally {
    action.value = ''
    confirmationSuppression.value = false
  }
}

const pdfEnCours = ref(false)
async function telechargerPdf() {
  pdfEnCours.value = true
  try {
    await telechargerFichier(api, `/budgets/${id.value}/pdf`, `budget-${budget.value?.reference || id.value}.pdf`)
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Le PDF n’a pas pu être généré.')
  } finally {
    pdfEnCours.value = false
  }
}
const imprimer = () => window.print()
const dateImpression = new Date().toLocaleDateString('fr-FR')
const fmtDate = (d?: string | null) => (d ? new Date(d).toLocaleDateString('fr-FR') : '—')

// ---------------------------------------------------------------------------------------------
// Période couverte
// ---------------------------------------------------------------------------------------------
const estAnnuel = computed(() => !budget.value?.duree || budget.value.duree === 'ANNUEL')
const moisDebut = computed(() => suivi.value?.moisDebut || budget.value?.moisDebut || 1)
const moisFin = computed(() => suivi.value?.moisFin || budget.value?.moisFin || 12)
const libellePeriodeBudget = computed(() => budget.value?.libellePeriode || `Exercice ${budget.value?.exercice}`)
const motDuree = computed(() => motPeriode(budget.value?.duree))
/** La période est terminée (lendemain de son dernier jour) : le budget peut être clôturé. */
const periodeTerminee = computed(() => !!budget.value && new Date() > new Date(budget.value.exercice, moisFin.value, 0, 23, 59, 59))
/** Mois de la période (indices 0-11), pour les graphiques. */
const moisPeriode = computed(() => Array.from({ length: moisFin.value - moisDebut.value + 1 }, (_, i) => moisDebut.value - 1 + i))

// ---------------------------------------------------------------------------------------------
// Indicateurs
// ---------------------------------------------------------------------------------------------
const section = (code: string) => suivi.value?.sections?.find((s: any) => s.code === code) || null
const somme = (l: any[] | undefined, k: string) => centimes((l || []).reduce((t: number, x: any) => t + Number(x[k] || 0), 0))
const horsBudgetCharges = computed(() => somme(suivi.value?.horsBudget?.filter((h: any) => h.section !== 'PRODUITS'), 'realiseAnnuel'))
const moisEcoules = computed(() => suivi.value?.moisEcoules ?? 0)

const indicateurs = computed(() => {
  const p = section('PRODUITS')
  const c = section('CHARGES')
  const i = section('INVESTISSEMENTS')
  const r = suivi.value?.resultat
  return [
    { titre: 'Produits', prevu: p?.prevuAnnuel, realise: p?.realiseAnnuel, taux: p?.tauxExecution, couleur: SECTIONS.PRODUITS.color, icone: 'mdi-trending-up' },
    { titre: 'Charges', prevu: c?.prevuAnnuel, realise: c?.realiseAnnuel, engage: c?.engageAnnuel, taux: c?.tauxExecution, couleur: SECTIONS.CHARGES.color, icone: 'mdi-trending-down' },
    { titre: 'Résultat', prevu: r?.prevuAnnuel, realise: r?.realiseAnnuel, couleur: '#7c3aed', icone: 'mdi-scale-balance' },
    { titre: 'Investissements', prevu: i?.prevuAnnuel, realise: i?.realiseAnnuel, engage: i?.engageAnnuel, taux: i?.tauxExecution, couleur: SECTIONS.INVESTISSEMENTS.color, icone: 'mdi-domain' },
  ]
})

// ---------------------------------------------------------------------------------------------
// Graphiques
// ---------------------------------------------------------------------------------------------
const sectionGraphique = ref('CHARGES')
const sectionsDisponibles = computed(() => (suivi.value?.sections || []).map((s: any) => ({ value: s.code, title: s.libelle })))
watch(sectionsDisponibles, (liste) => {
  if (liste.length && !liste.some((s: any) => s.value === sectionGraphique.value)) sectionGraphique.value = liste[0].value
})

const dataMensuel = computed(() => {
  const s = section(sectionGraphique.value)
  const garder = (m: any[]) => moisPeriode.value.map(i => Number(m?.[i] || 0))
  return {
    labels: moisPeriode.value.map(i => MOIS_COURTS[i]),
    datasets: [
      { label: 'Prévu', data: garder(s?.prevu || []), backgroundColor: 'rgba(148, 163, 184, 0.55)', borderRadius: 4 },
      { label: 'Réalisé', data: garder(s?.realise || []), backgroundColor: SECTIONS[sectionGraphique.value]?.color || '#2563eb', borderRadius: 4 },
      { label: 'Engagé', data: garder(s?.engage || []), backgroundColor: 'rgba(245, 158, 11, 0.75)', borderRadius: 4 },
    ],
  }
})

const dataCumul = computed(() => {
  const s = section(sectionGraphique.value)
  const cumuler = (m: any[]) => moisPeriode.value.map(i => cumul(m, i + 1))
  const realise = cumuler(s?.realise || [])
  return {
    labels: moisPeriode.value.map(i => MOIS_COURTS[i]),
    datasets: [
      { label: 'Prévu cumulé', data: cumuler(s?.prevu || []), borderColor: '#94a3b8', backgroundColor: 'rgba(148,163,184,0.15)', fill: true, tension: 0.25, pointRadius: 2 },
      // Le réalisé s'arrête au mois en cours : au-delà, rien n'est encore réalisé.
      { label: 'Réalisé cumulé', data: realise.map((v: number, k: number) => (moisPeriode.value[k] < Math.max(moisEcoules.value, 1) ? v : null)), borderColor: SECTIONS[sectionGraphique.value]?.color || '#2563eb', tension: 0.25, pointRadius: 3 },
    ],
  }
})

const PALETTE = ['#2563eb', '#16a34a', '#dc2626', '#f59e0b', '#7c3aed', '#0891b2', '#db2777', '#65a30d', '#ea580c', '#475569', '#0d9488', '#9333ea']
const dataNatures = computed(() => {
  const natures = (suivi.value?.natures || []).filter((n: any) => n.section === sectionGraphique.value && Number(n.prevuAnnuel) > 0)
  return {
    labels: natures.map((n: any) => `${n.code} ${n.libelle}`),
    datasets: [{ data: natures.map((n: any) => Number(n.prevuAnnuel)), backgroundColor: natures.map((_: any, i: number) => PALETTE[i % PALETTE.length]) }],
  }
})

/** Écarts à date (réalisé - prévu cumulés jusqu'au mois en cours), les plus importants en valeur absolue. */
const dataEcarts = computed(() => {
  const lignes = (suivi.value?.lignes || [])
    .filter((l: any) => l.section === sectionGraphique.value && Number(l.ecartADate) !== 0)
    .sort((a: any, b: any) => Math.abs(Number(b.ecartADate)) - Math.abs(Number(a.ecartADate)))
    .slice(0, 8)
  return {
    labels: lignes.map((l: any) => `${l.compteNumero} ${l.compteLibelle}`.slice(0, 38)),
    datasets: [{
      label: 'Écart à date (réalisé − prévu)',
      data: lignes.map((l: any) => Number(l.ecartADate)),
      backgroundColor: lignes.map((l: any) => (ecartFavorable(l.section, Number(l.ecartADate)) ? '#16a34a' : '#dc2626')),
      borderRadius: 4,
      maxBarThickness: 26,
    }],
  }
})

const optsBarres = { responsive: true, maintainAspectRatio: false, plugins: { legend: { position: 'bottom' as const } }, scales: { y: { ticks: { callback: (v: any) => fmtEntier(v) } } } }
const optsCourbe = { responsive: true, maintainAspectRatio: false, plugins: { legend: { position: 'bottom' as const } }, scales: { y: { ticks: { callback: (v: any) => fmtEntier(v) } } } }
const optsAnneau = { responsive: true, maintainAspectRatio: false, plugins: { legend: { position: 'right' as const, labels: { boxWidth: 12, font: { size: 11 } } } } }
const optsEcarts = { responsive: true, maintainAspectRatio: false, indexAxis: 'y' as const, plugins: { legend: { display: false } }, scales: { x: { ticks: { callback: (v: any) => fmtEntier(v) } } } }

// ---------------------------------------------------------------------------------------------
// Tableau détaillé
// ---------------------------------------------------------------------------------------------
const periode = ref<Periode>('TRIMESTRIEL')
onMounted(() => { if (window.innerWidth < 960) periode.value = 'ANNUEL' })
const vue = ref<'prevu' | 'realise' | 'ecart'>('prevu')
const VUES = [
  { value: 'prevu', title: 'Prévu' },
  { value: 'realise', title: 'Réalisé' },
  { value: 'ecart', title: 'Écart (réalisé − prévu)' },
]
// Budget annuel : découpage au choix (mois, trimestres, semestres, année). Budget d'une période plus courte : ses
// mois (aucune colonne de détail pour un seul mois, le total suffit).
const colonnes = computed(() => (estAnnuel.value ? colonnesPeriode(periode.value)
  : moisFin.value > moisDebut.value ? moisPeriode.value.map(i => MOIS_COURTS[i]) : []))
function decouper(m: any[]): number[] {
  if (estAnnuel.value) return regrouper(m, periode.value)
  return moisFin.value > moisDebut.value ? moisPeriode.value.map(i => centimes(Number(m?.[i] || 0))) : []
}

function serie(x: any): number[] {
  if (vue.value === 'prevu') return decouper(x.prevu)
  if (vue.value === 'realise') return decouper(x.realise)
  const p = decouper(x.prevu)
  return decouper(x.realise).map((v, i) => centimes(v - p[i]))
}

/**
 * Total général (03/12/2026) : résultat (produits − charges) moins les investissements, soit ce que le budget dégage
 * (positif) ou doit trouver comme financement (négatif). Mois par mois et sur la période.
 */
const totalGeneral = computed(() => {
  const r = suivi.value?.resultat
  if (!r) return null
  const inv = section('INVESTISSEMENTS')
  const moins = (a: any[] | undefined, b: any[] | undefined) =>
    (a || []).map((v: any, i: number) => centimes(Number(v || 0) - Number(b?.[i] || 0)))
  return {
    prevu: moins(r.prevu, inv?.prevu),
    realise: moins(r.realise, inv?.realise),
    prevuAnnuel: centimes(Number(r.prevuAnnuel || 0) - Number(inv?.prevuAnnuel || 0)),
    realiseAnnuel: centimes(Number(r.realiseAnnuel || 0) - Number(inv?.realiseAnnuel || 0)),
  }
})

/** Lignes du tableau : section, puis pour chaque nature ses lignes et son sous-total. */
const blocs = computed(() => {
  if (!suivi.value) return []
  return suivi.value.sections.map((s: any) => ({
    section: s,
    natures: suivi.value.natures
      .filter((n: any) => n.section === s.code)
      .map((n: any) => ({ nature: n, lignes: suivi.value.lignes.filter((l: any) => l.section === s.code && l.nature === n.code) })),
  }))
})

const disponible = (x: any) => centimes(Number(x.prevuAnnuel) - Number(x.realiseAnnuel) - Number(x.engageAnnuel || 0))

// ---------------------------------------------------------------------------------------------
// Services et dépassements
// ---------------------------------------------------------------------------------------------
const services = computed<any[]>(() => suivi.value?.services || [])
const serviceOuvert = ref<number | string | null>(null)
const cleService = (s: any) => s.serviceId ?? 'GENERAL'
function basculerService(s: any) {
  serviceOuvert.value = serviceOuvert.value === cleService(s) ? null : cleService(s)
}
const depassementsServices = computed<any[]>(() => (suivi.value?.depassements || []).filter((d: any) => d.niveau === 'SERVICE'))
const depassementsConsolides = computed<any[]>(() => (suivi.value?.depassements || []).filter((d: any) => d.niveau === 'CONSOLIDE'))
const montantDepassementConsolide = computed(() => somme(depassementsConsolides.value, 'montant'))
const servicesEnDepassement = computed(() => services.value.filter((s: any) => s.serviceId !== null && Number(s.depassement) > 0))
const nomEnveloppe = (d: any) => (d.niveau === 'CONSOLIDE' ? 'Budget consolidé' : d.serviceId === null ? 'Lignes générales' : d.serviceNom)
function allerAuxDepassements() {
  document.getElementById('bs-depassements')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}
const classeTaux = (section: string, t: unknown) => (t !== null && t !== undefined && Number(t) > 100 && section !== 'PRODUITS' ? 'bs-defavorable' : '')
const classeEcart = (section: string, v: number) => {
  const f = ecartFavorable(section, v)
  return f === null ? '' : f ? 'bs-favorable' : 'bs-defavorable'
}
</script>

<template>
  <div>
    <!-- En-tête imprimé -->
    <div class="etat-print-header print-entete">
      <div class="etat-print-header__brand print-entete__marque">
        <div class="etat-print-header__logo print-entete__logo" :class="{ 'etat-print-header__logo--image': parametresStore.parametres.logoUrl }">
          <img v-if="parametresStore.parametres.logoUrl" :src="parametresStore.parametres.logoUrl" alt="Logo">
          <v-icon v-else icon="mdi-finance" size="16" color="white" />
        </div>
        <div>
          <span class="etat-print-header__company print-entete__nom">{{ parametresStore.parametres.nom }}</span>
          <span class="etat-print-header__doc">Budget prévisionnel — {{ libellePeriodeBudget }}</span>
        </div>
      </div>
      <div class="etat-print-header__meta print-entete__meta">
        <span>Budget : <strong>{{ budget?.reference }} — {{ budget?.intitule }}</strong></span>
        <span>Statut : <strong>{{ statutBudget(budget?.statut).label }}</strong></span>
        <span>Montants : <strong>USD</strong> · réalisé au {{ fmtDate(suivi?.calculeLe) }}</span>
        <span>Imprimé le : {{ dateImpression }}</span>
      </div>
    </div>

    <v-alert v-if="erreur" type="error" variant="tonal" class="mb-4 no-print" closable @click:close="erreur = ''">{{ erreur }}</v-alert>
    <v-alert v-if="succes" type="success" variant="tonal" class="mb-4 no-print" closable @click:close="succes = ''">{{ succes }}</v-alert>
    <v-skeleton-loader v-if="loading && !budget" type="heading, card, card" />

    <template v-if="budget && suivi">
      <!-- Titre et actions -->
      <div class="page-head no-print">
        <div style="min-width: 0">
          <h1 class="page-title">{{ budget.intitule }}<v-chip v-if="budget.typeBudget === 'SECONDAIRE'" size="small" color="deep-purple" variant="tonal" prepend-icon="mdi-briefcase-outline" class="ml-2 align-middle">Budget secondaire</v-chip></h1>
          <p class="page-sub">
            {{ budget.reference }} · <v-icon icon="mdi-calendar-range" size="14" /> {{ libellePeriodeBudget }}<template v-if="!estAnnuel"> ({{ DUREES.find(d => d.value === budget.duree)?.title.split(' ')[0].toLowerCase() }})</template>
            <template v-if="budget.parService"> · budget par service</template>
            <span v-if="budget.numeroRevision"> · révision n° {{ budget.numeroRevision }} de
              <NuxtLink :to="`/budgets/${budget.revisionDeId}`">{{ budget.revisionDeReference }}</NuxtLink></span>
            <span v-if="budget.remplaceParId"> · remplacé par
              <NuxtLink :to="`/budgets/${budget.remplaceParId}`">{{ budget.remplaceParReference }}</NuxtLink></span>
          </p>
        </div>
        <div class="d-flex flex-wrap ga-2 justify-end">
          <v-chip :color="statutBudget(budget.statut).color" variant="tonal" :prepend-icon="statutBudget(budget.statut).icon">{{ statutBudget(budget.statut).label }}</v-chip>
          <v-btn variant="text" prepend-icon="mdi-arrow-left" to="/budgets">Budgets</v-btn>
        </div>
      </div>

      <!-- Budget d'un projet (27/11/2026, V169) : comment se lit son exécution -->
      <v-alert v-if="budget.typeBudget === 'SECONDAIRE'" type="info" variant="tonal" icon="mdi-briefcase-outline" class="mb-4 bs-projet-aide">
        <div class="font-weight-bold mb-1">Budget d’un projet : comment se lit son exécution</div>
        <ul>
          <li>Les comptes « Projet — … » ne sont liés à <strong>aucun projet</strong> : un compte créé pour un projet peut servir à d’autres.</li>
          <li>Une note de frais sur un compte prévu par ce budget s’y rattache <strong>automatiquement</strong> (aucun choix de budget à la saisie) ;
            le montant de la ligne = quantité × prix unitaire prévu ici.</li>
          <li>Une note payée n’entre pas dans le budget du projet : le bien est stocké automatiquement dans le <strong>stock des
            projets</strong> chez le logisticien, même si la note précise le projet.</li>
          <li><strong>Engagé</strong> : le bien est disponible dans le stock des projets, pas encore affecté (une note approuvée mais
            pas encore payée ne compte pas).</li>
          <li><strong>Exécuté</strong> (réalisé) : le logisticien a <strong>affecté</strong> le bien à ce projet. Un bien ne passe pas
            directement à un autre projet.</li>
          <li><strong>Retour</strong> (chantier fermé, surplus) : le bien revient dans le stock des projets ; l’exécuté de ce projet
            diminue de sa valeur et le bien redevient engagé, réaffectable à un autre projet.</li>
        </ul>
      </v-alert>

      <!-- Simulation d'un budget envoyé au DA (30/11/2026, V175) -->
      <v-alert v-if="estSimulation" type="info" color="deep-purple" variant="tonal" icon="mdi-flask-outline" class="mb-4 no-print" border="start">
        <div class="font-weight-bold mb-1">Simulation de <NuxtLink :to="`/budgets/${budget.simulationDeId}`">{{ budget.simulationDeReference }}</NuxtLink> — brouillon de travail, non soumis</div>
        Modifiez-la librement : le budget envoyé au {{ lDA }} ne change pas. Une fois au point, « Mettre à jour le budget envoyé au {{ lDA }} »
        remplace ses lignes ; il reste à approuver par le {{ lDA }}.
        <div v-if="!['SOUMIS', 'A_VERIFIER_DFIN'].includes(budget.simulationDeStatut)" class="mt-1 text-error">
          {{ budget.simulationDeReference }} n’attend plus d’approbation ({{ statutBudget(budget.simulationDeStatut).label.toLowerCase() }}) : cette simulation ne peut plus le mettre à jour, supprimez-la.
        </div>
      </v-alert>
      <v-alert v-if="estDgLecture && ['SOUMIS', 'A_VERIFIER_DFIN'].includes(budget.statut)" type="info" variant="tonal" density="compact" icon="mdi-eye-outline" class="mb-4 no-print">
        Copie pour information, en lecture seule : seul le {{ lDA }} approuve ce budget.
      </v-alert>

      <v-card class="classroom-card pa-3 mb-4 no-print bs-actions">
        <!-- Budget d'un projet (03/12/2026) : il se modifie depuis les besoins du projet, côté logistique, pas ici. -->
        <v-btn v-if="surSite && peutElaborer && budgetProjet && ['BROUILLON', 'SOUMIS', 'A_VERIFIER_DFIN'].includes(budget.statut)" color="primary" variant="tonal"
          prepend-icon="mdi-format-list-checks" to="/logistique/projets">Modifier les besoins du projet</v-btn>
        <v-btn v-if="surSite && peutElaborer && budget.statut === 'BROUILLON' && !budgetProjet" color="primary" variant="tonal" prepend-icon="mdi-pencil" :to="`/budgets/${id}/modifier`">Modifier</v-btn>
        <v-btn v-if="surSite && peutElaborer && simulable && !budgetProjet" color="deep-purple" variant="tonal" prepend-icon="mdi-flask-outline" :loading="action === 'simulation'" @click="transition('simulation')">Simuler une modification</v-btn>
        <v-btn v-if="surSite && peutElaborer && estSimulation && !budgetProjet" color="deep-purple" prepend-icon="mdi-file-sync-outline" :loading="action === 'appliquer-simulation'" @click="actionAConfirmer = 'appliquer-simulation'">Mettre à jour le budget envoyé au {{ lDA }}</v-btn>
        <v-btn v-if="peutElaborer && budget.statut === 'BROUILLON' && !estSimulation" color="blue" prepend-icon="mdi-send" :loading="action === 'soumettre'" @click="actionAConfirmer = 'soumettre'">Soumettre au {{ estDfin ? lDA : lDFIN }}</v-btn>
        <v-btn v-if="estDfin && budget.statut === 'A_VERIFIER_DFIN'" color="orange" prepend-icon="mdi-file-check-outline" :loading="action === 'verifier'" @click="actionAConfirmer = 'verifier'">Vérifier et transmettre au {{ lDA }}</v-btn>
        <v-btn v-if="estDfin && budget.statut === 'A_VERIFIER_DFIN'" color="error" variant="tonal" prepend-icon="mdi-close-octagon" @click="dialogueMotif = 'rejeter'">Rejeter</v-btn>
        <v-btn v-if="estDa && budget.statut === 'SOUMIS'" color="success" prepend-icon="mdi-check-decagram" @click="dialogueMotif = 'approuver'">Approuver</v-btn>
        <v-btn v-if="estDa && budget.statut === 'SOUMIS'" color="error" variant="tonal" prepend-icon="mdi-close-octagon" @click="dialogueMotif = 'rejeter'">Rejeter</v-btn>
        <v-btn v-if="surSite && peutElaborer && budget.statut === 'REJETE'" color="primary" variant="tonal" prepend-icon="mdi-undo" :loading="action === 'reprendre'" @click="transition('reprendre')">Reprendre en brouillon</v-btn>
        <v-btn v-if="estDfin && budget.statut === 'APPROUVE'" color="teal" prepend-icon="mdi-play" :loading="action === 'demarrer'" @click="actionAConfirmer = 'demarrer'">Mettre en exécution</v-btn>
        <v-btn v-if="surSite && peutElaborer && budget.statut === 'EN_EXECUTION'" color="indigo" variant="tonal" prepend-icon="mdi-file-replace-outline" :loading="action === 'reviser'" @click="transition('reviser')">Réviser</v-btn>
        <v-btn v-if="estDfin && budget.statut === 'EN_EXECUTION' && periodeTerminee" color="brown" variant="tonal" prepend-icon="mdi-archive" :loading="action === 'cloturer'" @click="actionAConfirmer = 'cloturer'">Clôturer</v-btn>
        <v-btn v-if="surSite && peutElaborer && (budget.statut === 'BROUILLON' || budget.statut === 'REJETE')" color="error" variant="text" prepend-icon="mdi-delete-outline" @click="confirmationSuppression = true">Supprimer</v-btn>
        <v-spacer />
        <v-btn variant="tonal" prepend-icon="mdi-printer" @click="imprimer">Imprimer</v-btn>
        <v-btn variant="tonal" color="red-darken-2" prepend-icon="mdi-file-pdf-box" :loading="pdfEnCours" @click="telechargerPdf">Enregistrer en PDF</v-btn>
      </v-card>

      <!-- Informations -->
      <v-card class="classroom-card pa-4 mb-4">
        <div class="bs-infos">
          <div><span>Élaboré par</span><strong>{{ budget.elaboreParNom || '—' }}</strong><small>le {{ fmtDate(budget.dateCreation) }}</small></div>
          <div><span>Soumis</span><strong>{{ fmtDate(budget.dateSoumission) }}</strong></div>
          <div><span>Approuvé par</span><strong>{{ budget.approuveParNom || '—' }}</strong><small v-if="budget.dateApprobation">le {{ fmtDate(budget.dateApprobation) }}</small></div>
          <div><span>En exécution depuis</span><strong>{{ fmtDate(budget.dateExecution) }}</strong></div>
          <div v-if="!remplace"><span>Réalisé calculé au</span><strong>{{ fmtDate(suivi.calculeLe) }}</strong><small>{{ moisEcoules }} mois écoulé(s) de l’exercice</small></div>
          <div><span>Période couverte</span><strong>{{ libellePeriodeBudget }}</strong><small>{{ MOIS_LONGS[moisDebut - 1] }}<template v-if="moisFin !== moisDebut"> à {{ MOIS_LONGS[moisFin - 1].toLowerCase() }}</template> {{ budget.exercice }}</small></div>
        </div>
        <p v-if="budget.observation" class="bs-observation"><v-icon icon="mdi-text" size="16" /> {{ budget.observation }}</p>
        <!-- Motif du dernier rejet (01/12/2026) : replié dans un accordéon, ouvert à la demande. -->
        <v-expansion-panels v-if="budget.motifRejet" class="mt-3 bs-rejet" variant="accordion">
          <v-expansion-panel elevation="0" rounded="lg">
            <v-expansion-panel-title class="bs-rejet__titre">
              <v-icon icon="mdi-close-octagon-outline" color="error" size="20" class="mr-2" />
              {{ budget.statut === 'REJETE' ? 'Motif du rejet' : 'Motif du dernier rejet' }}
            </v-expansion-panel-title>
            <v-expansion-panel-text class="bs-rejet__texte">{{ budget.motifRejet }}</v-expansion-panel-text>
          </v-expansion-panel>
        </v-expansion-panels>
        <v-alert v-for="(a, i) in (remplace ? [] : suivi.avertissements)" :key="i" type="warning" variant="tonal" density="compact" class="mt-2">{{ a }}</v-alert>
      </v-card>

      <!-- Budget remplacé : accès direct à la révision en vigueur -->
      <v-alert v-if="budget.statut === 'REMPLACE' && budget.remplaceParId" type="info" variant="tonal" class="mb-4 no-print"
        icon="mdi-swap-horizontal" border="start">
        Ce budget a été remplacé par sa révision <strong>{{ budget.remplaceParReference }}</strong>, qui contrôle désormais les dépenses.
        <template #append>
          <v-btn color="primary" variant="flat" size="small" append-icon="mdi-arrow-right" :to="`/budgets/${budget.remplaceParId}`">
            Voir {{ budget.remplaceParReference }}
          </v-btn>
        </template>
      </v-alert>

      <!-- Soumis à nouveau après un rejet : ce qui a changé depuis la soumission précédente -->
      <v-card v-if="soumissionReference" class="classroom-card mb-4 bs-modifs"
        :class="{ 'bs-modifs--a-valider': budget.statut === 'SOUMIS' || budget.statut === 'A_VERIFIER_DFIN' }">
        <div class="pa-4 pb-2 d-flex align-center flex-wrap ga-2">
          <v-icon icon="mdi-history" color="warning" />
          <span class="bs-titre">Modifications depuis la soumission n° {{ soumissionReference.numero }}</span>
          <span class="text-caption text-medium-emphasis">
            du {{ new Date(soumissionReference.soumisLe).toLocaleString('fr-FR', { dateStyle: 'short', timeStyle: 'short' }) }}
            <template v-if="soumissionReference.soumisPar"> par {{ soumissionReference.soumisPar }}</template>
          </span>
          <v-chip v-if="soumissionModifiee" size="small" variant="tonal" color="deep-purple" prepend-icon="mdi-account-edit-outline">
            Modifié par <strong class="ml-1">{{ soumissionModifiee.soumisPar || '—' }}</strong>
            <span class="ml-1">le {{ new Date(soumissionModifiee.soumisLe).toLocaleString('fr-FR', { dateStyle: 'short', timeStyle: 'short' }) }}</span>
          </v-chip>
          <v-spacer />
          <span v-if="modificationsSoumission.length" class="text-body-2">
            Écart total : <strong :class="ecartSoumission > 0 ? 'text-error' : ecartSoumission < 0 ? 'text-success' : ''">{{ ecartSoumission > 0 ? '+' : '' }}{{ fmtMontant(ecartSoumission) }} USD</strong>
          </span>
        </div>
        <p v-if="!modificationsSoumission.length" class="px-4 pb-4 mb-0 text-medium-emphasis">Aucune ligne modifiée depuis cette soumission.</p>
        <div v-else-if="xs" class="bs-cartes">
          <div v-for="m in modificationsSoumission" :key="m.cle" class="bs-mini" :class="`bs-modif bs-modif--${m.type.toLowerCase()}`">
            <div class="d-flex align-start ga-2">
              <div class="bs-mini__tete flex-grow-1"><span class="mono">{{ m.compteNumero }}</span> {{ m.compteLibelle }}</div>
              <v-chip size="x-small" :color="TYPES_MODIFICATION[m.type].couleur" variant="flat" :prepend-icon="TYPES_MODIFICATION[m.type].icone">{{ TYPES_MODIFICATION[m.type].libelle }}</v-chip>
            </div>
            <div class="bs-commentaire">{{ m.serviceNom || 'Ligne générale' }}</div>
            <div class="bs-mini__chiffres">
              <span>Avant <b :class="{ 'bs-barre': m.type === 'RETIREE' || m.type === 'MODIFIEE' }">{{ m.type === 'AJOUTEE' ? '—' : fmtMontant(m.avant) }}</b></span>
              <span>Après <b>{{ m.type === 'RETIREE' ? '—' : fmtMontant(m.apres) }}</b></span>
              <span v-if="m.apres !== m.avant">Écart <b :class="m.apres - m.avant > 0 ? 'text-error' : 'text-success'">{{ m.apres - m.avant > 0 ? '+' : '' }}{{ fmtMontant(m.apres - m.avant) }}</b></span>
            </div>
          </div>
        </div>
        <v-table v-else density="compact">
          <thead><tr><th>Changement</th><th>Compte</th><th>Libellé</th><th>Service</th><th class="text-end">Avant (USD)</th><th class="text-end">Après (USD)</th><th class="text-end">Écart</th></tr></thead>
          <tbody>
            <tr v-for="m in modificationsSoumission" :key="m.cle" :class="`bs-modif bs-modif--${m.type.toLowerCase()}`">
              <td><v-chip size="x-small" :color="TYPES_MODIFICATION[m.type].couleur" variant="flat" :prepend-icon="TYPES_MODIFICATION[m.type].icone">{{ TYPES_MODIFICATION[m.type].libelle }}</v-chip></td>
              <td class="mono text-no-wrap">{{ m.compteNumero }}</td>
              <td>{{ m.compteLibelle }}</td>
              <td class="text-caption">{{ m.serviceNom || 'Ligne générale' }}</td>
              <td class="text-end text-no-wrap" :class="{ 'bs-barre': m.type === 'RETIREE' || m.type === 'MODIFIEE' }">{{ m.type === 'AJOUTEE' ? '—' : fmtMontant(m.avant) }}</td>
              <td class="text-end text-no-wrap font-weight-bold">{{ m.type === 'RETIREE' ? '—' : fmtMontant(m.apres) }}</td>
              <td class="text-end text-no-wrap" :class="m.apres - m.avant > 0 ? 'text-error' : m.apres - m.avant < 0 ? 'text-success' : ''">
                {{ m.apres - m.avant > 0 ? '+' : '' }}{{ m.apres === m.avant ? '—' : fmtMontant(m.apres - m.avant) }}
              </td>
            </tr>
          </tbody>
        </v-table>
      </v-card>

      <!-- Révision : ce qui a changé par rapport au budget révisé -->
      <v-card v-if="budget.revisionDeId && budgetRevise" class="classroom-card mb-4 bs-modifs"
        :class="{ 'bs-modifs--a-valider': budget.statut === 'SOUMIS' || budget.statut === 'A_VERIFIER_DFIN' }">
        <div class="pa-4 pb-2 d-flex align-center flex-wrap ga-2">
          <v-icon icon="mdi-file-compare" color="warning" />
          <span class="bs-titre">Modifications par rapport à
            <NuxtLink :to="`/budgets/${budget.revisionDeId}`">{{ budget.revisionDeReference }}</NuxtLink></span>
          <v-spacer />
          <span v-if="modifications.length" class="text-body-2">
            Écart total : <strong :class="ecartTotal > 0 ? 'text-error' : ecartTotal < 0 ? 'text-success' : ''">{{ ecartTotal > 0 ? '+' : '' }}{{ fmtMontant(ecartTotal) }} USD</strong>
          </span>
        </div>
        <p v-if="!modifications.length" class="px-4 pb-4 mb-0 text-medium-emphasis">Aucune ligne modifiée : mêmes comptes, mêmes montants.</p>
        <div v-else-if="xs" class="bs-cartes">
          <div v-for="m in modifications" :key="m.cle" class="bs-mini" :class="`bs-modif bs-modif--${m.type.toLowerCase()}`">
            <div class="d-flex align-start ga-2">
              <div class="bs-mini__tete flex-grow-1"><span class="mono">{{ m.compteNumero }}</span> {{ m.compteLibelle }}</div>
              <v-chip size="x-small" :color="TYPES_MODIFICATION[m.type].couleur" variant="flat" :prepend-icon="TYPES_MODIFICATION[m.type].icone">{{ TYPES_MODIFICATION[m.type].libelle }}</v-chip>
            </div>
            <div class="bs-commentaire">{{ m.serviceNom || 'Ligne générale' }}</div>
            <div class="bs-mini__chiffres">
              <span>Avant <b :class="{ 'bs-barre': m.type === 'RETIREE' || m.type === 'MODIFIEE' }">{{ m.type === 'AJOUTEE' ? '—' : fmtMontant(m.avant) }}</b></span>
              <span>Après <b>{{ m.type === 'RETIREE' ? '—' : fmtMontant(m.apres) }}</b></span>
              <span v-if="m.apres !== m.avant">Écart <b :class="m.apres - m.avant > 0 ? 'text-error' : 'text-success'">{{ m.apres - m.avant > 0 ? '+' : '' }}{{ fmtMontant(m.apres - m.avant) }}</b></span>
            </div>
          </div>
        </div>
        <v-table v-else density="compact">
          <thead><tr><th>Changement</th><th>Compte</th><th>Libellé</th><th>Service</th><th class="text-end">Avant (USD)</th><th class="text-end">Après (USD)</th><th class="text-end">Écart</th></tr></thead>
          <tbody>
            <tr v-for="m in modifications" :key="m.cle" :class="`bs-modif bs-modif--${m.type.toLowerCase()}`">
              <td><v-chip size="x-small" :color="TYPES_MODIFICATION[m.type].couleur" variant="flat" :prepend-icon="TYPES_MODIFICATION[m.type].icone">{{ TYPES_MODIFICATION[m.type].libelle }}</v-chip></td>
              <td class="mono text-no-wrap">{{ m.compteNumero }}</td>
              <td>{{ m.compteLibelle }}</td>
              <td class="text-caption">{{ m.serviceNom || 'Ligne générale' }}</td>
              <td class="text-end text-no-wrap" :class="{ 'bs-barre': m.type === 'RETIREE' || m.type === 'MODIFIEE' }">{{ m.type === 'AJOUTEE' ? '—' : fmtMontant(m.avant) }}</td>
              <td class="text-end text-no-wrap font-weight-bold">{{ m.type === 'RETIREE' ? '—' : fmtMontant(m.apres) }}</td>
              <td class="text-end text-no-wrap" :class="m.apres - m.avant > 0 ? 'text-error' : m.apres - m.avant < 0 ? 'text-success' : ''">
                {{ m.apres - m.avant > 0 ? '+' : '' }}{{ m.apres === m.avant ? '—' : fmtMontant(m.apres - m.avant) }}
              </td>
            </tr>
          </tbody>
        </v-table>
      </v-card>

      <!-- Budget remplacé : ses lignes prévues seulement ; l'exécution se suit sur la révision. -->
      <v-card v-if="remplace" class="classroom-card mb-4">
        <div class="pa-4 pb-2 bs-titre">Lignes prévues</div>
        <p class="px-4 text-caption text-medium-emphasis mb-2">
          Budget remplacé : il ne contrôle plus les dépenses et n'a pas de suivi d'exécution. Le réalisé et l'engagé de la
          période se suivent sur sa révision<template v-if="budget.remplaceParReference">
          <NuxtLink :to="`/budgets/${budget.remplaceParId}`">{{ budget.remplaceParReference }}</NuxtLink></template>.
        </p>
        <v-table density="compact">
          <thead><tr><th>Compte</th><th>Libellé</th><th>Service</th><th class="text-end">Prévu (USD)</th></tr></thead>
          <tbody>
            <tr v-for="l in budget.lignes" :key="l.id">
              <td class="mono text-no-wrap">{{ l.compteNumero }}</td>
              <td>{{ l.compteLibelle }}</td>
              <td class="text-caption">{{ l.serviceNom || 'Ligne générale' }}</td>
              <td class="text-end text-no-wrap">{{ fmtMontant(l.montantPrevu) }}</td>
            </tr>
          </tbody>
          <tfoot>
            <tr class="font-weight-bold"><td colspan="3">Total prévu</td>
              <td class="text-end">{{ fmtMontant(budget.lignes.reduce((t: number, l: any) => t + Number(l.montantPrevu || 0), 0)) }}</td></tr>
          </tfoot>
        </v-table>
      </v-card>

      <template v-if="!remplace">
      <v-alert v-if="suivi.depassements?.length" type="error" variant="tonal" class="mb-4" icon="mdi-alert-octagon-outline" border="start">
        <div class="font-weight-bold mb-1">Dépassement budgétaire</div>
        <div v-if="montantDepassementConsolide > 0">
          Budget consolidé : {{ fmtMontant(montantDepassementConsolide) }} USD de dépassement sur {{ depassementsConsolides.length }}
          ligne{{ depassementsConsolides.length > 1 ? 's' : '' }} (réalisé + engagé au-delà du prévu de la période).
        </div>
        <div v-if="servicesEnDepassement.length">
          Service{{ servicesEnDepassement.length > 1 ? 's' : '' }} en dépassement :
          <template v-for="(sv, i) in servicesEnDepassement" :key="sv.serviceId">{{ i ? ', ' : '' }}<strong>{{ sv.nom }}</strong> ({{ sv.responsable }}, {{ fmtMontant(sv.depassement) }} USD)</template>.
        </div>
        <v-btn size="small" variant="text" color="error" class="mt-1 no-print" prepend-icon="mdi-arrow-down" @click="allerAuxDepassements">Voir le détail</v-btn>
      </v-alert>

      <!-- Indicateurs -->
      <div class="bs-kpis mb-4">
        <div v-for="k in indicateurs" :key="k.titre" class="bs-kpi" :style="{ borderTopColor: k.couleur }">
          <div class="bs-kpi__tete"><v-icon :icon="k.icone" size="18" :color="k.couleur" /> {{ k.titre }}</div>
          <div class="bs-kpi__ligne"><span>Prévu</span><strong>{{ fmtEntier(k.prevu) }}</strong></div>
          <div class="bs-kpi__ligne"><span>Réalisé</span><strong>{{ fmtEntier(k.realise) }}</strong></div>
          <div v-if="k.engage !== undefined" class="bs-kpi__ligne"><span>Engagé</span><strong>{{ fmtEntier(k.engage) }}</strong></div>
          <div v-if="k.taux !== undefined" class="bs-kpi__ligne"><span>Exécution</span><strong :class="Number(k.taux || 0) > 100 && k.titre !== 'Produits' ? 'bs-defavorable' : ''">{{ fmtTaux(k.taux) }}</strong></div>
          <v-progress-linear v-if="k.taux !== undefined" :model-value="Math.min(100, Number(k.taux || 0))" :color="Number(k.taux || 0) > 100 ? 'error' : 'primary'" height="6" rounded class="mt-2" />
        </div>
        <div class="bs-kpi" style="border-top-color: #f59e0b">
          <div class="bs-kpi__tete"><v-icon icon="mdi-alert-octagon-outline" size="18" color="#f59e0b" /> Hors budget</div>
          <div class="bs-kpi__ligne"><span>Dépenses non budgétées</span><strong>{{ fmtEntier(horsBudgetCharges) }}</strong></div>
          <div class="bs-kpi__ligne"><span>Notes justifiées hors budget</span><strong>{{ suivi.notesHorsBudget.filter((n: any) => !n.regulariseePar).length }}</strong></div>
        </div>
      </div>

      <!-- Exécution par service -->
      <v-card v-if="services.length" class="classroom-card mb-4">
        <div class="pa-4 pb-2 d-flex align-center flex-wrap ga-2">
          <span class="bs-titre"><v-icon icon="mdi-account-group-outline" size="18" class="mr-1" />Exécution par service (dépenses, USD)</span>
          <span class="text-caption text-medium-emphasis">Enveloppe de chaque service sur « {{ libellePeriodeBudget }} » ; cliquez sur un service pour ses lignes et ses notes de frais.</span>
        </div>
        <div v-if="xs" class="bs-cartes">
          <div v-for="sv in services" :key="cleService(sv)" class="bs-carte"
            :class="{ 'bs-carte--alerte': Number(sv.depassement) > 0, 'bs-carte--total': sv.serviceId === null }">
            <button type="button" class="bs-carte__bouton" :aria-expanded="serviceOuvert === cleService(sv)" @click="basculerService(sv)">
              <div class="bs-carte__tete d-flex align-center ga-1">
                <span class="flex-grow-1">{{ sv.nom }}<v-chip v-if="!sv.actif" size="x-small" variant="tonal" class="ml-1">désactivé</v-chip></span>
                <v-icon :icon="serviceOuvert === cleService(sv) ? 'mdi-chevron-up' : 'mdi-chevron-down'" size="18" />
              </div>
              <div v-if="sv.responsable" class="bs-commentaire">{{ sv.responsable }}</div>
              <v-progress-linear class="mt-2" :model-value="Math.min(100, Number(sv.tauxExecution || 0))" :color="Number(sv.tauxExecution || 0) > 100 ? 'error' : 'primary'" height="6" rounded />
              <dl class="bs-carte__grille">
                <div><dt>Prévu</dt><dd>{{ fmtMontant(sv.prevu) }}</dd></div>
                <div><dt>Réalisé</dt><dd>{{ fmtMontant(sv.realise) }}</dd></div>
                <div><dt>Engagé</dt><dd>{{ fmtMontant(sv.engage) }}</dd></div>
                <div><dt>Disponible</dt><dd :class="Number(sv.disponible) < 0 ? 'bs-defavorable' : ''">{{ fmtMontant(sv.disponible) }}</dd></div>
                <div><dt>Exécution</dt><dd :class="Number(sv.tauxExecution || 0) > 100 ? 'bs-defavorable' : ''">{{ fmtTaux(sv.tauxExecution) }}</dd></div>
                <div v-if="Number(sv.nonBudgete) > 0"><dt>Non budgété</dt><dd class="bs-defavorable">{{ fmtMontant(sv.nonBudgete) }}</dd></div>
                <div v-if="Number(sv.depassement) > 0"><dt>Dépassement</dt><dd class="bs-defavorable">{{ fmtMontant(sv.depassement) }}</dd></div>
              </dl>
            </button>
            <div v-if="serviceOuvert === cleService(sv)" class="bs-carte__detail">
              <p v-if="!sv.lignes.length" class="text-caption mb-0">Aucune ligne de budget pour ce service.</p>
              <div v-for="l in sv.lignes" :key="l.id" class="bs-mini" :class="{ 'bs-mini--alerte': Number(l.depassement) > 0 }">
                <div class="bs-mini__tete"><span class="mono">{{ l.compteNumero }}</span> {{ l.compteLibelle }}</div>
                <div class="bs-mini__chiffres">
                  <span>Prévu <b>{{ fmtMontant(l.prevuAnnuel) }}</b></span><span>Réalisé <b>{{ fmtMontant(l.realiseAnnuel) }}</b></span>
                  <span>Dispo. <b :class="Number(l.disponibleAnnuel) < 0 && l.section !== 'PRODUITS' ? 'bs-defavorable' : ''">{{ fmtMontant(l.disponibleAnnuel) }}</b></span>
                </div>
              </div>
              <template v-if="sv.horsBudget.length">
                <div class="bs-sous-titre text-error mt-2">Non budgété</div>
                <div v-for="h in sv.horsBudget" :key="h.compteNumero" class="bs-mini">
                  <div class="bs-mini__tete"><span class="mono">{{ h.compteNumero }}</span> {{ h.compteLibelle }}</div>
                  <div class="bs-mini__chiffres"><span>Réalisé <b>{{ fmtMontant(h.realiseAnnuel) }}</b></span><span>Engagé <b>{{ fmtMontant(h.engageAnnuel) }}</b></span></div>
                </div>
              </template>
              <template v-if="sv.notes.length">
                <div class="bs-sous-titre mt-2">Notes de frais ({{ sv.notes.length }})</div>
                <NuxtLink v-for="n in sv.notes" :key="n.id" :to="`/notes-frais/${n.id}`" class="bs-mini bs-mini--lien">
                  <div class="bs-mini__tete d-flex ga-2"><span class="flex-grow-1">{{ n.reference }}</span><b>{{ fmtMontant(n.montant) }} {{ n.devise }}</b></div>
                  <div class="bs-commentaire">{{ n.objet }}</div>
                  <div class="d-flex flex-wrap ga-1 mt-1">
                    <v-chip size="x-small" variant="tonal">{{ statutNoteMeta(n.statut).label }}</v-chip>
                    <v-chip v-if="n.statutBudget" size="x-small" :color="statutControle(n.statutBudget).color" variant="tonal">{{ statutControle(n.statutBudget).label }}</v-chip>
                  </div>
                </NuxtLink>
              </template>
            </div>
          </div>
        </div>
        <div v-else class="bs-table-wrap">
          <table class="bs-table bs-services">
            <thead>
              <tr>
                <th>Service</th>
                <th>Responsable</th>
                <th class="num">Prévu</th>
                <th class="num">Réalisé</th>
                <th class="num">Engagé</th>
                <th class="num">Disponible</th>
                <th class="num">Exécution</th>
                <th class="num">Non budgété</th>
                <th class="num">Dépassement</th>
                <th class="no-print" />
              </tr>
            </thead>
            <tbody>
              <template v-for="sv in services" :key="cleService(sv)">
                <tr class="bs-service-ligne" :class="{ 'bs-ligne-depassement': Number(sv.depassement) > 0, 'bs-sous-total': sv.serviceId === null }"
                  tabindex="0" role="button" :aria-expanded="serviceOuvert === cleService(sv)" @click="basculerService(sv)" @keydown.enter="basculerService(sv)">
                  <td><strong>{{ sv.nom }}</strong><v-chip v-if="!sv.actif" size="x-small" variant="tonal" class="ml-1">désactivé</v-chip></td>
                  <td>{{ sv.responsable || '—' }}</td>
                  <td class="num">{{ fmtMontant(sv.prevu) }}</td>
                  <td class="num">{{ fmtMontant(sv.realise) }}</td>
                  <td class="num">{{ fmtMontant(sv.engage) }}</td>
                  <td class="num" :class="Number(sv.disponible) < 0 ? 'bs-defavorable' : ''">{{ fmtMontant(sv.disponible) }}</td>
                  <td class="num">
                    <div class="bs-jauge"><v-progress-linear :model-value="Math.min(100, Number(sv.tauxExecution || 0))" :color="Number(sv.tauxExecution || 0) > 100 ? 'error' : 'primary'" height="6" rounded /></div>
                    <span :class="Number(sv.tauxExecution || 0) > 100 ? 'bs-defavorable' : ''">{{ fmtTaux(sv.tauxExecution) }}</span>
                  </td>
                  <td class="num" :class="Number(sv.nonBudgete) > 0 ? 'bs-defavorable' : ''">{{ fmtMontant(sv.nonBudgete) }}</td>
                  <td class="num" :class="Number(sv.depassement) > 0 ? 'bs-defavorable' : ''">
                    <template v-if="Number(sv.depassement) > 0"><v-icon icon="mdi-alert-octagon" size="14" color="error" /> {{ fmtMontant(sv.depassement) }}</template>
                    <template v-else>—</template>
                  </td>
                  <td class="no-print"><v-icon :icon="serviceOuvert === cleService(sv) ? 'mdi-chevron-up' : 'mdi-chevron-down'" size="18" /></td>
                </tr>
                <tr v-if="serviceOuvert === cleService(sv)" class="bs-service-detail">
                  <td colspan="10">
                    <p v-if="!sv.lignes.length" class="text-caption mb-2">
                      Aucune ligne de budget pour ce service : ses dépenses s’imputent sur les lignes générales, ou sont « non budgétées ».
                    </p>
                    <table v-else class="bs-table bs-table--interne">
                      <thead>
                        <tr><th>Compte</th><th>Libellé</th><th class="num">Prévu</th><th class="num">Réalisé</th><th class="num">Engagé</th><th class="num">Disponible</th><th class="num">Taux</th><th class="num">Dépassement</th></tr>
                      </thead>
                      <tbody>
                        <tr v-for="l in sv.lignes" :key="l.id" :class="{ 'bs-ligne-depassement': Number(l.depassement) > 0 }">
                          <td class="mono">{{ l.compteNumero }}</td>
                          <td>{{ l.compteLibelle }}<div v-if="l.commentaire" class="bs-commentaire">{{ l.commentaire }}</div></td>
                          <td class="num">{{ fmtMontant(l.prevuAnnuel) }}</td>
                          <td class="num">{{ fmtMontant(l.realiseAnnuel) }}</td>
                          <td class="num">{{ fmtMontant(l.engageAnnuel) }}</td>
                          <td class="num" :class="Number(l.disponibleAnnuel) < 0 && l.section !== 'PRODUITS' ? 'bs-defavorable' : ''">{{ fmtMontant(l.disponibleAnnuel) }}</td>
                          <td class="num" :class="classeTaux(l.section, l.tauxExecution)">{{ fmtTaux(l.tauxExecution) }}</td>
                          <td class="num" :class="Number(l.depassement) > 0 ? 'bs-defavorable' : ''">{{ Number(l.depassement) > 0 ? fmtMontant(l.depassement) : '—' }}</td>
                        </tr>
                      </tbody>
                    </table>
                    <div v-if="sv.horsBudget.length" class="mt-3">
                      <div class="bs-sous-titre text-error"><v-icon icon="mdi-alert-outline" size="15" /> Dépenses non budgétées pour ce service</div>
                      <table class="bs-table bs-table--interne">
                        <thead><tr><th>Compte</th><th>Libellé</th><th class="num">Réalisé</th><th class="num">Engagé</th></tr></thead>
                        <tbody>
                          <tr v-for="h in sv.horsBudget" :key="h.compteNumero">
                            <td class="mono">{{ h.compteNumero }}</td>
                            <td>{{ h.compteLibelle }}</td>
                            <td class="num">{{ fmtMontant(h.realiseAnnuel) }}</td>
                            <td class="num">{{ fmtMontant(h.engageAnnuel) }}</td>
                          </tr>
                        </tbody>
                      </table>
                    </div>
                    <p v-if="Number(sv.imputeGeneral) > 0" class="text-caption mt-2 mb-0">
                      <v-icon icon="mdi-information-outline" size="14" /> {{ fmtMontant(sv.imputeGeneral) }} USD de dépenses du service sont imputés sur les lignes
                      générales (le service n’a pas de ligne pour ces comptes) : ils ne comptent pas dans son enveloppe.
                    </p>
                    <div v-if="sv.notes.length" class="mt-3">
                      <div class="bs-sous-titre">Notes de frais du service sur la période ({{ sv.notes.length }})</div>
                      <table class="bs-table bs-table--interne">
                        <thead><tr><th>Note</th><th>Objet</th><th class="num">Montant</th><th>Statut</th><th>Contrôle</th></tr></thead>
                        <tbody>
                          <tr v-for="n in sv.notes" :key="n.id">
                            <td class="text-no-wrap"><NuxtLink :to="`/notes-frais/${n.id}`" @click.stop>{{ n.reference }}</NuxtLink></td>
                            <td>{{ n.objet }}</td>
                            <td class="num">{{ fmtMontant(n.montant) }} {{ n.devise }}</td>
                            <td class="text-caption">{{ statutNoteMeta(n.statut).label }}</td>
                            <td>
                              <v-chip v-if="n.statutBudget" size="x-small" :color="statutControle(n.statutBudget).color" variant="tonal">{{ statutControle(n.statutBudget).label }}</v-chip>
                              <span v-else class="text-caption text-medium-emphasis">—</span>
                            </td>
                          </tr>
                        </tbody>
                      </table>
                    </div>
                  </td>
                </tr>
              </template>
            </tbody>
          </table>
        </div>
        <p class="bs-legende">
          Le réalisé et l’engagé d’un service proviennent de ses notes de frais (payées : grand livre ; approuvées non payées : engagé).
          Une dépense d’un service sur un compte qu’il n’a pas budgété s’impute sur la ligne générale du compte si elle existe, sinon elle
          est « non budgétée ». Dépassement = dépassements de ses lignes (réalisé + engagé au-delà du prévu) + dépenses non budgétées.
        </p>
      </v-card>

      <!-- Dépassements -->
      <v-card v-if="suivi.depassements?.length" id="bs-depassements" class="classroom-card mb-4 bs-carte-depassements">
        <div class="pa-4 pb-2 bs-titre text-error"><v-icon icon="mdi-alert-octagon-outline" size="18" class="mr-1" />Dépassements budgétaires de la période</div>
        <div v-if="xs" class="bs-cartes">
          <div v-for="(d, i) in [...depassementsServices, ...depassementsConsolides]" :key="`m-${i}`" class="bs-carte bs-carte--alerte">
            <div class="bs-carte__tete d-flex ga-2 align-start">
              <span class="flex-grow-1"><span class="mono">{{ d.compteNumero }}</span> {{ d.compteLibelle }}</span>
              <v-chip size="x-small" :color="d.nature === 'NON_BUDGETE' ? 'warning' : 'error'" variant="tonal">{{ d.nature === 'NON_BUDGETE' ? 'Non budgété' : 'Dépassement' }}</v-chip>
            </div>
            <div class="bs-commentaire">{{ i < depassementsServices.length ? nomEnveloppe(d) : 'Budget consolidé' }}</div>
            <dl class="bs-carte__grille">
              <div><dt>Prévu</dt><dd>{{ fmtMontant(d.prevu) }}</dd></div>
              <div><dt>Réalisé</dt><dd>{{ fmtMontant(d.realise) }}</dd></div>
              <div><dt>Engagé</dt><dd>{{ fmtMontant(d.engage) }}</dd></div>
              <div><dt>Dépassement</dt><dd class="bs-defavorable">{{ fmtMontant(d.montant) }}</dd></div>
            </dl>
          </div>
        </div>
        <div v-else class="bs-table-wrap">
          <table class="bs-table">
            <thead>
              <tr><th>Enveloppe</th><th>Compte</th><th>Libellé</th><th>Nature</th><th class="num">Prévu</th><th class="num">Réalisé</th><th class="num">Engagé</th><th class="num">Dépassement</th></tr>
            </thead>
            <tbody>
              <tr v-if="depassementsServices.length" class="bs-section-ligne"><td colspan="8" style="border-left-color: #dc2626">Enveloppes des services</td></tr>
              <tr v-for="(d, i) in depassementsServices" :key="`s-${i}`">
                <td><strong>{{ nomEnveloppe(d) }}</strong><div v-if="d.responsable" class="bs-commentaire">{{ d.responsable }}</div></td>
                <td class="mono">{{ d.compteNumero }}</td>
                <td>{{ d.compteLibelle }}</td>
                <td><v-chip size="x-small" :color="d.nature === 'NON_BUDGETE' ? 'warning' : 'error'" variant="tonal">{{ d.nature === 'NON_BUDGETE' ? 'Non budgété' : 'Dépassement' }}</v-chip></td>
                <td class="num">{{ fmtMontant(d.prevu) }}</td>
                <td class="num">{{ fmtMontant(d.realise) }}</td>
                <td class="num">{{ fmtMontant(d.engage) }}</td>
                <td class="num bs-defavorable">{{ fmtMontant(d.montant) }}</td>
              </tr>
              <tr v-if="depassementsConsolides.length" class="bs-section-ligne"><td colspan="8" style="border-left-color: #dc2626">Budget consolidé</td></tr>
              <tr v-for="(d, i) in depassementsConsolides" :key="`c-${i}`">
                <td><strong>Budget consolidé</strong></td>
                <td class="mono">{{ d.compteNumero }}</td>
                <td>{{ d.compteLibelle }}</td>
                <td><v-chip size="x-small" color="error" variant="tonal">Dépassement</v-chip></td>
                <td class="num">{{ fmtMontant(d.prevu) }}</td>
                <td class="num">{{ fmtMontant(d.realise) }}</td>
                <td class="num">{{ fmtMontant(d.engage) }}</td>
                <td class="num bs-defavorable">{{ fmtMontant(d.montant) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p class="bs-legende">
          Dépassement = réalisé + engagé − prévu sur la période, pour une dépense. « Non budgété » : dépense d’un service sur un compte
          qu’aucune de ses lignes (ni ligne générale) ne couvre.
        </p>
      </v-card>

      <!-- Graphiques -->
      <v-card class="classroom-card pa-4 mb-4 bs-analyse">
        <div class="d-flex align-center flex-wrap ga-3 mb-3">
          <span class="bs-titre">Analyse du budget</span>
          <v-btn-toggle v-model="sectionGraphique" mandatory density="compact" color="primary" variant="outlined" class="no-print">
            <v-btn v-for="s in sectionsDisponibles" :key="s.value" :value="s.value" size="small">{{ s.title }}</v-btn>
          </v-btn-toggle>
          <span class="text-caption text-medium-emphasis">USD — section : {{ libelleSection(sectionGraphique) }}</span>
        </div>
        <div class="bs-graphes">
          <div class="bs-graphe">
            <p class="bs-graphe__titre">Prévu, réalisé et engagé par mois</p>
            <div class="bs-graphe__zone" role="img" :aria-label="`Histogramme du prévu, du réalisé et de l’engagé par mois, section ${libelleSection(sectionGraphique)}`"><Bar :data="dataMensuel" :options="optsBarres" /></div>
          </div>
          <div class="bs-graphe">
            <p class="bs-graphe__titre">Exécution cumulée {{ estAnnuel ? 'depuis janvier' : 'sur la période' }}</p>
            <div class="bs-graphe__zone" role="img" :aria-label="`Courbes du prévu et du réalisé cumulés ${estAnnuel ? 'depuis janvier' : 'sur la période'}, section ${libelleSection(sectionGraphique)}`"><Line :data="dataCumul" :options="optsCourbe" /></div>
          </div>
          <div class="bs-graphe">
            <p class="bs-graphe__titre">Répartition du prévu par nature SYSCOHADA</p>
            <div class="bs-graphe__zone" role="img" :aria-label="`Répartition du prévu par nature SYSCOHADA, section ${libelleSection(sectionGraphique)}`"><Doughnut v-if="dataNatures.labels.length" :data="dataNatures" :options="optsAnneau" /><p v-else class="bs-vide">Rien de prévu dans cette section.</p></div>
          </div>
          <div class="bs-graphe">
            <p class="bs-graphe__titre">Principaux écarts à date (réalisé − prévu)</p>
            <div class="bs-graphe__zone" role="img" :aria-label="`Principaux écarts à date entre réalisé et prévu, section ${libelleSection(sectionGraphique)}`"><Bar v-if="dataEcarts.labels.length" :data="dataEcarts" :options="optsEcarts" /><p v-else class="bs-vide">Aucun écart à date.</p></div>
          </div>
        </div>
      </v-card>

      <!-- Tableau détaillé -->
      <v-card class="classroom-card mb-4">
        <div class="d-flex align-center flex-wrap ga-3 pa-4 pb-2">
          <span class="bs-titre">Budget détaillé (USD)</span>
          <v-btn-toggle v-if="estAnnuel" v-model="periode" mandatory density="compact" color="primary" variant="outlined" class="no-print">
            <v-btn v-for="p in PERIODES" :key="p.value" :value="p.value" size="small">{{ p.title }}</v-btn>
          </v-btn-toggle>
          <v-btn-toggle v-model="vue" mandatory density="compact" color="primary" variant="outlined" class="no-print">
            <v-btn v-for="v in VUES" :key="v.value" :value="v.value" size="small">{{ v.title }}</v-btn>
          </v-btn-toggle>
          <span class="bs-print-seul text-caption">
            <template v-if="estAnnuel">Découpage {{ PERIODES.find(p => p.value === periode)?.title.toLowerCase() }} · </template>{{ VUES.find(v => v.value === vue)?.title }}
          </span>
        </div>
        <div v-if="xs" class="bs-cartes">
          <template v-for="b in blocs" :key="b.section.code">
            <div class="bs-cartes__section" :style="{ borderLeftColor: SECTIONS[b.section.code]?.color }">{{ b.section.libelle }}</div>
            <div v-for="l in b.natures.flatMap((n: any) => n.lignes)" :key="l.id" class="bs-carte">
              <div class="bs-carte__tete"><span class="mono">{{ l.compteNumero }}</span> {{ l.compteLibelle }}
                <v-chip v-if="Number(l.depassement) > 0" size="x-small" color="error" variant="flat" class="ml-1">Dépassement {{ fmtEntier(l.depassement) }}</v-chip>
              </div>
              <div v-if="l.services?.length" class="bs-commentaire"><v-icon icon="mdi-account-group-outline" size="11" /> {{ l.services.join(', ') }}</div>
              <div v-if="l.commentaire" class="bs-commentaire">{{ l.commentaire }}</div>
              <dl class="bs-carte__grille">
                <div><dt>Prévu {{ motDuree }}</dt><dd>{{ fmtMontant(l.prevuAnnuel) }}</dd></div>
                <div><dt>Réalisé</dt><dd>{{ fmtMontant(l.realiseAnnuel) }}</dd></div>
                <div><dt>Engagé</dt><dd>{{ fmtMontant(l.engageAnnuel) }}</dd></div>
                <div><dt>Disponible</dt><dd :class="Number(l.disponibleAnnuel) < 0 && l.section !== 'PRODUITS' ? 'bs-defavorable' : ''">{{ fmtMontant(l.disponibleAnnuel) }}</dd></div>
                <div><dt>Taux</dt><dd :class="classeTaux(l.section, l.tauxExecution)">{{ fmtTaux(l.tauxExecution) }}</dd></div>
              </dl>
            </div>
            <div class="bs-carte bs-carte--total">
              <div class="bs-carte__tete">Total {{ b.section.libelle.toLowerCase() }}</div>
              <dl class="bs-carte__grille">
                <div><dt>Prévu {{ motDuree }}</dt><dd>{{ fmtMontant(b.section.prevuAnnuel) }}</dd></div>
                <div><dt>Réalisé</dt><dd>{{ fmtMontant(b.section.realiseAnnuel) }}</dd></div>
                <div><dt>Disponible</dt><dd>{{ fmtMontant(disponible(b.section)) }}</dd></div>
                <div><dt>Taux</dt><dd :class="classeTaux(b.section.code, b.section.tauxExecution)">{{ fmtTaux(b.section.tauxExecution) }}</dd></div>
              </dl>
            </div>
          </template>
        </div>
        <div v-else class="bs-table-wrap">
          <table class="bs-table">
            <thead>
              <tr>
                <th>Compte</th>
                <th>Libellé</th>
                <th v-for="c in colonnes" :key="c" class="num">{{ c }}</th>
                <th class="num">Prévu {{ motDuree }}</th>
                <th class="num">Réalisé</th>
                <th class="num">Engagé</th>
                <th class="num">Disponible</th>
                <th class="num">Taux</th>
              </tr>
            </thead>
            <tbody>
              <template v-for="b in blocs" :key="b.section.code">
                <tr class="bs-section-ligne">
                  <td :colspan="7 + colonnes.length" :style="{ borderLeftColor: SECTIONS[b.section.code]?.color }">{{ b.section.libelle }}</td>
                </tr>
                <template v-for="n in b.natures" :key="n.nature.code">
                  <tr v-for="l in n.lignes" :key="l.id">
                    <td class="mono">{{ l.compteNumero }}</td>
                    <td>
                      {{ l.compteLibelle }}
                      <v-chip v-if="Number(l.depassement) > 0" size="x-small" color="error" variant="flat" class="ml-1">Dépassement {{ fmtEntier(l.depassement) }}</v-chip>
                      <div v-if="l.services?.length" class="bs-commentaire"><v-icon icon="mdi-account-group-outline" size="11" /> {{ l.services.join(', ') }}</div>
                      <div v-if="l.commentaire" class="bs-commentaire">{{ l.commentaire }}</div>
                    </td>
                    <td v-for="(v, i) in serie(l)" :key="i" class="num" :class="vue === 'ecart' ? classeEcart(l.section, v) : ''">{{ fmtMontant(v) }}</td>
                    <td class="num">{{ fmtMontant(l.prevuAnnuel) }}</td>
                    <td class="num">{{ fmtMontant(l.realiseAnnuel) }}</td>
                    <td class="num">{{ fmtMontant(l.engageAnnuel) }}</td>
                    <td class="num" :class="Number(l.disponibleAnnuel) < 0 && l.section !== 'PRODUITS' ? 'bs-defavorable' : ''">{{ fmtMontant(l.disponibleAnnuel) }}</td>
                    <td class="num" :class="classeTaux(l.section, l.tauxExecution)">{{ fmtTaux(l.tauxExecution) }}</td>
                  </tr>
                  <tr class="bs-sous-total">
                    <td class="mono">{{ n.nature.code }}</td>
                    <td>Total {{ n.nature.libelle }}</td>
                    <td v-for="(v, i) in serie(n.nature)" :key="i" class="num">{{ fmtMontant(v) }}</td>
                    <td class="num">{{ fmtMontant(n.nature.prevuAnnuel) }}</td>
                    <td class="num">{{ fmtMontant(n.nature.realiseAnnuel) }}</td>
                    <td class="num">{{ fmtMontant(n.nature.engageAnnuel) }}</td>
                    <td class="num">{{ fmtMontant(disponible(n.nature)) }}</td>
                    <td class="num" :class="classeTaux(n.nature.section, n.nature.tauxExecution)">{{ fmtTaux(n.nature.tauxExecution) }}</td>
                  </tr>
                </template>
                <tr class="bs-total">
                  <td />
                  <td>TOTAL {{ b.section.libelle.toUpperCase() }}</td>
                  <td v-for="(v, i) in serie(b.section)" :key="i" class="num">{{ fmtMontant(v) }}</td>
                  <td class="num">{{ fmtMontant(b.section.prevuAnnuel) }}</td>
                  <td class="num">{{ fmtMontant(b.section.realiseAnnuel) }}</td>
                  <td class="num">{{ fmtMontant(b.section.engageAnnuel) }}</td>
                  <td class="num">{{ fmtMontant(disponible(b.section)) }}</td>
                  <td class="num" :class="classeTaux(b.section.code, b.section.tauxExecution)">{{ fmtTaux(b.section.tauxExecution) }}</td>
                </tr>
              </template>
              <tr class="bs-resultat">
                <td />
                <td>RÉSULTAT (produits − charges)</td>
                <td v-for="(v, i) in serie(suivi.resultat)" :key="i" class="num">{{ fmtMontant(v) }}</td>
                <td class="num">{{ fmtMontant(suivi.resultat.prevuAnnuel) }}</td>
                <td class="num">{{ fmtMontant(suivi.resultat.realiseAnnuel) }}</td>
                <td colspan="3" />
              </tr>
              <tr v-if="totalGeneral" class="bs-resultat bs-total-general">
                <td />
                <td>TOTAL GÉNÉRAL (résultat − investissements)</td>
                <td v-for="(v, i) in serie(totalGeneral)" :key="i" class="num">{{ fmtMontant(v) }}</td>
                <td class="num">{{ fmtMontant(totalGeneral.prevuAnnuel) }}</td>
                <td class="num">{{ fmtMontant(totalGeneral.realiseAnnuel) }}</td>
                <td colspan="3" />
              </tr>
            </tbody>
          </table>
        </div>
        <p class="bs-legende">
          Budget consolidé (tous services confondus). Le réalisé provient du grand livre (pièces comptabilisées des mois de la période,
          hors à-nouveaux et clôture) ; l’engagé correspond aux notes de frais approuvées non encore payées ; disponible = prévu − réalisé
          − engagé. Sur une charge, un écart positif est un dépassement ; sur un produit, une recette supérieure à la prévision.
        </p>
      </v-card>

      <!-- Non rattaché à un service -->
      <v-card v-if="suivi.nonRattache?.length" class="classroom-card mb-4">
        <div class="pa-4 pb-2 bs-titre">Dépenses non rattachées à un service</div>
        <p class="px-4 text-caption text-medium-emphasis">
          Dépenses sans service passées sur des comptes que seuls des services ont budgétés : elles comptent dans le budget consolidé, mais
          dans l’enveloppe d’aucun service (écritures hors note de frais, ou notes de frais sans service). Rattachez les notes à leur service.
        </p>
        <div v-if="xs" class="bs-cartes">
          <div v-for="h in suivi.nonRattache" :key="h.compteNumero" class="bs-mini">
            <div class="bs-mini__tete"><span class="mono">{{ h.compteNumero }}</span> {{ h.compteLibelle }}</div>
            <div class="bs-mini__chiffres"><span>Réalisé <b>{{ fmtMontant(h.realiseAnnuel) }} USD</b></span></div>
          </div>
        </div>
        <v-table v-else density="compact">
          <thead><tr><th>Compte</th><th>Libellé</th><th class="text-end">Réalisé (USD)</th></tr></thead>
          <tbody>
            <tr v-for="h in suivi.nonRattache" :key="h.compteNumero">
              <td class="mono text-no-wrap">{{ h.compteNumero }}</td>
              <td>{{ h.compteLibelle }}</td>
              <td class="text-end text-no-wrap">{{ fmtMontant(h.realiseAnnuel) }}</td>
            </tr>
          </tbody>
        </v-table>
      </v-card>

      <!-- Hors budget -->
      <v-card v-if="suivi.horsBudget.length" class="classroom-card mb-4">
        <div class="pa-4 pb-2 bs-titre">Dépenses et recettes hors budget</div>
        <p class="px-4 text-caption text-medium-emphasis">Comptes mouvementés ou engagés pendant la période qu’aucune ligne du budget ne couvre.</p>
        <div v-if="xs" class="bs-cartes">
          <div v-for="h in suivi.horsBudget" :key="h.compteNumero" class="bs-mini">
            <div class="bs-mini__tete"><span class="mono">{{ h.compteNumero }}</span> {{ h.compteLibelle }}</div>
            <div class="bs-mini__chiffres"><span>{{ libelleSection(h.section) }}</span><span>Réalisé <b>{{ fmtMontant(h.realiseAnnuel) }}</b></span><span>Engagé <b>{{ fmtMontant(h.engageAnnuel) }}</b></span></div>
          </div>
        </div>
        <v-table v-else density="compact">
          <thead><tr><th>Compte</th><th>Libellé</th><th>Section</th><th class="text-end">Réalisé (USD)</th><th class="text-end">Engagé (USD)</th></tr></thead>
          <tbody>
            <tr v-for="h in suivi.horsBudget" :key="h.compteNumero">
              <td class="mono text-no-wrap">{{ h.compteNumero }}</td>
              <td>{{ h.compteLibelle }}</td>
              <td>{{ libelleSection(h.section) }}</td>
              <td class="text-end text-no-wrap">{{ fmtMontant(h.realiseAnnuel) }}</td>
              <td class="text-end text-no-wrap">{{ fmtMontant(h.engageAnnuel) }}</td>
            </tr>
          </tbody>
        </v-table>
      </v-card>

      <v-card v-if="suivi.notesHorsBudget.length" class="classroom-card mb-4">
        <div class="pa-4 pb-2 bs-titre">Notes de frais hors budget ou en dépassement</div>
        <div v-if="xs" class="bs-cartes">
          <NuxtLink v-for="n in suivi.notesHorsBudget" :key="n.id" :to="`/notes-frais/${n.id}`" class="bs-carte bs-carte--lien"
            :class="{ 'bs-carte--alerte': !n.regulariseePar }">
            <div class="bs-carte__tete d-flex ga-2"><span class="flex-grow-1">{{ n.reference }}</span><span class="text-no-wrap">{{ fmtMontant(n.montant) }} {{ n.devise }}</span></div>
            <div class="bs-commentaire">{{ n.objet }}<template v-if="n.serviceNom"> · {{ n.serviceNom }}</template></div>
            <div class="d-flex flex-wrap ga-1 mt-2">
              <v-chip v-if="n.regulariseePar" size="x-small" color="success" variant="tonal" prepend-icon="mdi-check-circle-outline">Régularisée par {{ n.regulariseePar }}</v-chip>
              <v-chip v-else size="x-small" :color="statutControle(n.statutBudget).color" variant="tonal">{{ statutControle(n.statutBudget).label }}</v-chip>
              <v-chip size="x-small" variant="tonal">{{ statutNoteMeta(n.statut).label }}</v-chip>
            </div>
            <div v-if="n.justification" class="bs-commentaire mt-1"><v-icon icon="mdi-comment-quote-outline" size="11" /> {{ n.justification }}</div>
          </NuxtLink>
        </div>
        <v-table v-else density="compact">
          <thead><tr><th>Note</th><th>Objet</th><th>Service</th><th class="text-end">Montant</th><th>Contrôle</th><th>Justification</th><th>Statut</th></tr></thead>
          <tbody>
            <tr v-for="n in suivi.notesHorsBudget" :key="n.id">
              <td class="text-no-wrap"><NuxtLink :to="`/notes-frais/${n.id}`">{{ n.reference }}</NuxtLink></td>
              <td>{{ n.objet }}</td>
              <td class="text-caption">{{ n.serviceNom || '—' }}</td>
              <td class="text-end text-no-wrap">{{ fmtMontant(n.montant) }} {{ n.devise }}</td>
              <td>
                <v-chip v-if="n.regulariseePar" size="x-small" color="success" variant="tonal" prepend-icon="mdi-check-circle-outline"
                  :title="`Contrôlée « ${statutControle(n.statutBudget).label} » à sa validation ; le budget rectifié la couvre désormais.`">
                  Régularisée par {{ n.regulariseePar }}</v-chip>
                <v-chip v-else size="x-small" :color="statutControle(n.statutBudget).color" variant="tonal">{{ statutControle(n.statutBudget).label }}</v-chip>
              </td>
              <td class="text-caption">{{ n.justification }}</td>
              <td class="text-caption">{{ statutNoteMeta(n.statut).label }}</td>
            </tr>
          </tbody>
        </v-table>
      </v-card>

      </template>

      <!-- Signatures (impression) -->
      <div class="bs-signatures">
        <div>
          <span>Élaboré par (Direction financière)</span>
          <strong>{{ budget.elaboreParNom || '' }}</strong>
          <div class="bs-signatures__ligne" />
          <small>Signature et cachet</small>
        </div>
        <div>
          <span>Approuvé par (Direction administrative)</span>
          <strong>{{ budget.approuveParNom || '' }}</strong>
          <div class="bs-signatures__ligne" />
          <small>Signature et cachet</small>
        </div>
      </div>
    </template>

    <!-- Approbation / rejet -->
    <v-dialog :model-value="!!dialogueMotif" max-width="520" @update:model-value="(v: boolean) => { if (!v) dialogueMotif = '' }">
      <v-card>
        <v-card-title>{{ dialogueMotif === 'rejeter' ? 'Rejeter le budget' : 'Approuver le budget' }}</v-card-title>
        <v-card-text>
          <v-textarea
            v-model="motif"
            :label="dialogueMotif === 'rejeter' ? 'Motif du rejet *' : 'Observation (facultatif)'"
            rows="3"
            auto-grow
            :hint="dialogueMotif === 'rejeter' ? 'Le DFIN verra ce motif et pourra reprendre le budget pour le corriger.' : ''"
            persistent-hint
          />
        </v-card-text>
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" @click="dialogueMotif = ''">Annuler</v-btn>
          <v-btn
            :color="dialogueMotif === 'rejeter' ? 'error' : 'success'"
            :disabled="dialogueMotif === 'rejeter' && !motif.trim()"
            :loading="action === dialogueMotif"
            @click="transition(dialogueMotif, { commentaire: motif.trim() || null })"
          >
            {{ dialogueMotif === 'rejeter' ? 'Rejeter' : 'Approuver' }}
          </v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <v-dialog :model-value="!!actionAConfirmer" max-width="480" @update:model-value="(v: boolean) => { if (!v) actionAConfirmer = '' }">
      <v-card v-if="CONFIRMATIONS[actionAConfirmer]">
        <v-card-title>{{ CONFIRMATIONS[actionAConfirmer].titre }}</v-card-title>
        <v-card-text>{{ CONFIRMATIONS[actionAConfirmer].texte }}</v-card-text>
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" @click="actionAConfirmer = ''">Annuler</v-btn>
          <v-btn :color="CONFIRMATIONS[actionAConfirmer].couleur" variant="flat" @click="confirmerAction">{{ CONFIRMATIONS[actionAConfirmer].bouton }}</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <v-dialog v-model="confirmationSuppression" max-width="460">
      <v-card>
        <v-card-title>Supprimer ce budget ?</v-card-title>
        <v-card-text>Le budget {{ budget?.reference }} et ses lignes seront définitivement supprimés.</v-card-text>
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" @click="confirmationSuppression = false">Annuler</v-btn>
          <v-btn color="error" :loading="action === 'supprimer'" @click="supprimer">Supprimer</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>
  </div>
</template>

<style scoped>
.bs-actions { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.bs-infos { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 12px; }
.bs-infos span { display: block; font-size: 0.72rem; color: var(--ink-soft); }
.bs-infos strong { display: block; font-size: 0.92rem; }
.bs-infos small { color: var(--ink-soft); }
.bs-observation { margin: 12px 0 0; font-size: 0.86rem; color: var(--ink-2); }
.bs-modifs--a-valider { border: 2px solid rgb(var(--v-theme-warning)); }
.bs-modif--ajoutee td { background: rgba(var(--v-theme-success), .08); }
.bs-modif--retiree td { background: rgba(var(--v-theme-error), .08); }
.bs-modif--retiree td:nth-child(2), .bs-modif--retiree td:nth-child(3) { text-decoration: line-through; opacity: .75; }
.bs-modif--modifiee td { background: rgba(var(--v-theme-warning), .08); }
.bs-barre { text-decoration: line-through; opacity: .7; }
.bs-kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 12px; }
.bs-kpi { background: var(--surface); border: 1px solid #eef0f3; border-top: 4px solid; border-radius: 12px; padding: 12px 14px; }
.bs-kpi__tete { font-weight: 700; font-size: 0.9rem; margin-bottom: 6px; display: flex; gap: 6px; align-items: center; }
.bs-kpi__ligne { display: flex; justify-content: space-between; font-size: 0.82rem; padding: 2px 0; }
.bs-kpi__ligne span { color: var(--ink-soft); }
.bs-kpi__ligne strong { font-variant-numeric: tabular-nums; }
.bs-titre { font-weight: 700; font-size: 1rem; }
.bs-graphes { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
.bs-graphe { border: 1px solid #f1f2f4; border-radius: 10px; padding: 10px; }
.bs-graphe__titre { font-size: 0.8rem; font-weight: 600; color: var(--ink-2); margin: 0 0 6px; }
.bs-graphe__zone { position: relative; height: 260px; }
.bs-vide { color: var(--ink-faint); font-size: 0.85rem; text-align: center; padding-top: 100px; }
.bs-table-wrap { overflow-x: auto; }
.bs-table { width: 100%; border-collapse: collapse; font-size: 0.8rem; }
.bs-table th { background: var(--surface-2); color: var(--ink-soft); font-size: 0.7rem; text-transform: uppercase; padding: 8px; text-align: left; white-space: nowrap; }
.bs-table td { padding: 6px 8px; border-top: 1px solid #f1f2f4; }
.bs-table .num { text-align: right; white-space: nowrap; font-variant-numeric: tabular-nums; }
.bs-table .mono { font-family: ui-monospace, monospace; font-size: 0.78rem; }
.bs-section-ligne td { background: #eef2ff; font-weight: 800; text-transform: uppercase; font-size: 0.74rem; letter-spacing: 0.04em; border-left: 4px solid; }
.bs-sous-total td { background: var(--surface-2); font-weight: 600; }
.bs-total td { background: #f1f5f9; font-weight: 800; }
.bs-resultat td { background: #ede9fe; font-weight: 800; }
.bs-total-general td { background: #ddd6fe; border-top: 2px solid #7c3aed; }
.bs-commentaire { font-size: 0.72rem; color: var(--ink-soft); }
.bs-favorable { color: #15803d; }
.bs-defavorable { color: #b91c1c; font-weight: 600; }
.bs-legende { font-size: 0.74rem; color: var(--ink-soft); padding: 10px 16px 14px; margin: 0; }
.bs-cartes { padding: 0 12px 12px; }
.bs-cartes__section { background: #eef2ff; border-left: 4px solid; font-weight: 800; text-transform: uppercase; font-size: 0.74rem; letter-spacing: 0.04em; padding: 8px 10px; margin-top: 10px; border-radius: 4px; }
.bs-carte { border: 1px solid #eef0f3; border-radius: 10px; padding: 10px; margin-top: 8px; }
.bs-carte--total { background: #f1f5f9; font-weight: 700; }
.bs-projet-aide ul { margin: 0; padding-left: 18px; font-size: 0.86rem; }
.bs-projet-aide li { margin: 2px 0; }
.bs-carte--alerte { border-left: 4px solid #dc2626; }
.bs-carte--lien { display: block; color: inherit; text-decoration: none; }
.bs-carte__bouton { display: block; width: 100%; text-align: left; background: none; border: 0; padding: 0; color: inherit; font: inherit; cursor: pointer; }
.bs-carte__detail { border-top: 1px dashed var(--hairline, #e5e7eb); margin-top: 10px; padding-top: 8px; }
.bs-mini { display: block; border-radius: 8px; background: var(--surface-2); padding: 8px 10px; margin-top: 6px; color: inherit; text-decoration: none; }
.bs-mini--alerte { box-shadow: inset 3px 0 0 #dc2626; }
.bs-mini__tete { font-size: 0.82rem; font-weight: 600; }
.bs-mini__tete .mono { font-family: ui-monospace, monospace; font-size: 0.74rem; color: var(--ink-soft); }
.bs-mini__chiffres { display: flex; flex-wrap: wrap; gap: 4px 12px; font-size: 0.74rem; color: var(--ink-soft); margin-top: 2px; }
.bs-mini__chiffres b { color: var(--ink-2, inherit); font-variant-numeric: tabular-nums; }
.bs-carte__tete { font-weight: 600; font-size: 0.86rem; }
.bs-carte .mono { font-family: ui-monospace, monospace; font-size: 0.78rem; color: var(--ink-soft); }
.bs-carte__grille { display: grid; grid-template-columns: repeat(2, 1fr); gap: 6px 12px; margin: 8px 0 0; }
.bs-carte__grille dt { font-size: 0.68rem; color: var(--ink-soft); font-weight: 400; }
.bs-carte__grille dd { margin: 0; font-size: 0.86rem; font-variant-numeric: tabular-nums; }
.bs-signatures { display: none; }
.bs-service-ligne { cursor: pointer; }
.bs-service-ligne:hover td { background: var(--surface-2); }
.bs-service-ligne:focus-visible { outline: 2px solid var(--color-primary); outline-offset: -2px; }
.bs-ligne-depassement td { background: #fef2f2; }
.bs-service-detail > td { background: #fbfbff; padding: 10px 14px !important; }
.bs-table--interne { font-size: 0.78rem; background: var(--surface); border: 1px solid #eef0f3; border-radius: 8px; }
.bs-sous-titre { font-weight: 700; font-size: 0.8rem; margin-bottom: 4px; display: flex; gap: 4px; align-items: center; }
.bs-jauge { width: 70px; display: inline-block; vertical-align: middle; margin-right: 6px; }
.bs-carte-depassements { border-left: 4px solid #dc2626; }
.bs-print-seul { display: none; }

@media (max-width: 960px) {
  .bs-graphes { grid-template-columns: 1fr; }
}

@media print {
  .bs-print-seul { display: inline; }
  .bs-analyse { break-inside: avoid; }
  .bs-graphes { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .bs-graphe { break-inside: avoid; }
  .bs-graphe__zone { height: 170px; }
  .bs-graphe__zone canvas { max-width: 100% !important; }
  .bs-kpis { grid-template-columns: repeat(5, 1fr); }
  .bs-table { font-size: 0.66rem; }
  .bs-table td, .bs-table th { padding: 2px 4px; }
  .bs-table-wrap { overflow: visible; }
  .bs-table tr { break-inside: avoid; }
  .bs-legende { font-size: 0.62rem; }
  .bs-signatures { display: grid; grid-template-columns: 1fr 1fr; gap: 40px; margin-top: 18px; break-inside: avoid; }
  .bs-signatures span { display: block; font-weight: 700; font-size: 0.75rem; }
  .bs-signatures strong { display: block; font-size: 0.75rem; min-height: 1em; }
  .bs-signatures__ligne { border-bottom: 1px solid #9ca3af; height: 46px; }
  .bs-signatures small { font-size: 0.62rem; color: var(--ink-soft); }
}
.bs-rejet :deep(.v-expansion-panel) { background: color-mix(in srgb, rgb(var(--v-theme-error)) 8%, transparent); }
.bs-rejet__titre { min-height: 44px !important; color: rgb(var(--v-theme-error)); font-weight: 600; }
.bs-rejet__texte { color: rgb(var(--v-theme-error)); white-space: pre-wrap; }
</style>

<style>
/* Thème nuit (généré le 17/11) : fonds pastel fixes remplacés par un fond sombre teinté. */
html[data-theme='dark'] .bs-section-ligne td { background: color-mix(in srgb, #a5b4fc 11%, var(--surface)) !important; }
html[data-theme='dark'] .bs-carte { border-color: var(--hairline) !important; }
html[data-theme='dark'] .bs-carte--total { background: var(--surface-2) !important; }
html[data-theme='dark'] .bs-cartes__section { background: color-mix(in srgb, #a5b4fc 11%, var(--surface)) !important; }
html[data-theme='dark'] .bs-ligne-depassement td { background: color-mix(in srgb, #f19a9a 11%, var(--surface)) !important; }
html[data-theme='dark'] .bs-total-general td { background: color-mix(in srgb, #a78bfa 22%, var(--surface)) !important; }
</style>
