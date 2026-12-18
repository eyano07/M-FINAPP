<script setup lang="ts">
import QRCode from 'qrcode'

/**
 * Inventaire du patrimoine (19/11/2026) : biens relevés sur la fiche d'inventaire, un par unité, avec le code collé
 * dessus. Le responsable logistique saisit la valeur et la date de chaque bien : à partir de 100 USD, la fiche
 * d'amortissement SYSCOHADA est créée et l'acquisition comptabilisée (D 2xxx / C 1013) ; en dessous, le bien reste du
 * petit matériel. Les étiquettes (code + QR) s'impriment par lot.
 */
definePageMeta({ module: 'PATRIMOINE' })
useHead({ title: 'Biens et étiquettes' })

type Categorie = 'MOBILIER' | 'MATERIEL_BUREAU' | 'MATERIEL_INFORMATIQUE' | 'MATERIEL_INDUSTRIEL' | 'MATERIEL_TRANSPORT' | 'LOGICIEL' | 'BATIMENT' | 'AUTRE'
interface Bien {
  id: number, code: string, libelle: string, categorie: Categorie, dureeMois: number, localisation: string | null, etat: string | null,
  statut: 'A_VALORISER' | 'IMMOBILISE' | 'PETIT_MATERIEL', valeurUsd: number | null, dateAcquisition: string | null,
  dateMiseService: string | null, immobilisationId: number | null, immobilisationReference: string | null, ligneSource: number | null,
  emplacementId: number | null, emplacementNom: string | null, emplacementType: string | null, nbPhotos: number,
  factureNom: string | null, factureType: string | null, amortissable: boolean
}
interface Emplacement { id: number, nom: string, type: string, actif: boolean, uniteLibelle: string | null }
/** Icône de chaque type d'emplacement (voir Patrimoine › Emplacements). */
const ICONES_EMPLACEMENT: Record<string, string> = {
  BUREAU: 'mdi-desk', SALLE: 'mdi-table-chair', MAGASIN: 'mdi-warehouse', ATELIER: 'mdi-hammer-wrench', CHAMBRE: 'mdi-bed-outline',
  APPARTEMENT: 'mdi-home-city-outline', UNITE_MOTEL: 'mdi-car-estate', PARTIE_COMMUNE: 'mdi-door-open', EXTERIEUR: 'mdi-tree-outline', AUTRE: 'mdi-map-marker-outline',
}

const CATEGORIES: { value: Categorie, title: string, duree: number }[] = [
  { value: 'MOBILIER', title: 'Mobilier de bureau (2444)', duree: 120 },
  { value: 'MATERIEL_BUREAU', title: 'Matériel de bureau (2441)', duree: 60 },
  { value: 'MATERIEL_INFORMATIQUE', title: 'Matériel informatique (2442)', duree: 36 },
  { value: 'MATERIEL_INDUSTRIEL', title: 'Matériel industriel (2411)', duree: 60 },
  { value: 'MATERIEL_TRANSPORT', title: 'Matériel de transport (2451)', duree: 48 },
  { value: 'LOGICIEL', title: 'Logiciel (2131)', duree: 36 },
  { value: 'BATIMENT', title: 'Bâtiment (2311)', duree: 240 },
  { value: 'AUTRE', title: 'Autre (2441)', duree: 60 },
]
const STATUTS = {
  A_VALORISER: { titre: 'À valoriser', couleur: 'warning' },
  IMMOBILISE: { titre: 'Immobilisé', couleur: 'success' },
  // Sous le seuil : passé en charge l'année d'achat, jamais amorti ; le bien reste à l'inventaire, déclassé.
  PETIT_MATERIEL: { titre: 'Non amortissable', couleur: 'info' },
} as const

const api = useApi()
const auth = useAuthStore()
const parametresStore = useParametresStore()
const peutEcrire = computed(() => auth.hasAnyRole(['LOGISTIQUE', 'GEST_PATRIMOINE', 'ADMIN']))
// Immobilisé ou non amortissable : décision comptable (InventairePatrimoineService.CLASSEMENT) ; le logisticien voit le statut.
const peutClasser = computed(() => auth.hasAnyRole(['COMPTABLE', 'DFIN']))
const biens = ref<Bien[]>([])
const chargement = ref(false)
const erreur = ref('')
const succes = ref('')
const recherche = ref('')
const filtreStatut = ref<string>('TOUS')
const filtreLieu = ref<string>('TOUS')
const selection = ref<number[]>([])

async function charger() {
  chargement.value = true
  try {
    biens.value = await api<Bien[]>('/patrimoine/inventaire')
    erreur.value = ''
  } catch (e) {
    erreur.value = messageErreurApi(e, "Impossible de charger l'inventaire.")
  } finally {
    chargement.value = false
  }
}
onMounted(() => { charger(); chargerEmplacements() })

// ── Emplacements (affectations) ─────────────────────────────────────────
const emplacements = ref<Emplacement[]>([])
async function chargerEmplacements() {
  try { emplacements.value = await api<Emplacement[]>('/patrimoine/emplacements') } catch { emplacements.value = [] }
}
const optionsEmplacements = computed(() => emplacements.value.filter(e => e.actif)
  .map(e => ({ value: e.id, title: e.nom, subtitle: e.uniteLibelle ? `Hôtellerie : ${e.uniteLibelle}` : '', icone: ICONES_EMPLACEMENT[e.type] ?? 'mdi-map-marker-outline' })))
/** Lieu affiché : l'emplacement affecté, sinon le lieu relevé sur la fiche d'inventaire. */
const lieu = (b: Bien) => b.emplacementNom ?? b.localisation ?? '—'
const aff = reactive({ ouvert: false, biens: [] as number[], emplacementId: null as number | null, enCours: false })
function affecter(ids: number[], actuel: number | null = null) {
  Object.assign(aff, { ouvert: true, biens: ids, emplacementId: actuel, enCours: false })
}
async function confirmerAffectation() {
  aff.enCours = true
  try {
    await api('/patrimoine/inventaire/affectation', { method: 'PUT', body: { biens: aff.biens, emplacementId: aff.emplacementId } })
    const nom = emplacements.value.find(e => e.id === aff.emplacementId)?.nom
    succes.value = nom ? `${aff.biens.length} bien(s) affecté(s) à « ${nom} ».` : `${aff.biens.length} bien(s) retiré(s) de leur emplacement.`
    aff.ouvert = false
    selection.value = []
    await Promise.all([charger(), chargerEmplacements()])
  } catch (e) {
    erreur.value = messageErreurApi(e)
  } finally {
    aff.enCours = false
  }
}

// ── Photos d'un bien ────────────────────────────────────────────────────
const ph = reactive({ ouvert: false, bien: null as Bien | null, photos: [] as { id: number, url: string }[], enCours: false, grande: null as string | null })
const champPhoto = ref<HTMLInputElement | null>(null)
async function ouvrirPhotos(b: Bien) {
  ph.photos.forEach(p => URL.revokeObjectURL(p.url))
  Object.assign(ph, { ouvert: true, bien: b, photos: [], enCours: false, grande: null })
  await chargerPhotos()
}
async function chargerPhotos() {
  if (!ph.bien) return
  try {
    const liste = await api<{ id: number }[]>(`/patrimoine/inventaire/${ph.bien.id}/photos`)
    ph.photos.forEach(p => URL.revokeObjectURL(p.url))
    ph.photos = await Promise.all(liste.map(async p => ({ id: p.id,
      url: URL.createObjectURL(await api<Blob>(`/patrimoine/inventaire/${ph.bien!.id}/photos/${p.id}`, { responseType: 'blob' })) })))
  } catch (e) { erreur.value = messageErreurApi(e) }
}
async function envoyerPhotos(e: Event) {
  const fichiers = (e.target as HTMLInputElement).files
  if (!fichiers?.length || !ph.bien) return
  ph.enCours = true
  try {
    for (const f of Array.from(fichiers)) {
      const donnees = new FormData()
      donnees.append('fichier', f)
      await api(`/patrimoine/inventaire/${ph.bien.id}/photos`, { method: 'POST', body: donnees })
    }
    await Promise.all([chargerPhotos(), charger()])
  } catch (err) {
    erreur.value = messageErreurApi(err, "La photo n'a pas été enregistrée.")
  } finally {
    ph.enCours = false
    if (champPhoto.value) champPhoto.value.value = ''
  }
}
async function retirerPhoto(id: number) {
  if (!ph.bien || !(await useDialogues().confirmer({ titre: 'Retirer cette photo ?', bouton: 'Retirer', nature: 'danger' }))) return
  try {
    await api(`/patrimoine/inventaire/${ph.bien.id}/photos/${id}`, { method: 'DELETE' })
    await Promise.all([chargerPhotos(), charger()])
  } catch (e) { erreur.value = messageErreurApi(e) }
}

// ── Fiche détaillée d'un bien (clic sur sa ligne) : informations, photos et facture ──────────
const det = reactive({ ouvert: false, bien: null as Bien | null, photos: [] as { id: number, url: string }[], chargement: false,
  facture: null as { url: string, type: string } | null, grande: null as string | null })
function libererDetail() {
  det.photos.forEach(p => URL.revokeObjectURL(p.url))
  if (det.facture) URL.revokeObjectURL(det.facture.url)
  Object.assign(det, { photos: [], facture: null, grande: null })
}
async function ouvrirDetail(b: Bien) {
  libererDetail()
  Object.assign(det, { ouvert: true, bien: b, chargement: true })
  try {
    const liste = b.nbPhotos ? await api<{ id: number }[]>(`/patrimoine/inventaire/${b.id}/photos`) : []
    const [photos, facture] = await Promise.all([
      Promise.all(liste.map(async p => ({ id: p.id,
        url: URL.createObjectURL(await api<Blob>(`/patrimoine/inventaire/${b.id}/photos/${p.id}`, { responseType: 'blob' })) }))),
      b.factureNom ? api<Blob>(`/patrimoine/inventaire/${b.id}/facture`, { responseType: 'blob' }) : Promise.resolve(null),
    ])
    if (det.bien?.id !== b.id) { photos.forEach(p => URL.revokeObjectURL(p.url)); return }
    det.photos = photos
    det.facture = facture ? { url: URL.createObjectURL(facture), type: facture.type || b.factureType || '' } : null
  } catch (e) {
    erreur.value = messageErreurApi(e, "Le détail du bien n'a pas pu être chargé.")
  } finally {
    det.chargement = false
  }
}
watch(() => det.ouvert, o => { if (!o) libererDetail() })
/** Clic sur une ligne : ouvre la fiche, sauf sur une case, un bouton ou un lien de la ligne. */
function clicLigne(ev: MouseEvent, { item }: { item: Bien }) {
  if ((ev.target as HTMLElement).closest('button, a, input, .v-selection-control, .v-chip--link')) return
  ouvrirDetail(item)
}
/** État physique, mis à jour par la logistique à tout moment (constat sans effet comptable). */
const ETATS = ['Neuf', 'Bon état', 'Usagé', 'Mauvais état', 'En panne', 'Hors service']
const etatEdite = ref<string | null>(null)
const etatEnCours = ref(false)
watch(() => det.bien, b => { etatEdite.value = b?.etat ?? null })
async function enregistrerEtat() {
  const b = det.bien
  if (!b) return
  etatEnCours.value = true
  erreur.value = ''
  try {
    const r = await api<Bien>(`/patrimoine/inventaire/${b.id}/etat`, { method: 'PUT', body: { etat: etatEdite.value || null } })
    Object.assign(b, r)
    const ligne = biens.value.find(x => x.id === b.id)
    if (ligne && ligne !== b) Object.assign(ligne, r)
    succes.value = `État de ${b.code} : ${r.etat ?? 'non renseigné'}.`
  } catch (e) {
    erreur.value = messageErreurApi(e, "L'état n'a pas été enregistré.")
  } finally {
    etatEnCours.value = false
  }
}
const dateFr = (d: string | null) => (d ? new Date(`${d}T00:00:00`).toLocaleDateString('fr-FR') : '—')

const lieux = computed(() => [...new Set(biens.value.map(lieu))].sort())
const filtres = computed(() => {
  const q = recherche.value.trim().toLowerCase()
  return biens.value.filter(b => (filtreStatut.value === 'TOUS' || b.statut === filtreStatut.value)
    && (filtreLieu.value === 'TOUS' || lieu(b) === filtreLieu.value)
    && (!q || `${b.code} ${b.libelle} ${b.localisation ?? ''} ${b.emplacementNom ?? ''}`.toLowerCase().includes(q)))
})
const compte = (s: string) => biens.value.filter(b => b.statut === s).length
const totalImmobilise = computed(() => biens.value.filter(b => b.statut === 'IMMOBILISE').reduce((t, b) => t + Number(b.valeurUsd || 0), 0))
const usd = (v: number | null) => new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' }).format(Number(v) || 0)
const libCategorie = (c: Categorie) => CATEGORIES.find(x => x.value === c)?.title ?? c
const duree = (m: number) => (m % 12 === 0 ? `${m / 12} an${m > 12 ? 's' : ''}` : `${m} mois`)

// ── Facture d'acquisition (image ou PDF) ─────────────────────────────
const TYPES_FACTURE = 'image/jpeg,image/png,image/webp,application/pdf'
function verifierFacture(f: File | null): string | true {
  if (!f) return true
  if (!TYPES_FACTURE.split(',').includes(f.type)) return 'Image (JPEG, PNG, WebP) ou PDF seulement.'
  if (f.size > 15 * 1024 * 1024) return 'Fichier trop lourd (15 Mo au plus).'
  return true
}
async function envoyerFacture(bienId: number, f: File) {
  const donnees = new FormData()
  donnees.append('fichier', f)
  await api(`/patrimoine/inventaire/${bienId}/facture`, { method: 'POST', body: donnees })
}
async function voirFacture(b: Bien) {
  try {
    const blob = await api<Blob>(`/patrimoine/inventaire/${b.id}/facture`, { responseType: 'blob' })
    const url = URL.createObjectURL(blob)
    window.open(url, '_blank')
    setTimeout(() => URL.revokeObjectURL(url), 60_000)
  } catch (e) {
    erreur.value = messageErreurApi(e, "La facture n'a pas pu être ouverte.")
  }
}
// Joindre ou remplacer la facture d'un bien déjà relevé (sélecteur de fichier caché).
const choixFacture = ref<HTMLInputElement | null>(null)
let bienFacture: Bien | null = null
function choisirFacture(b: Bien) {
  bienFacture = b
  if (choixFacture.value) { choixFacture.value.value = ''; choixFacture.value.click() }
}
async function factureChoisie(ev: Event) {
  const f = (ev.target as HTMLInputElement).files?.[0]
  if (!f || !bienFacture) return
  const ok = verifierFacture(f)
  if (ok !== true) { erreur.value = ok; return }
  try {
    await envoyerFacture(bienFacture.id, f)
    succes.value = `Facture jointe au bien ${bienFacture.code}.`
    await charger()
  } catch (e) {
    erreur.value = messageErreurApi(e, "La facture n'a pas été enregistrée.")
  }
}

// ── Valorisation ────────────────────────────────────────────────────────
const val = reactive({ ouvert: false, bien: null as Bien | null, valeurUsd: null as number | null, dateAcquisition: '', dateMiseService: '',
  categorie: 'MOBILIER' as Categorie, dureeMois: 120, fournisseur: '', numeroSerie: '', enCours: false, erreur: '', lot: [] as Bien[], fait: 0,
  facture: null as File | null, durable: true, reclassement: false })
// Principe SYSCOHADA : un bien utilisé au-delà d'un exercice est amortissable, quelle que soit sa valeur ; un bien
// consommé dans l'exercice passe en charge. Un bien classé non amortissable peut être immobilisé ensuite (reclassement).
function ouvrirValorisation(b: Bien, lot: Bien[] = []) {
  const reclassement = b.statut === 'PETIT_MATERIEL'
  Object.assign(val, { ouvert: true, bien: b, valeurUsd: reclassement ? b.valeurUsd : null,
    dateAcquisition: reclassement ? (b.dateAcquisition ?? '') : '', dateMiseService: reclassement ? (b.dateMiseService ?? '') : '',
    categorie: b.categorie, dureeMois: b.dureeMois, fournisseur: '', numeroSerie: '', enCours: false, erreur: '', lot, fait: 0,
    facture: null, durable: reclassement ? true : b.amortissable, reclassement })
}
/** Biens cochés encore à valoriser : même valeur unitaire, même date et même fiche pour chacun (ex. 103 chaises identiques). */
const lotAValoriser = computed(() => biens.value.filter(b => selection.value.includes(b.id) && b.statut === 'A_VALORISER'))
/** Biens cochés classés non amortissables, à immobiliser : chacun garde sa propre valeur et ses dates. */
const lotAImmobiliser = computed(() => biens.value.filter(b => selection.value.includes(b.id) && b.statut === 'PETIT_MATERIEL'))
function ouvrirImmobilisationLot() {
  const lot = lotAImmobiliser.value
  if (lot.length) ouvrirValorisation(lot[0], lot)
}
function ouvrirValorisationLot() {
  const lot = lotAValoriser.value
  if (lot.length) ouvrirValorisation(lot[0], lot)
}
watch(() => val.categorie, (c, avant) => {
  if (avant && c !== avant) val.dureeMois = CATEGORIES.find(x => x.value === c)?.duree ?? val.dureeMois
})
/** Lot à valoriser : chaque bien suit sa propre case « Amortissable » (colonne de la liste). */
const lotMixte = computed(() => val.lot.length > 1 && !val.reclassement)
const lotNonAmortissables = computed(() => val.lot.filter(b => !b.amortissable).length)
const sousSeuil = computed(() => lotMixte.value ? lotNonAmortissables.value === val.lot.length : !val.durable)

// ── Case « Amortissable » de chaque ligne ──────────────────────────────────
// Bien à valoriser : le choix est enregistré et suivi à la valorisation. Bien valorisé : cocher l'immobilise, décocher
// le classe non amortissable (confirmation, décision du comptable ou du DFIN).
const caseEnCours = ref<number | null>(null)
const caseCochee = (b: Bien) => (b.statut === 'A_VALORISER' ? b.amortissable : b.statut === 'IMMOBILISE')
// Décision comptable : seuls le comptable et le DFIN cochent ; la logistique voit la case en lecture seule.
const caseModifiable = (_b: Bien) => peutClasser.value
async function changerCase(b: Bien, coche: boolean) {
  if (b.statut !== 'A_VALORISER') { demanderBascule(b, coche); return }
  caseEnCours.value = b.id
  erreur.value = ''
  try {
    const r = await api<Bien>(`/patrimoine/inventaire/${b.id}/amortissable`, { method: 'PUT', body: { amortissable: coche } })
    Object.assign(b, r)
  } catch (e) {
    erreur.value = messageErreurApi(e, "Le choix n'a pas été enregistré.")
  } finally {
    caseEnCours.value = null
  }
}
/** Non amortissable (déjà classé, ou coché comme tel avant valorisation) : hors immobilisations. */
const horsImmo = (b: Bien) => b.statut === 'PETIT_MATERIEL' || (b.statut === 'A_VALORISER' && !b.amortissable)
async function valoriser() {
  if (!val.bien) return
  val.erreur = ''
  val.enCours = true
  // Un bien = une fiche et une pièce : le lot est valorisé bien par bien, et s'arrête au premier refus (rien n'est perdu :
  // les biens déjà faits restent faits, les autres restent « à valoriser »).
  const cibles = val.lot.length ? val.lot : [val.bien]
  val.fait = 0
  try {
    for (const b of cibles) {
      // Reclassement d'un lot : chaque bien garde la valeur et les dates saisies à sa valorisation.
      const propre = val.reclassement && val.lot.length > 1
      await api(`/patrimoine/inventaire/${b.id}/valorisation`, { method: 'POST', body: {
        valeurUsd: propre ? b.valeurUsd : val.valeurUsd,
        dateAcquisition: propre ? b.dateAcquisition : val.dateAcquisition,
        dateMiseService: propre ? b.dateMiseService : (val.dateMiseService || null),
        amortissable: lotMixte.value ? b.amortissable : val.durable,
        categorie: val.categorie, dureeMois: val.dureeMois, fournisseur: val.fournisseur || null,
        numeroSerie: cibles.length > 1 ? null : (val.numeroSerie || null),
      } })
      // Facture jointe (image ou PDF) : la même pour chaque bien d'un lot acheté ensemble.
      if (val.facture) await envoyerFacture(b.id, val.facture)
      val.fait++
    }
    const quoi = cibles.length > 1 ? `${cibles.length} biens` : val.bien.code
    succes.value = lotMixte.value && lotNonAmortissables.value && !sousSeuil.value
      ? `${quoi} valorisés : ${cibles.length - lotNonAmortissables.value} immobilisé(s) avec fiche d'amortissement, ${lotNonAmortissables.value} non amortissable(s) sans écriture.`
      : sousSeuil.value
      ? `${quoi} : bien consommé dans l'exercice, non amortissable, suivi à l'inventaire sans écriture.`
      : `${quoi} : fiche d'amortissement créée et acquisition comptabilisée (contrepartie 1013)${cibles.length > 1 ? ', une pièce par bien' : ''}.`
    val.ouvert = false
    selection.value = []
  } catch (e) {
    val.erreur = (val.fait ? `${val.fait} bien(s) valorisé(s), puis arrêt : ` : '') + messageErreurApi(e, "La valorisation n'a pas été enregistrée.")
  } finally {
    val.enCours = false
    await charger()
  }
}

// ── Bascule immobilisé / non amortissable, depuis la colonne Statut ─────────
const bascule = ref<number | null>(null)
const confirmation = reactive({ ouvert: false, bien: null as Bien | null, versImmo: true })
function demanderBascule(b: Bien, versImmo: boolean) {
  Object.assign(confirmation, { ouvert: true, bien: b, versImmo })
}
async function confirmerBascule() {
  const b = confirmation.bien
  if (!b) return
  confirmation.ouvert = false
  bascule.value = b.id
  erreur.value = ''
  try {
    if (confirmation.versImmo) {
      const r = await api<Bien>(`/patrimoine/inventaire/${b.id}/valorisation`, { method: 'POST', body: {
        valeurUsd: b.valeurUsd, dateAcquisition: b.dateAcquisition, dateMiseService: b.dateMiseService, amortissable: true } })
      succes.value = `${b.code} immobilisé : fiche ${r.immobilisationReference}, acquisition comptabilisée (crédit 1013) et dotations des mois écoulés passées.`
    } else {
      await api(`/patrimoine/inventaire/${b.id}/declassement`, { method: 'POST' })
      succes.value = `${b.code} classé non amortissable : acquisition et dotations extournées, fiche retirée du registre.`
    }
  } catch (e) {
    erreur.value = messageErreurApi(e, "Le statut n'a pas été changé.")
  } finally {
    bascule.value = null
    await charger()
  }
}

// ── Correction (avant valorisation) ─────────────────────────────────────
const cor = reactive({ ouvert: false, bien: null as Bien | null, libelle: '', categorie: 'MOBILIER' as Categorie, dureeMois: 120, localisation: '', etat: '' })
function ouvrirCorrection(b: Bien) {
  Object.assign(cor, { ouvert: true, bien: b, libelle: b.libelle, categorie: b.categorie, dureeMois: b.dureeMois, localisation: b.localisation ?? '', etat: b.etat ?? '' })
}
async function corriger() {
  if (!cor.bien) return
  try {
    await api(`/patrimoine/inventaire/${cor.bien.id}`, { method: 'PUT', body: { libelle: cor.libelle, categorie: cor.categorie,
      dureeMois: cor.dureeMois, localisation: cor.localisation || null, etat: cor.etat || null } })
    cor.ouvert = false
    await charger()
  } catch (e) {
    erreur.value = messageErreurApi(e)
  }
}

// ── Étiquettes ──────────────────────────────────────────────────────────
const etiquettes = ref<{ code: string, libelle: string, lieu: string, qr: string }[]>([])
async function imprimerEtiquettes() {
  const choix = biens.value.filter(b => selection.value.includes(b.id))
  const liste = choix.length ? choix : filtres.value
  etiquettes.value = await Promise.all(liste.map(async b => ({
    code: b.code, libelle: b.libelle, lieu: b.emplacementNom ?? b.localisation ?? '',
    qr: await QRCode.toDataURL(b.code, { margin: 0, width: 160, errorCorrectionLevel: 'M' }),
  })))
  await nextTick()
  document.documentElement.classList.add('impression-etiquettes')
  window.print()
  document.documentElement.classList.remove('impression-etiquettes')
}
</script>

<template>
  <div>
    <CommunOngletsRubrique rubrique="patrimoine" />
    <div class="page-head no-print">
      <div>
        <h1 class="page-title">Biens et étiquettes</h1>
        <p class="page-sub">Biens relevés, codes collés et entrée en immobilisation (SYSCOHADA révisé)</p>
      </div>
      <div class="d-flex ga-2 flex-wrap">
        <v-btn v-if="peutEcrire && selection.length" variant="tonal" prepend-icon="mdi-map-marker-radius-outline" @click="affecter([...selection])">
          Affecter la sélection ({{ selection.length }})
        </v-btn>
        <v-btn variant="text" prepend-icon="mdi-map-marker-multiple-outline" to="/patrimoine/emplacements">Emplacements</v-btn>
        <v-btn v-if="peutClasser && lotAImmobiliser.length" color="primary" variant="tonal" prepend-icon="mdi-chart-timeline-variant" @click="ouvrirImmobilisationLot">
          Immobiliser la sélection ({{ lotAImmobiliser.length }})
        </v-btn>
        <v-btn v-if="lotAValoriser.length > 1" color="primary" variant="flat" prepend-icon="mdi-cash-plus" @click="ouvrirValorisationLot">
          Valoriser la sélection ({{ lotAValoriser.length }})
        </v-btn>
        <v-btn color="primary" variant="tonal" prepend-icon="mdi-qrcode" :disabled="!filtres.length" @click="imprimerEtiquettes">
          Étiquettes{{ selection.length ? ` (${selection.length})` : '' }}
        </v-btn>
      </div>
    </div>

    <v-alert v-if="erreur" type="error" variant="tonal" closable class="mb-4 no-print" @click:close="erreur = ''">{{ erreur }}</v-alert>
    <v-alert v-if="succes" type="success" variant="tonal" closable class="mb-4 no-print" @click:close="succes = ''">{{ succes }}</v-alert>
    <v-alert v-if="compte('A_VALORISER')" type="info" variant="tonal" density="compact" class="mb-4 no-print">
      {{ compte('A_VALORISER') }} bien(s) attendent leur valeur et leur date. Un bien durable (utilisé au-delà d'un exercice) est
      amortissable, quelle que soit sa valeur : « Valoriser » crée sa fiche d'amortissement et comptabilise l'entrée au bilan (débit du
      compte d'immobilisation, crédit 1013 « apport »). Un bien consommé dans l'exercice reste suivi à l'inventaire, sans écriture.
    </v-alert>

    <v-row class="mb-2 no-print">
      <v-col v-for="(s, cle) in STATUTS" :key="cle" cols="6" md="3">
        <v-card class="classroom-card pa-4" @click="filtreStatut = filtreStatut === cle ? 'TOUS' : (cle as string)">
          <div class="kpi-label">{{ s.titre }}</div>
          <div class="kpi-value">{{ compte(cle as string) }}</div>
        </v-card>
      </v-col>
      <v-col cols="6" md="3">
        <v-card class="classroom-card pa-4">
          <div class="kpi-label">Valeur immobilisée</div>
          <div class="kpi-value">{{ usd(totalImmobilise) }}</div>
        </v-card>
      </v-col>
    </v-row>

    <div class="d-flex flex-wrap ga-3 mb-4 no-print">
      <v-text-field v-model="recherche" prepend-inner-icon="mdi-magnify" label="Rechercher (code, désignation, emplacement)" hide-details clearable
        variant="outlined" density="comfortable" style="min-width: 260px; flex: 1" />
      <v-select v-model="filtreLieu" :items="['TOUS', ...lieux]" label="Emplacement" hide-details variant="outlined" density="comfortable" style="max-width: 240px" />
      <v-select v-model="filtreStatut" :items="[{ value: 'TOUS', title: 'Tous' }, ...Object.entries(STATUTS).map(([value, s]) => ({ value, title: s.titre }))]"
        label="Statut" hide-details variant="outlined" density="comfortable" style="max-width: 200px" />
    </div>

    <v-card class="classroom-card no-print">
      <v-data-table v-model="selection" :items="filtres" item-value="id" show-select select-strategy="all" :loading="chargement" items-per-page="50" density="comfortable"
        no-data-text="Aucun bien." hover class="table-biens" @click:row="clicLigne"
        :headers="[
          { title: 'Code', key: 'code' }, { title: 'Désignation', key: 'libelle' }, { title: 'Emplacement', key: 'emplacementNom' },
          { title: 'Catégorie', key: 'categorie' }, { title: 'Durée', key: 'dureeMois' }, { title: 'Valeur', key: 'valeurUsd', align: 'end' },
          { title: 'Amortissable', key: 'amortissable', sortable: false, align: 'center' },
          { title: 'Statut', key: 'statut' }, { title: '', key: 'actions', sortable: false, align: 'end' },
        ]">
        <template #[`item.code`]="{ item }"><code class="code-bien">{{ item.code }}</code></template>
        <template #[`item.emplacementNom`]="{ item }">
          <span v-if="item.emplacementNom" class="lieu"><v-icon :icon="ICONES_EMPLACEMENT[item.emplacementType ?? ''] ?? 'mdi-map-marker-outline'" size="16" />{{ item.emplacementNom }}</span>
          <span v-else class="text-medium-emphasis font-italic">{{ item.localisation ? `${item.localisation} (non affecté)` : 'Non affecté' }}</span>
        </template>
        <template #[`item.categorie`]="{ item }">
          <span v-if="horsImmo(item)" class="text-medium-emphasis">Hors immobilisations</span>
          <template v-else>{{ libCategorie(item.categorie) }}</template>
        </template>
        <template #[`item.dureeMois`]="{ item }">{{ horsImmo(item) ? '—' : duree(item.dureeMois) }}</template>
        <template #[`item.valeurUsd`]="{ item }">{{ item.valeurUsd == null ? '—' : usd(item.valeurUsd) }}</template>
        <template #[`item.amortissable`]="{ item }">
          <!-- Cochée : fiche d'amortissement et écriture ; décochée : suivi à l'inventaire sans écriture. -->
          <v-checkbox-btn class="case-amort" :model-value="caseCochee(item)" color="success" density="compact"
            :disabled="!caseModifiable(item) || caseEnCours !== null || bascule !== null"
            :aria-label="`${item.code} amortissable`"
            :title="caseModifiable(item) ? (caseCochee(item) ? 'Amortissable : décocher pour le suivre sans fiche' : 'Non amortissable : cocher pour créer sa fiche d\'amortissement')
              : (caseCochee(item) ? 'Amortissable (décision du comptable ou du DFIN)' : 'Non amortissable (décision du comptable ou du DFIN)')"
            @update:model-value="changerCase(item, !!$event)" />
        </template>
        <template #[`item.statut`]="{ item }">
          <div class="statut-bien">
            <v-chip size="small" variant="tonal" :color="STATUTS[item.statut].couleur"
              :prepend-icon="item.statut === 'IMMOBILISE' ? 'mdi-check-circle-outline' : item.statut === 'PETIT_MATERIEL' ? 'mdi-minus-circle-outline' : 'mdi-clock-outline'">
              {{ STATUTS[item.statut].titre }}
            </v-chip>
            <NuxtLink v-if="item.immobilisationReference" to="/patrimoine/immobilisations" class="fiche-lien"
              :title="`Fiche d'amortissement ${item.immobilisationReference}`">
              <v-icon icon="mdi-file-chart-outline" size="14" />{{ item.immobilisationReference }}
            </NuxtLink>
          </div>
        </template>
        <template #[`item.actions`]="{ item }">
          <div class="actions-bien">
          <v-btn icon size="small" variant="text" :aria-label="`Photos (${item.nbPhotos})`" @click="ouvrirPhotos(item)">
            <v-badge :content="item.nbPhotos" :model-value="item.nbPhotos > 0" color="primary" floating><v-icon icon="mdi-camera-outline" /></v-badge>
          </v-btn>
          <v-btn v-if="item.factureNom" size="small" variant="text" icon="mdi-file-document-check-outline" color="primary"
            :aria-label="`Voir la facture ${item.factureNom}`" :title="`Facture : ${item.factureNom}`" @click="voirFacture(item)" />
          <v-btn v-else-if="peutEcrire && item.statut !== 'A_VALORISER'" size="small" variant="text" icon="mdi-file-document-plus-outline"
            aria-label="Joindre la facture" title="Joindre la facture (image ou PDF)" @click="choisirFacture(item)" />
          <v-btn v-if="peutEcrire" size="small" variant="text" icon="mdi-map-marker-radius-outline" aria-label="Affecter à un emplacement"
            @click="affecter([item.id], item.emplacementId)" />
          <template v-if="peutEcrire && item.statut === 'A_VALORISER'">
            <v-btn size="small" variant="text" icon="mdi-pencil" aria-label="Corriger" @click="ouvrirCorrection(item)" />
            <v-btn size="small" color="primary" variant="tonal" @click="ouvrirValorisation(item)">Valoriser</v-btn>
          </template>
          </div>
        </template>
      </v-data-table>
    </v-card>

    <!-- Étiquettes à coller : imprimées seules (voir le style global plus bas). -->
    <div class="etiquettes">
      <div v-for="e in etiquettes" :key="e.code" class="etiquette">
        <img :src="e.qr" alt="">
        <div class="etiquette__texte">
          <div class="etiquette__societe">{{ parametresStore.parametres.nom }}</div>
          <div class="etiquette__code">{{ e.code }}</div>
          <div class="etiquette__libelle">{{ e.libelle }}</div>
          <div class="etiquette__lieu">{{ e.lieu }}</div>
        </div>
      </div>
    </div>

    <input ref="choixFacture" type="file" :accept="TYPES_FACTURE" hidden @change="factureChoisie">

    <v-dialog v-model="confirmation.ouvert" max-width="480">
      <v-card class="pa-2">
        <v-card-title class="font-weight-bold">
          {{ confirmation.versImmo ? 'Immobiliser ce bien ?' : 'Classer ce bien non amortissable ?' }}
        </v-card-title>
        <v-card-text>
          <p class="mb-2"><code>{{ confirmation.bien?.code }}</code> · {{ confirmation.bien?.libelle }} · {{ usd(confirmation.bien?.valeurUsd ?? 0) }}</p>
          <p v-if="confirmation.versImmo" class="text-body-2">
            Bien durable, utilisé au-delà d'un exercice : sa fiche d'amortissement est créée, l'acquisition est comptabilisée
            (débit du compte d'immobilisation, crédit 1013) et les dotations des mois écoulés sont passées.
          </p>
          <p v-else class="text-body-2">
            Bien consommé dans l'exercice : une pièce d'opérations diverses extourne son acquisition et les dotations déjà passées,
            puis sa fiche est retirée du registre. Il reste suivi à l'inventaire avec son code.
          </p>
        </v-card-text>
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" @click="confirmation.ouvert = false">Annuler</v-btn>
          <v-btn color="primary" variant="flat" @click="confirmerBascule">
            {{ confirmation.versImmo ? 'Immobiliser' : 'Classer non amortissable' }}
          </v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <v-dialog v-model="val.ouvert" max-width="560">
      <v-card class="pa-2">
        <v-card-title class="font-weight-bold">{{ val.lot.length > 1 ? `Valoriser ${val.lot.length} biens` : `Valoriser ${val.bien?.libelle}` }}</v-card-title>
        <v-card-text>
          <p v-if="val.lot.length > 1" class="text-body-2 text-medium-emphasis mb-4">
            Même valeur <strong>unitaire</strong>, même date et même fiche pour chacun ; une fiche d'amortissement et une pièce par bien.
            <br>{{ [...new Set(val.lot.map(b => b.libelle))].slice(0, 3).join(', ') }}{{ new Set(val.lot.map(b => b.libelle)).size > 3 ? '…' : '' }}
            <span v-if="val.enCours"> — {{ val.fait }} / {{ val.lot.length }}</span>
          </p>
          <p v-else class="text-body-2 text-medium-emphasis mb-4"><code>{{ val.bien?.code }}</code> · {{ val.bien?.localisation }}</p>
          <v-alert v-if="val.erreur" type="error" variant="tonal" density="compact" class="mb-3">{{ val.erreur }}</v-alert>
          <v-row dense>
            <v-col cols="12" sm="6"><v-text-field v-model.number="val.valeurUsd" type="number" min="0" label="Valeur d'acquisition (USD) *" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" sm="6"><v-text-field v-model="val.dateAcquisition" type="date" label="Date d'acquisition *" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" sm="6"><v-text-field v-model="val.dateMiseService" type="date" label="Mise en service (si différente)" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" sm="6"><v-select v-model="val.categorie" :items="CATEGORIES" label="Catégorie" variant="outlined" density="comfortable" :disabled="sousSeuil" /></v-col>
            <v-col cols="12" sm="6"><v-text-field v-model.number="val.dureeMois" type="number" min="1" label="Durée d'amortissement (mois)" variant="outlined" density="comfortable" :disabled="sousSeuil"
              :hint="`Taux linéaire : ${val.dureeMois ? (1200 / val.dureeMois).toFixed(2) : '—'} % par an`" persistent-hint /></v-col>
            <v-col cols="12" sm="6"><v-text-field v-model="val.fournisseur" label="Fournisseur" variant="outlined" density="comfortable" /></v-col>
            <v-col v-if="val.lot.length <= 1" cols="12"><v-text-field v-model="val.numeroSerie" label="N° de série" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12">
              <v-file-input v-model="val.facture" :accept="TYPES_FACTURE" label="Facture (image ou PDF)" variant="outlined" density="comfortable"
                prepend-icon="" prepend-inner-icon="mdi-file-document-outline" show-size clearable :multiple="false" :rules="[verifierFacture]"
                :hint="val.lot.length > 1 ? 'Jointe à chacun des biens du lot.' : 'Facultative ; elle peut aussi se joindre plus tard.'" persistent-hint />
            </v-col>
          </v-row>
          <v-alert v-if="lotMixte" :type="lotNonAmortissables ? 'warning' : 'info'" variant="tonal" density="compact" class="mb-2">
            Chaque bien suit sa case « Amortissable » de la liste :
            {{ val.lot.length - lotNonAmortissables }} amortissable(s), {{ lotNonAmortissables }} non amortissable(s).
          </v-alert>
          <v-alert v-else-if="!val.reclassement && !peutClasser" :type="val.durable ? 'info' : 'warning'" variant="tonal" density="compact" class="mb-2"
            :icon="val.durable ? 'mdi-chart-timeline-variant' : 'mdi-minus-circle-outline'">
            {{ val.durable ? 'Bien amortissable' : 'Bien non amortissable' }}, selon la case cochée par le comptable ou le DFIN.
          </v-alert>
          <v-switch v-else-if="!val.reclassement" v-model="val.durable" color="primary" density="compact" hide-details class="mb-2"
            label="Bien durable, utilisé au-delà d'un exercice (amortissable)" />
          <v-alert v-if="sousSeuil" type="info" variant="tonal" density="compact">
            Bien consommé dans l'exercice : non amortissable, sans fiche ni écriture (passé en charge à l'achat) ; il reste
            suivi avec son code et pourra être immobilisé plus tard.
          </v-alert>
          <v-alert v-if="val.reclassement && val.lot.length > 1" type="info" variant="tonal" density="compact" class="mb-2">
            Chaque bien garde la valeur et les dates saisies à sa valorisation ; seuls la catégorie, la durée et le fournisseur
            s'appliquent à tous.
          </v-alert>
          <v-alert v-else-if="val.valeurUsd && val.lot.length > 1" type="success" variant="tonal" density="compact">
            {{ val.lot.length }} fiches d'amortissement sur {{ duree(val.dureeMois) }} et {{ val.lot.length }} pièces d'acquisition :
            total {{ usd(val.valeurUsd * val.lot.length) }} au débit du compte d'immobilisation, crédit 1013.
          </v-alert>
          <v-alert v-else-if="val.valeurUsd" type="success" variant="tonal" density="compact">
            Fiche d'amortissement linéaire sur {{ duree(val.dureeMois) }} (prorata au jour de la mise en service) et pièce d'acquisition :
            débit du compte d'immobilisation, crédit 1013, {{ usd(val.valeurUsd) }}.
          </v-alert>
        </v-card-text>
        <v-card-actions><v-spacer /><v-btn variant="text" @click="val.ouvert = false">Annuler</v-btn>
          <v-btn color="primary" variant="flat" :loading="val.enCours" :disabled="!val.valeurUsd || !val.dateAcquisition || verifierFacture(val.facture) !== true" @click="valoriser">Valoriser</v-btn></v-card-actions>
      </v-card>
    </v-dialog>

    <v-dialog v-model="cor.ouvert" max-width="520">
      <v-card class="pa-2">
        <v-card-title class="font-weight-bold">Corriger le bien</v-card-title>
        <v-card-text>
          <v-text-field v-model="cor.libelle" label="Désignation" variant="outlined" density="comfortable" />
          <v-select v-model="cor.categorie" :items="CATEGORIES" label="Catégorie" variant="outlined" density="comfortable"
            @update:model-value="(c: Categorie) => cor.dureeMois = CATEGORIES.find(x => x.value === c)?.duree ?? cor.dureeMois" />
          <v-text-field v-model.number="cor.dureeMois" type="number" min="1" label="Durée d'amortissement proposée (mois)" variant="outlined" density="comfortable" />
          <v-text-field v-model="cor.localisation" label="Lieu relevé (fiche d'inventaire)" variant="outlined" density="comfortable"
            hint="L'affectation à un bureau, une chambre ou un appartement se fait avec le bouton « Affecter »." persistent-hint class="mb-2" />
          <v-text-field v-model="cor.etat" label="État" variant="outlined" density="comfortable" />
        </v-card-text>
        <v-card-actions><v-spacer /><v-btn variant="text" @click="cor.ouvert = false">Annuler</v-btn>
          <v-btn color="primary" variant="flat" @click="corriger">Enregistrer</v-btn></v-card-actions>
      </v-card>
    </v-dialog>

    <!-- Affectation à un emplacement -->
    <v-dialog v-model="aff.ouvert" max-width="520">
      <v-card class="pa-2">
        <v-card-title class="font-weight-bold">{{ aff.biens.length > 1 ? `Affecter ${aff.biens.length} biens` : 'Affecter le bien' }}</v-card-title>
        <v-card-text>
          <v-autocomplete v-model="aff.emplacementId" :items="optionsEmplacements" label="Emplacement (bureau, salle, chambre, appartement…)"
            clearable variant="outlined" density="comfortable" no-data-text="Aucun emplacement : créez-en dans Patrimoine › Emplacements.">
            <template #item="{ props: p, item }"><v-list-item v-bind="p" :prepend-icon="item.raw.icone" :subtitle="item.raw.subtitle" /></template>
          </v-autocomplete>
          <p class="text-caption text-medium-emphasis mb-0">Laissez vide pour retirer l'affectation. Une chambre ou un appartement de l'hôtellerie
            montre ensuite ses biens dans l'application d'hôtellerie (inventaire type du logement).</p>
        </v-card-text>
        <v-card-actions>
          <v-btn variant="text" to="/patrimoine/emplacements">Gérer les emplacements</v-btn>
          <v-spacer /><v-btn variant="text" @click="aff.ouvert = false">Annuler</v-btn>
          <v-btn color="primary" variant="flat" :loading="aff.enCours" @click="confirmerAffectation">Affecter</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <!-- Photos du bien -->
    <v-dialog v-model="det.ouvert" max-width="820" scrollable>
      <v-card v-if="det.bien" class="pa-2 detail-bien">
        <v-card-title class="d-flex align-center ga-2 font-weight-bold">
          <v-icon icon="mdi-package-variant-closed" color="primary" />{{ det.bien.libelle }}
          <v-spacer />
          <v-chip size="small" variant="tonal" :color="STATUTS[det.bien.statut].couleur">{{ STATUTS[det.bien.statut].titre }}</v-chip>
        </v-card-title>
        <v-card-subtitle><code>{{ det.bien.code }}</code></v-card-subtitle>
        <v-card-text>
          <div class="detail-grille">
            <div><span>Emplacement</span><strong>{{ det.bien.emplacementNom ?? det.bien.localisation ?? 'Non affecté' }}</strong></div>
            <div><span>Catégorie</span><strong>{{ horsImmo(det.bien) ? 'Hors immobilisations' : libCategorie(det.bien.categorie) }}</strong></div>
            <div><span>Amortissable</span><strong>{{ caseCochee(det.bien) ? 'Oui' : 'Non' }}</strong></div>
            <div><span>Durée d'amortissement</span><strong>{{ horsImmo(det.bien) ? '—' : duree(det.bien.dureeMois) }}</strong></div>
            <div><span>Valeur d'acquisition</span><strong>{{ det.bien.valeurUsd == null ? '—' : usd(det.bien.valeurUsd) }}</strong></div>
            <div><span>Date d'acquisition</span><strong>{{ dateFr(det.bien.dateAcquisition) }}</strong></div>
            <div><span>Mise en service</span><strong>{{ dateFr(det.bien.dateMiseService) }}</strong></div>
            <div v-if="peutEcrire" class="detail-etat"><span>État du bien</span>
              <div class="d-flex align-center ga-2">
                <v-combobox v-model="etatEdite" :items="ETATS" density="compact" variant="outlined" hide-details placeholder="État" />
                <v-btn size="small" color="primary" variant="flat" :loading="etatEnCours" :disabled="(etatEdite || null) === (det.bien.etat || null)"
                  @click="enregistrerEtat">Enregistrer</v-btn>
              </div>
            </div>
            <div v-else><span>État du bien</span><strong>{{ det.bien.etat || '—' }}</strong></div>
            <div v-if="det.bien.source"><span>Source</span><strong>{{ det.bien.source }}{{ det.bien.ligneSource ? ` · ligne ${det.bien.ligneSource}` : '' }}</strong></div>
            <div v-if="det.bien.immobilisationReference"><span>Fiche d'amortissement</span>
              <NuxtLink to="/patrimoine/immobilisations" class="fiche-lien"><v-icon icon="mdi-file-chart-outline" size="14" />{{ det.bien.immobilisationReference }}</NuxtLink></div>
          </div>

          <h4 class="detail-titre"><v-icon icon="mdi-camera-outline" size="18" />Photos ({{ det.bien.nbPhotos }})</h4>
          <v-progress-linear v-if="det.chargement" indeterminate color="primary" class="mb-2" />
          <div v-if="det.photos.length" class="photos">
            <div v-for="p in det.photos" :key="p.id" class="photo"><img :src="p.url" alt="Photo du bien" @click="det.grande = p.url"></div>
          </div>
          <p v-else-if="!det.chargement" class="text-medium-emphasis mb-0">Aucune photo.</p>
          <img v-if="det.grande" :src="det.grande" alt="Photo agrandie" class="photo-grande" @click="det.grande = null">

          <h4 class="detail-titre"><v-icon icon="mdi-file-document-outline" size="18" />Facture</h4>
          <template v-if="det.facture">
            <img v-if="det.facture.type.startsWith('image/')" :src="det.facture.url" :alt="`Facture ${det.bien.factureNom}`" class="detail-facture">
            <iframe v-else :src="det.facture.url" :title="`Facture ${det.bien.factureNom}`" class="detail-facture detail-facture--pdf" />
            <v-btn class="mt-2" size="small" variant="tonal" color="primary" prepend-icon="mdi-open-in-new" @click="voirFacture(det.bien)">
              Ouvrir {{ det.bien.factureNom }}
            </v-btn>
          </template>
          <p v-else-if="!det.chargement" class="text-medium-emphasis mb-0">Aucune facture jointe.</p>
        </v-card-text>
        <v-card-actions>
          <v-btn v-if="peutEcrire || det.bien.nbPhotos" variant="text" prepend-icon="mdi-camera-outline" @click="ouvrirPhotos(det.bien); det.ouvert = false">
            {{ peutEcrire ? 'Gérer les photos' : 'Photos' }}
          </v-btn>
          <v-spacer /><v-btn variant="text" @click="det.ouvert = false">Fermer</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <v-dialog v-model="ph.ouvert" max-width="760">
      <v-card class="pa-2">
        <v-card-title class="font-weight-bold">Photos · {{ ph.bien?.libelle }}</v-card-title>
        <v-card-subtitle><code>{{ ph.bien?.code }}</code></v-card-subtitle>
        <v-card-text>
          <div class="photos">
            <div v-for="p in ph.photos" :key="p.id" class="photo">
              <img :src="p.url" alt="Photo du bien" @click="ph.grande = p.url">
              <v-btn v-if="peutEcrire" icon="mdi-delete-outline" size="x-small" color="error" variant="flat" class="photo__retirer" aria-label="Retirer" @click="retirerPhoto(p.id)" />
            </div>
            <button v-if="peutEcrire" type="button" class="photo photo--ajout" :disabled="ph.enCours" @click="champPhoto?.click()">
              <v-progress-circular v-if="ph.enCours" indeterminate size="22" width="2" />
              <template v-else><v-icon icon="mdi-camera-plus-outline" size="28" /><span>Ajouter</span></template>
            </button>
          </div>
          <p v-if="!ph.photos.length && !peutEcrire" class="text-medium-emphasis mb-0">Aucune photo.</p>
          <input ref="champPhoto" type="file" accept="image/jpeg,image/png,image/webp" capture="environment" multiple hidden @change="envoyerPhotos">
          <img v-if="ph.grande" :src="ph.grande" alt="Photo agrandie" class="photo-grande" @click="ph.grande = null">
        </v-card-text>
        <v-card-actions><v-spacer /><v-btn variant="text" @click="ph.ouvert = false">Fermer</v-btn></v-card-actions>
      </v-card>
    </v-dialog>
  </div>
</template>

<style scoped>
.lieu { display: inline-flex; align-items: center; gap: 6px; }
.actions-bien { display: inline-flex; align-items: center; justify-content: flex-end; gap: 2px; white-space: nowrap; }
.photos { display: grid; grid-template-columns: repeat(auto-fill, minmax(130px, 1fr)); gap: 10px; }
.photo { position: relative; aspect-ratio: 1; border-radius: 14px; overflow: hidden; background: rgba(0, 0, 0, 0.04); border: 1px solid rgba(0, 0, 0, 0.08); }
.photo img { width: 100%; height: 100%; object-fit: cover; cursor: zoom-in; }
.photo__retirer { position: absolute; top: 6px; right: 6px; }
.photo--ajout { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 4px; cursor: pointer; font: inherit; font-weight: 600;
  color: rgb(var(--v-theme-primary)); border: 1.5px dashed rgba(var(--v-theme-primary), 0.5); background: rgba(var(--v-theme-primary), 0.05); }
.photo-grande { display: block; width: 100%; max-height: 70vh; object-fit: contain; margin-top: 14px; border-radius: 14px; cursor: zoom-out; }
.code-bien { font-size: 0.78rem; white-space: nowrap; }
.etiquettes { display: none; }
.case-amort { justify-content: center; }
.table-biens :deep(tbody tr) { cursor: pointer; }
.detail-grille { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 10px 18px; margin-bottom: 18px; }
.detail-grille > div { display: flex; flex-direction: column; gap: 2px; padding: 8px 12px; border-radius: 12px; background: rgba(var(--v-theme-on-surface), .04); }
.detail-grille span { font-size: .72rem; text-transform: uppercase; letter-spacing: .5px; opacity: .65; }
.detail-grille strong { font-size: .92rem; }
.detail-grille .fiche-lien { align-self: flex-start; }
.detail-etat { grid-column: span 2; }
@media (max-width: 600px) { .detail-etat { grid-column: auto; } }
.detail-titre { display: flex; align-items: center; gap: 6px; margin: 16px 0 8px; font-size: .95rem; }
.detail-facture { display: block; width: 100%; max-height: 60vh; object-fit: contain; border-radius: 12px; border: 1px solid rgba(var(--v-theme-on-surface), .12); background: #fff; }
.detail-facture--pdf { height: 60vh; }
.statut-bien { display: flex; flex-direction: column; align-items: flex-start; gap: 4px; padding: 4px 0; }
.fiche-lien { display: inline-flex; align-items: center; gap: 4px; padding: 1px 8px; border-radius: 999px; font-size: .72rem; font-weight: 600;
  white-space: nowrap; text-decoration: none; color: rgb(var(--v-theme-primary)); background: rgba(var(--v-theme-primary), .08);
  border: 1px solid rgba(var(--v-theme-primary), .2); }
.fiche-lien:hover { background: rgba(var(--v-theme-primary), .16); }
</style>

<style>
/* Impression des étiquettes seules : planche A4 de 4 colonnes, 46 × 22 mm. */
@media print {
  html.impression-etiquettes body * { visibility: hidden; }
  html.impression-etiquettes .etiquettes, html.impression-etiquettes .etiquettes * { visibility: visible; }
  html.impression-etiquettes .etiquettes {
    display: grid !important; position: absolute; left: 0; top: 0; width: 100%;
    grid-template-columns: repeat(4, 46mm); gap: 2mm; padding: 5mm;
  }
  .etiquette {
    display: flex; gap: 1.5mm; align-items: center; width: 46mm; height: 22mm; padding: 1.5mm; box-sizing: border-box;
    border: 0.2mm dashed #999; break-inside: avoid; color: #000; font-family: Arial, sans-serif; overflow: hidden;
  }
  .etiquette img { width: 18mm; height: 18mm; flex: none; }
  .etiquette__texte { min-width: 0; line-height: 1.15; }
  .etiquette__societe { font-size: 5pt; font-weight: 700; text-transform: uppercase; }
  .etiquette__code { font-size: 5.5pt; font-weight: 700; word-break: break-all; margin: 0.5mm 0; }
  .etiquette__libelle { font-size: 5.5pt; overflow: hidden; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; }
  .etiquette__lieu { font-size: 5pt; color: #444; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
}
</style>
