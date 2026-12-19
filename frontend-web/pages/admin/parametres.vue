<script setup lang="ts">
definePageMeta({ roles: ['ADMIN'] })

import { useParametresStore } from '~/stores/parametres'
import { MODELES_ENTETE, MODELE_ENTETE_DEFAUT, type ModeleEntete } from '~/composables/useModeleEntete'
import type { InformationsLiasse } from '~/composables/useLiasseFiscale'

const api = useApi()
const parametresStore = useParametresStore()

const loading = ref(true)
const saving = ref(false)
const erreur = ref('')
const succes = ref('')

const form = reactive({
  nom: '',
  nomComplet: '',
  slogan: '',
  adresse: '',
  telephone: '',
  email: '',
  rccm: '',
  idNat: '',
  nif: '',
  couleurPrimaire: '#15803D',
  modeleEntete: MODELE_ENTETE_DEFAUT as ModeleEntete,
  adresseServeur: '',
})

// ── Liasse fiscale OHADA (fiches R1 à R3, facultatives) ─────────────────
function liasseVide(): InformationsLiasse {
  return {
    pays: '', directionImpots: '', centreDepot: '', sigleUsuel: '', boitePostale: '', codePostal: '', ville: '',
    dateArreteComptes: '', exercicePrecedentClos: '', dureeExercicePrecedentMois: null,
    greffe: '', numeroRepertoireEntites: '', numeroCaisseSociale: '', codeImportateur: '', codeActivitePrincipale: '',
    activitePrincipale: '', personneContact: '', professionnelComptable: '', visaExpertComptable: '',
    etatsApprouvesAg: null, nomSignataire: '', qualiteSignataire: '', dateSignature: '', domiciliations: [],
    formeJuridique: '', regimeFiscal: null, paysSiege: null, nbEtablissementsPays: null, nbEtablissementsHorsPays: null,
    premiereAnneeExercice: null, controle: null, activites: [], dirigeants: [], administrateurs: [],
  }
}
const liasse = ref<InformationsLiasse>(liasseVide())

/** Fusionne la réponse du serveur (valeurs nulles) dans un formulaire aux champs tous définis. */
function versFormulaire(r: Partial<InformationsLiasse> | null): InformationsLiasse {
  const f = liasseVide() as Record<string, unknown>
  for (const [k, v] of Object.entries(r || {})) {
    if (v !== null && v !== undefined && k in f) f[k] = v
  }
  return f as unknown as InformationsLiasse
}

/** Chaînes vides → null ; lignes de liste entièrement vides retirées. */
function versServeur(l: InformationsLiasse) {
  const nettoyer = (o: Record<string, unknown>) => Object.fromEntries(Object.entries(o).map(([k, v]) => [
    k, typeof v === 'string' ? (v.trim() || null) : (v === '' ? null : v),
  ]))
  const nonVide = (o: Record<string, unknown>) => Object.values(o).some(v => v !== null && v !== undefined && v !== '')
  const corps = nettoyer({ ...l, domiciliations: [], activites: [], dirigeants: [], administrateurs: [] })
  for (const liste of ['domiciliations', 'activites', 'dirigeants', 'administrateurs'] as const) {
    corps[liste] = (l[liste] as unknown as Record<string, unknown>[]).map(nettoyer).filter(nonVide)
  }
  return corps
}

async function charger() {
  loading.value = true
  erreur.value = ''
  try {
    const [, infosLiasse] = await Promise.all([
      parametresStore.charger(),
      api<Partial<InformationsLiasse>>('/parametres/liasse'),
    ])
    liasse.value = versFormulaire(infosLiasse)
    form.nom = parametresStore.parametres.nom || ''
    form.nomComplet = parametresStore.parametres.nomComplet || ''
    form.slogan = parametresStore.parametres.slogan || ''
    form.adresse = parametresStore.parametres.adresse || ''
    form.telephone = parametresStore.parametres.telephone || ''
    form.email = parametresStore.parametres.email || ''
    form.rccm = parametresStore.parametres.rccm || ''
    form.idNat = parametresStore.parametres.idNat || ''
    form.nif = parametresStore.parametres.nif || ''
    form.couleurPrimaire = parametresStore.parametres.couleurPrimaire || '#15803D'
    form.modeleEntete = parametresStore.parametres.modeleEntete || MODELE_ENTETE_DEFAUT
    form.adresseServeur = parametresStore.parametres.adresseServeur || ''
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Impossible de charger les paramètres.')
  } finally {
    loading.value = false
  }
}
onMounted(charger)

// ── Panneaux du tableau de bord : IPR, INSS (CNSS), INPP, ONEM à payer à l'État ──
// Chaque bascule est enregistrée aussitôt (PUT /admin/panneaux-cotisations), indépendamment du formulaire ci-dessus.
type CleePanneau = 'ipr' | 'inss' | 'inpp' | 'onem'
const PANNEAUX_COTISATIONS: { cle: CleePanneau, titre: string, detail: string }[] = [
  { cle: 'ipr', titre: 'IPR', detail: "Impôt professionnel sur les rémunérations, versé à la DGI" },
  { cle: 'inss', titre: 'INSS (CNSS)', detail: 'Cotisations sociales, parts salariale et patronale' },
  { cle: 'inpp', titre: 'INPP', detail: 'Cotisation patronale de formation professionnelle' },
  { cle: 'onem', titre: 'ONEM', detail: "Cotisation patronale à l'Office national de l'emploi" },
]
const panneaux = reactive<Record<CleePanneau, boolean>>({ ipr: true, inss: true, inpp: true, onem: true })
const panneauxCharges = ref(false)
const panneauEnCours = ref<CleePanneau | null>(null)
// Faux : le module DRH › Paie est désactivé, le tableau de bord n'affiche aucun de ces panneaux.
const modulePaieActif = ref(true)
type ReglagePanneaux = Record<CleePanneau, boolean> & { modulePaieActif: boolean }
function appliquerPanneaux(r: ReglagePanneaux) {
  panneaux.ipr = r.ipr
  panneaux.inss = r.inss
  panneaux.inpp = r.inpp
  panneaux.onem = r.onem ?? true
  modulePaieActif.value = r.modulePaieActif
}
async function chargerPanneaux() {
  try {
    appliquerPanneaux(await api<ReglagePanneaux>('/admin/panneaux-cotisations'))
    panneauxCharges.value = true
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Impossible de charger l\'affichage des panneaux du tableau de bord.')
  }
}
onMounted(chargerPanneaux)

// ── Fiscalité fixe : montants mensuels IPR, INSS, INPP, ONEM fixés par l'administrateur ──
// Activée, les montants dus à l'État ne sont plus calculés depuis les bulletins de paie : chaque mois, à partir du
// mois choisi, vaut le montant fixe de chaque institution (PUT /admin/fiscalite-fixe).
interface FiscaliteFixe { actif: boolean, debutMois: number | null, debutAnnee: number | null, ipr: number | string, inss: number | string, inpp: number | string, onem: number | string }
const MOIS_FISCALITE = ['Janvier', 'Février', 'Mars', 'Avril', 'Mai', 'Juin', 'Juillet', 'Août', 'Septembre', 'Octobre', 'Novembre', 'Décembre']
  .map((title, i) => ({ title, value: i + 1 }))
const ANNEES_FISCALITE = Array.from({ length: 12 }, (_, i) => new Date().getFullYear() - 10 + i)
const MONTANTS_FISCALITE: { cle: 'ipr' | 'inss' | 'inpp' | 'onem', titre: string }[] = [
  { cle: 'ipr', titre: 'IPR (DGI)' }, { cle: 'inss', titre: 'INSS (CNSS)' }, { cle: 'inpp', titre: 'INPP' }, { cle: 'onem', titre: 'ONEM' },
]
const fiscalite = reactive<FiscaliteFixe>({ actif: false, debutMois: null, debutAnnee: null, ipr: 0, inss: 0, inpp: 0, onem: 0 })
const fiscaliteChargee = ref(false)
const fiscaliteEnCours = ref(false)
async function chargerFiscalite() {
  try {
    Object.assign(fiscalite, await api<FiscaliteFixe>('/admin/fiscalite-fixe'))
    fiscaliteChargee.value = true
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Impossible de charger la fiscalité fixe.')
  }
}
onMounted(chargerFiscalite)
function basculerFiscalite(valeur: boolean | null) {
  fiscalite.actif = !!valeur
  // Par défaut, les montants fixes sont dus à partir du mois en cours.
  if (fiscalite.actif && !fiscalite.debutMois) {
    const d = new Date()
    fiscalite.debutMois = d.getMonth() + 1
    fiscalite.debutAnnee = d.getFullYear()
  }
}
// ── Préfixe des matricules des agents (19/12/2026) : à définir avant la création des agents par la DRH ──
const prefixeMatricule = ref('')
const prefixeEnCours = ref(false)
watch(() => parametresStore.parametres.prefixeMatricule, v => { prefixeMatricule.value = v || '' }, { immediate: true })
async function enregistrerPrefixe() {
  prefixeEnCours.value = true
  erreur.value = ''
  succes.value = ''
  try {
    await api('/parametres/prefixe-matricule', { method: 'PUT', body: { prefixe: prefixeMatricule.value } })
    await parametresStore.charger()
    succes.value = `Préfixe du matricule enregistré : les prochains agents seront numérotés ${parametresStore.parametres.prefixeMatricule}-001, -002…`
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "Le préfixe du matricule n'a pas été enregistré.")
  } finally {
    prefixeEnCours.value = false
  }
}

async function enregistrerFiscalite() {
  fiscaliteEnCours.value = true
  erreur.value = ''
  succes.value = ''
  try {
    Object.assign(fiscalite, await api<FiscaliteFixe>('/admin/fiscalite-fixe', {
      method: 'PUT',
      body: { ...fiscalite, ipr: Number(fiscalite.ipr) || 0, inss: Number(fiscalite.inss) || 0, inpp: Number(fiscalite.inpp) || 0, onem: Number(fiscalite.onem) || 0 },
    }))
    succes.value = fiscalite.actif
      ? 'Fiscalité fixe enregistrée : les panneaux du tableau de bord utilisent désormais vos montants mensuels.'
      : 'Fiscalité fixe désactivée : les montants dus à l\'État sont de nouveau calculés depuis les bulletins de paie.'
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "La fiscalité fixe n'a pas été enregistrée.")
  } finally {
    fiscaliteEnCours.value = false
  }
}
async function basculerPanneau(cle: CleePanneau, valeur: boolean | null) {
  const precedent = panneaux[cle]
  panneaux[cle] = !!valeur
  panneauEnCours.value = cle
  erreur.value = ''
  succes.value = ''
  try {
    appliquerPanneaux(await api<ReglagePanneaux>('/admin/panneaux-cotisations', { method: 'PUT', body: { ...panneaux } }))
    const t = PANNEAUX_COTISATIONS.find(p => p.cle === cle)?.titre
    succes.value = `Panneau ${t} ${panneaux[cle] ? 'affiché' : 'masqué'} sur le tableau de bord.`
  } catch (e: any) {
    panneaux[cle] = precedent
    erreur.value = messageErreurApi(e, "L'affichage du panneau n'a pas été enregistré.")
  } finally {
    panneauEnCours.value = null
  }
}

async function enregistrer() {
  if (!form.nom.trim()) {
    erreur.value = 'Le nom de la société est obligatoire.'
    return
  }
  if (!estHexValide(form.couleurPrimaire)) {
    erreur.value = 'La couleur doit être un code hexadécimal valide (ex. #15803D).'
    return
  }
  saving.value = true
  erreur.value = ''
  succes.value = ''
  try {
    await api('/parametres', {
      method: 'PUT',
      body: {
        nom: form.nom, nomComplet: form.nomComplet || null, slogan: form.slogan || null,
        adresse: form.adresse || null, telephone: form.telephone || null,
        email: form.email || null, rccm: form.rccm || null, idNat: form.idNat || null, nif: form.nif || null,
        couleurPrimaire: form.couleurPrimaire,
        modeleEntete: form.modeleEntete,
        adresseServeur: form.adresseServeur.trim() || null,
      },
    })
    const enregistree = await api<Partial<InformationsLiasse>>('/parametres/liasse', {
      method: 'PUT',
      body: versServeur(liasse.value),
    })
    liasse.value = versFormulaire(enregistree)
    await parametresStore.charger()
    succes.value = 'Paramètres enregistrés.'
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "Échec de l'enregistrement.")
  } finally {
    saving.value = false
  }
}

// ── Couleur de marque ──────────────────────────────────────────────────
// Palette de depart proposee en raccourci ; l'utilisateur reste libre de
// saisir n'importe quel hex via le champ texte ou le selecteur natif.
const COULEURS_PREDEFINIES = [
  '#15803D', '#2563EB', '#4F46E5', '#7C3AED', '#DB2777',
  '#DC2626', '#EA580C', '#D97706', '#0891B2', '#0D9488',
]

function estHexValide(c: string) {
  return /^#[0-9A-Fa-f]{6}$/.test(c)
}

// Apercu en direct pendant la saisie (theme Vuetify + variable CSS), avant
// tout enregistrement — un hex incomplet en cours de frappe est simplement
// ignore plutot que d'appliquer une couleur invalide.
watch(() => form.couleurPrimaire, (c) => {
  if (estHexValide(c)) parametresStore.previsualiserCouleur(c)
})

// Si l'utilisateur quitte la page sans enregistrer, l'apercu ne doit pas
// rester applique ailleurs dans l'appli : on restaure la couleur reellement
// enregistree (no-op si l'enregistrement a reussi, puisque le store porte
// alors deja la meme valeur).
onBeforeUnmount(() => {
  parametresStore.previsualiserCouleur(parametresStore.parametres.couleurPrimaire || '#15803D')
  parametresStore.previsualiserModeleEntete(parametresStore.parametres.modeleEntete || MODELE_ENTETE_DEFAUT)
})

// ── Papier a en-tete des documents ─────────────────────────────────────
// Le modele choisi s'applique aux impressions des que l'on clique (apercu,
// comme la couleur) et aux PDF du serveur une fois enregistre.
watch(() => form.modeleEntete, m => parametresStore.previsualiserModeleEntete(m))

const apercuPdfEnCours = ref(false)
/** Papier a en-tete genere par le serveur avec le modele et la couleur affiches, meme non enregistres. */
async function apercuPdf() {
  const onglet = window.open('', '_blank')
  apercuPdfEnCours.value = true
  erreur.value = ''
  try {
    const params = new URLSearchParams({ type: 'GENERAL', orientation: 'PORTRAIT', nombrePages: '1', modele: form.modeleEntete })
    if (estHexValide(form.couleurPrimaire)) params.set('couleur', form.couleurPrimaire)
    const reponse = await api.raw<Blob>(`/papier-entete/pdf?${params}`, { responseType: 'blob' })
    const url = URL.createObjectURL(reponse._data as Blob)
    if (onglet) onglet.location.href = url
    else window.open(url, '_blank')
  } catch (e: any) {
    onglet?.close()
    erreur.value = messageErreurApi(e, "L'aperçu PDF n'a pas pu être généré.")
  } finally {
    apercuPdfEnCours.value = false
  }
}

// ── Logo ────────────────────────────────────────────────────────────────
const TYPES_AUTORISES = ['image/jpeg', 'image/jpg', 'image/png', 'image/webp', 'image/svg+xml']
const TAILLE_MAX_OCTETS = 5 * 1024 * 1024
const logoInput = ref<HTMLInputElement | null>(null)
const uploadingLogo = ref(false)

function declencherChoixLogo() {
  logoInput.value?.click()
}

async function onLogoChoisi(e: Event) {
  const input = e.target as HTMLInputElement
  const fichier = input.files?.[0]
  input.value = ''
  if (!fichier) return

  if (!TYPES_AUTORISES.includes(fichier.type)) {
    erreur.value = `Format non autorisé pour « ${fichier.name} ». Formats acceptés : JPEG, PNG, WEBP, SVG.`
    return
  }
  if (fichier.size > TAILLE_MAX_OCTETS) {
    erreur.value = `« ${fichier.name} » dépasse la taille maximale autorisée (5 Mo).`
    return
  }

  uploadingLogo.value = true
  erreur.value = ''
  succes.value = ''
  try {
    const formData = new FormData()
    formData.append('fichier', fichier)
    await api('/parametres/logo', { method: 'POST', body: formData })
    await parametresStore.charger()
    succes.value = 'Logo mis à jour.'
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "Échec de l'envoi du logo.")
  } finally {
    uploadingLogo.value = false
  }
}
</script>

<template>
  <div class="param-page">
    <CommunOngletsRubrique rubrique="configuration" />
    <div class="page-head">
      <div>
        <h1 class="page-title">Paramètres</h1>
        <p class="page-sub">Identité de l'entreprise : nom, logo et slogan affichés dans l'application</p>
      </div>
    </div>

    <!-- ── Aperçu ──────────────────────────────────────────── -->
    <div class="param-hero">
      <div class="param-hero__blob param-hero__blob--a" />
      <div class="param-hero__blob param-hero__blob--b" />
      <div class="param-hero__logo">
        <img v-if="parametresStore.parametres.logoUrl" :src="parametresStore.parametres.logoUrl" alt="Logo">
        <v-icon v-else icon="mdi-domain" size="26" color="white" />
      </div>
      <div class="param-hero__text">
        <p class="param-hero__nom">{{ form.nom || 'MBSC Finapp' }}</p>
        <p v-if="form.nomComplet" class="param-hero__complet">{{ form.nomComplet }}</p>
        <p v-if="form.slogan" class="param-hero__slogan">{{ form.slogan }}</p>
      </div>
    </div>

    <v-alert v-if="erreur" type="error" variant="tonal" rounded="lg" density="compact" class="mb-4" closable @click:close="erreur = ''">
      {{ erreur }}
    </v-alert>
    <v-alert v-if="succes" type="success" variant="tonal" rounded="lg" density="compact" class="mb-4" closable @click:close="succes = ''">
      {{ succes }}
    </v-alert>

    <div class="param-layout">
      <!-- ── Formulaire identite ─────────────────────────────── -->
      <div class="param-card">
        <p class="param-card__title">
          <v-icon icon="mdi-pencil-outline" size="16" class="mr-2" />
          Identité
        </p>

        <div v-if="loading" class="param-loading">
          <v-progress-circular indeterminate color="primary" size="24" />
        </div>

        <div v-else class="param-fields">
          <div class="param-field">
            <label class="param-label">Nom de la société *</label>
            <v-text-field v-model="form.nom" placeholder="ex: MBSC Finapp" hide-details="auto" />
          </div>
          <div class="param-field">
            <label class="param-label">Nom complet</label>
            <v-text-field
              v-model="form.nomComplet"
              placeholder="ex: Mines et Business Solutions Congo"
              hide-details="auto"
              hint="Si le nom ci-dessus est un sigle ou une abréviation"
              persistent-hint
            />
          </div>
          <div class="param-field">
            <label class="param-label">Slogan</label>
            <v-text-field v-model="form.slogan" placeholder="ex: La finance d'entreprise, simplement." hide-details="auto" />
          </div>
          <div class="param-field">
            <label class="param-label">Adresse</label>
            <v-text-field v-model="form.adresse" placeholder="ex: 12 Avenue du Commerce, Kinshasa/Gombe" hide-details="auto" />
          </div>
          <div class="param-field">
            <label class="param-label">Téléphone</label>
            <v-text-field v-model="form.telephone" placeholder="ex: +243 000 000 000" hide-details="auto" />
          </div>
          <div class="param-field">
            <label class="param-label">Email</label>
            <v-text-field
              v-model="form.email"
              placeholder="ex: contact@societe.com"
              hide-details="auto"
              hint="Plusieurs adresses possibles, séparées par « · »"
              persistent-hint
            />
          </div>
        </div>
      </div>

      <!-- ── Applications Android (26/11/2026) ──────────────────── -->
      <div class="param-card">
        <p class="param-card__title">
          <v-icon icon="mdi-cellphone-link" size="16" class="mr-2" />
          Applications Android
        </p>
        <div v-if="loading" class="param-loading">
          <v-progress-circular indeterminate color="primary" size="24" />
        </div>
        <div v-else class="param-fields">
          <div class="param-field">
            <label class="param-label">Adresse du serveur (URL ou IP)</label>
            <v-text-field
              v-model="form.adresseServeur"
              placeholder="ex: http://192.168.1.10 ou https://erp.exemple.com"
              hide-details="auto"
              hint="Adresse que les téléphones joignent (pas « localhost »). La page « À propos » en fait un QR, scanné au premier lancement de MBSC Finapp et de MBSC Logistique."
              persistent-hint
            />
          </div>
        </div>
      </div>

      <!-- ── Registre legal ──────────────────────────────────── -->
      <div class="param-card">
        <p class="param-card__title">
          <v-icon icon="mdi-bank-outline" size="16" class="mr-2" />
          Registre légal
        </p>

        <div v-if="loading" class="param-loading">
          <v-progress-circular indeterminate color="primary" size="24" />
        </div>

        <div v-else class="param-fields">
          <div class="param-field">
            <label class="param-label">RCCM</label>
            <v-text-field v-model="form.rccm" placeholder="ex: CD/LSH/RCCM/24-B-1162" hide-details="auto" />
          </div>
          <div class="param-field">
            <label class="param-label">ID. Nat</label>
            <v-text-field v-model="form.idNat" placeholder="ex: 05-B-0500-N49144X" hide-details="auto" />
          </div>
          <div class="param-field">
            <label class="param-label">NIF</label>
            <v-text-field v-model="form.nif" placeholder="ex: A2420976C" hide-details="auto" />
          </div>
        </div>
        <p class="param-registre-hint">
          Affichés sur le papier à en-tête des documents (PDF et impressions).
        </p>
      </div>

      <!-- ── Ressources humaines : préfixe du matricule ───── -->
      <div class="param-card">
        <p class="param-card__title">
          <v-icon icon="mdi-badge-account-horizontal-outline" size="16" class="mr-2" />
          Ressources humaines : préfixe du matricule
        </p>
        <v-alert v-if="!parametresStore.parametres.prefixeMatricule" type="warning" variant="tonal" density="compact" class="mb-3">
          Aucun préfixe défini : la DRH ne peut pas encore créer d'agent.
        </v-alert>
        <div class="d-flex flex-wrap align-center ga-3">
          <v-text-field v-model="prefixeMatricule" label="Préfixe" placeholder="ex: ABC" maxlength="10"
            variant="outlined" density="comfortable" hide-details="auto" style="max-width: 200px"
            @update:model-value="v => prefixeMatricule = (v || '').toUpperCase().replace(/[^A-Z0-9]/g, '')" />
          <v-btn color="primary" variant="tonal" :loading="prefixeEnCours" :disabled="prefixeMatricule.length < 2"
            @click="enregistrerPrefixe">Enregistrer le préfixe</v-btn>
          <span class="text-body-2 text-medium-emphasis">
            Matricule du prochain agent : <strong>{{ prefixeMatricule.length >= 2 ? prefixeMatricule + '-001' : '—' }}</strong> (numérotation suivie)
          </span>
        </div>
        <p class="param-registre-hint">
          2 à 10 lettres ou chiffres. À définir avant la création des agents ; un changement ne s'applique qu'aux agents créés
          ensuite (les matricules déjà attribués restent inchangés).
        </p>
      </div>

      <!-- ── Tableau de bord : cotisations à payer à l'État ───── -->
      <div class="param-card">
        <p class="param-card__title">
          <v-icon icon="mdi-view-dashboard-outline" size="16" class="mr-2" />
          Tableau de bord : impôts et cotisations sur salaires
        </p>
        <div v-if="!panneauxCharges" class="param-loading">
          <v-progress-circular indeterminate color="primary" size="24" />
        </div>
        <div v-else class="param-panneaux">
          <v-alert v-if="!modulePaieActif && !fiscalite.actif" type="info" variant="tonal" density="compact" rounded="lg" class="mb-2">
            Le module DRH › Paie est désactivé : ces panneaux ne s'afficheront qu'une fois le module activé
            (page Modules de l'administration), ou en mode fiscalité fixe (ci-dessous).
          </v-alert>
          <v-switch v-for="p in PANNEAUX_COTISATIONS" :key="p.cle" :model-value="panneaux[p.cle]" color="primary" inset
            density="compact" hide-details :loading="panneauEnCours === p.cle" :disabled="panneauEnCours !== null"
            @update:model-value="v => basculerPanneau(p.cle, v)">
            <template #label>
              <span class="param-panneau"><strong>{{ p.titre }}</strong><span>{{ p.detail }}</span></span>
            </template>
          </v-switch>
        </div>
        <p class="param-registre-hint">
          Montants dus à l'État calculés depuis les bulletins de paie validés (ou fixés ci-dessous), et dettes non réglées
          après l'échéance (le 15 du mois suivant). Visibles par le DFIN, le DA, le comptable, le DG, l'administrateur et le DRH.
        </p>
      </div>

      <!-- ── Fiscalité fixe ────────────────────────────────────── -->
      <div class="param-card">
        <p class="param-card__title">
          <v-icon icon="mdi-cash-lock" size="16" class="mr-2" />
          Fiscalité fixe
        </p>
        <div v-if="!fiscaliteChargee" class="param-loading">
          <v-progress-circular indeterminate color="primary" size="24" />
        </div>
        <div v-else class="param-fields">
          <v-switch :model-value="fiscalite.actif" color="primary" inset density="compact" hide-details
            @update:model-value="basculerFiscalite">
            <template #label>
              <span class="param-panneau"><strong>Mode fiscalité fixe</strong>
                <span>L'IPR, l'INSS, l'INPP et l'ONEM ne sont plus calculés : vous fixez le montant à payer chaque mois.</span></span>
            </template>
          </v-switch>
          <template v-if="fiscalite.actif">
            <div class="param-field">
              <label class="param-label">Dû à partir de</label>
              <div class="param-fiscalite-debut">
                <v-select v-model="fiscalite.debutMois" :items="MOIS_FISCALITE" placeholder="Mois" hide-details="auto" />
                <v-select v-model="fiscalite.debutAnnee" :items="ANNEES_FISCALITE" placeholder="Année" hide-details="auto" />
              </div>
            </div>
            <div v-for="m in MONTANTS_FISCALITE" :key="m.cle" class="param-field">
              <label class="param-label">{{ m.titre }} : montant mensuel</label>
              <v-text-field v-model="fiscalite[m.cle]" type="number" min="0" step="0.01" prefix="$" suffix="USD / mois"
                hide-details="auto" />
            </div>
          </template>
          <v-btn color="primary" variant="flat" :loading="fiscaliteEnCours" prepend-icon="mdi-content-save-outline"
            class="align-self-start" @click="enregistrerFiscalite">
            Enregistrer la fiscalité fixe
          </v-btn>
        </div>
        <p class="param-registre-hint">
          Chaque mois se règle par une note de versement par institution (DGI, CNSS, INPP, ONEM), créée depuis le panneau du
          tableau de bord par le comptable ou le DRH, puis vérifiée par le DFIN, validée par le DA et payée par la caisse.
          Les bulletins de paie restent calculés selon le code du travail. Un nouveau montant vaut pour les mois qui n'ont
          pas encore de note.
        </p>
      </div>

      <!-- ── Logo ────────────────────────────────────────────── -->
      <div class="param-card">
        <p class="param-card__title">
          <v-icon icon="mdi-image-outline" size="16" class="mr-2" />
          Logo
        </p>

        <div class="param-logo-preview">
          <img v-if="parametresStore.parametres.logoUrl" :src="parametresStore.parametres.logoUrl" alt="Logo actuel">
          <div v-else class="param-logo-preview__empty">
            <v-icon icon="mdi-image-off-outline" size="30" color="color-mix(in srgb, var(--color-primary) 40%, var(--ink-faint))" />
            <span>Aucun logo configuré</span>
          </div>
        </div>

        <v-btn
          variant="tonal"
          color="primary"
          block
          rounded="lg"
          class="mt-4"
          :loading="uploadingLogo"
          prepend-icon="mdi-upload-outline"
          @click="declencherChoixLogo"
        >
          {{ parametresStore.parametres.logoUrl ? 'Remplacer le logo' : 'Ajouter un logo' }}
        </v-btn>
        <input
          ref="logoInput"
          type="file"
          accept="image/jpeg,image/png,image/webp,image/svg+xml"
          class="param-hidden-input"
          @change="onLogoChoisi"
        >
        <p class="param-logo-hint">Formats acceptés : JPEG, PNG, WEBP, SVG (5 Mo max).</p>
        <p class="param-logo-hint">
          Logo de l'entreprise : il figure sur les en-têtes, factures, reçus et états imprimés. Le logo de l'application
          (barre, menu, connexion, icône du téléphone) reste celui de M-FINAPP.
        </p>
      </div>

      <!-- ── Couleur de marque ─────────────────────────────────── -->
      <div class="param-card">
        <p class="param-card__title">
          <v-icon icon="mdi-palette-outline" size="16" class="mr-2" />
          Couleur de l'interface
        </p>

        <div class="param-color-row">
          <label class="param-color-swatch" :style="{ background: estHexValide(form.couleurPrimaire) ? form.couleurPrimaire : '#e5e7eb' }">
            <input v-model="form.couleurPrimaire" type="color" class="param-color-native">
          </label>
          <v-text-field
            v-model="form.couleurPrimaire"
            placeholder="#15803D"
            hide-details="auto"
            maxlength="7"
          />
        </div>

        <div class="param-color-presets">
          <button
            v-for="c in COULEURS_PREDEFINIES"
            :key="c"
            type="button"
            class="param-color-preset"
            :class="{ 'is-active': form.couleurPrimaire.toLowerCase() === c.toLowerCase() }"
            :style="{ background: c }"
            :title="c"
            @click="form.couleurPrimaire = c"
          />
        </div>

        <p class="param-logo-hint">
          S'applique aux boutons, liens et accents dans toute l'application, ainsi qu'à tous les documents imprimés et PDF.
        </p>
      </div>

      <!-- ── Papier a en-tete ──────────────────────────────────── -->
      <div class="param-card param-card--large">
        <div class="param-entete-tete">
          <p class="param-card__title mb-0">
            <v-icon icon="mdi-file-document-outline" size="16" class="mr-2" />
            Papier à en-tête des documents
          </p>
          <v-btn
            variant="tonal"
            color="primary"
            rounded="lg"
            prepend-icon="mdi-file-pdf-box"
            :loading="apercuPdfEnCours"
            @click="apercuPdf"
          >
            Aperçu PDF
          </v-btn>
        </div>
        <p class="param-entete-intro">
          Le modèle choisi et la couleur ci-dessus habillent tous les documents : PDF (papier à en-tête, ordres de mission,
          budgets) et impressions depuis le navigateur (états financiers, notes de frais, factures…).
        </p>
        <div class="param-entete-grille" role="radiogroup" aria-label="Modèle de papier à en-tête">
          <button
            v-for="m in MODELES_ENTETE"
            :key="m.value"
            type="button"
            role="radio"
            class="param-entete-choix"
            :class="{ 'is-active': form.modeleEntete === m.value }"
            :aria-checked="form.modeleEntete === m.value"
            @click="form.modeleEntete = m.value"
          >
            <ParametresApercuEntete
              :modele="m.value"
              :couleur="estHexValide(form.couleurPrimaire) ? form.couleurPrimaire : '#15803D'"
              :nom="form.nom"
              :logo-url="parametresStore.parametres.logoUrl"
            />
            <span class="param-entete-choix__titre">
              <v-icon v-if="form.modeleEntete === m.value" icon="mdi-check-circle" size="16" color="primary" />
              {{ m.titre }}
            </span>
            <span class="param-entete-choix__desc">{{ m.description }}</span>
          </button>
        </div>
      </div>
    </div>

    <!-- ── Liasse fiscale OHADA ───────────────────────────────── -->
    <div class="param-card param-liasse mt-5">
      <p class="param-card__title">
        <v-icon icon="mdi-file-table-outline" size="16" class="mr-2" />
        Liasse fiscale OHADA – fiches R1 à R3 (facultatif)
      </p>
      <p class="param-entete-intro">
        Ces renseignements remplissent la page de garde et les fiches R1, R2 et R3 du classeur des états financiers.
        Tous sont facultatifs : une case vide reste vide. La fiche R4 se coche seule d'après les notes renseignées.
      </p>
      <div v-if="loading" class="param-loading">
        <v-progress-circular indeterminate color="primary" size="24" />
      </div>
      <ParametresLiasseFiscale v-else v-model="liasse" />
    </div>

    <v-btn
      color="primary"
      block
      rounded="lg"
      elevation="0"
      size="large"
      class="param-save-btn mt-5"
      :loading="saving"
      :disabled="loading"
      prepend-icon="mdi-content-save-outline"
      @click="enregistrer"
    >
      Enregistrer
    </v-btn>
  </div>
</template>

<style scoped>
.param-page { max-width: 960px; margin: 0 auto; padding-bottom: 48px; }

/* ── Aperçu ──────────────────────────────────────────────── */
.param-hero {
  position: relative;
  overflow: hidden;
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 24px 28px;
  background: radial-gradient(120% 120% at 0% 0%, rgba(255,255,255,0.18), transparent 45%), radial-gradient(80% 120% at 100% 100%, rgba(99,102,241,0.55), transparent 60%), linear-gradient(135deg, var(--color-primary) 0%, color-mix(in srgb, var(--color-primary) 60%, #0f766e) 55%, color-mix(in srgb, var(--color-primary) 35%, #1e3a8a) 100%);
  border-radius: 20px;
  margin-bottom: 24px;
}
.param-hero__blob { position: absolute; border-radius: 50%; background: rgba(255,255,255,0.08); pointer-events: none; }
.param-hero__blob--a { width: 180px; height: 180px; top: -50px; right: -50px; }
.param-hero__blob--b { width: 100px; height: 100px; bottom: -30px; left: -20px; }

.param-hero__logo {
  position: relative; z-index: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 56px; height: 56px;
  border-radius: 14px;
  background: rgba(255,255,255,0.18);
  backdrop-filter: blur(6px);
  border: 1px solid rgba(255,255,255,0.22);
  flex-shrink: 0;
  overflow: hidden;
}
.param-hero__logo img { width: 100%; height: 100%; object-fit: contain; padding: 6px; }

.param-hero__text { position: relative; z-index: 1; min-width: 0; }
.param-hero__nom { font-size: 1.3rem; font-weight: 800; color: #fff; margin: 0; letter-spacing: -0.3px; }
.param-hero__complet { font-size: 0.82rem; color: rgba(255,255,255,0.78); margin: 2px 0 0; }
.param-hero__slogan { font-size: 0.82rem; color: rgba(255,255,255,0.65); margin: 4px 0 0; font-style: italic; }

/* ── Layout ──────────────────────────────────────────────── */
.param-layout { display: grid; grid-template-columns: 1fr 1fr; gap: 20px; }
@media (max-width: 760px) { .param-layout { grid-template-columns: 1fr; } }

.param-card { background: var(--surface); border: 1px solid var(--hairline); border-radius: 18px; padding: 22px; }
.param-card__title {
  display: flex; align-items: center;
  font-size: 0.78rem; font-weight: 700; letter-spacing: 0.4px; text-transform: uppercase;
  color: var(--ink-faint); margin: 0 0 18px; padding-bottom: 14px; border-bottom: 1px solid var(--hairline);
}

.param-loading { display: flex; justify-content: center; padding: 32px 0; }

.param-fields { display: flex; flex-direction: column; gap: 16px; margin-bottom: 20px; }
.param-field { display: flex; flex-direction: column; gap: 6px; }
.param-label { font-size: 0.8125rem; font-weight: 600; color: var(--ink-2); }
.param-save-btn { height: 50px !important; font-size: 0.9375rem !important; font-weight: 600 !important; }

/* ── Logo ────────────────────────────────────────────────── */
.param-logo-preview {
  display: flex; align-items: center; justify-content: center;
  height: 140px;
  border: 1.5px dashed var(--hairline);
  border-radius: 14px;
  background: var(--surface-2);
  overflow: hidden;
}
.param-logo-preview img { max-width: 100%; max-height: 100%; object-fit: contain; padding: 12px; }
.param-logo-preview__empty {
  display: flex; flex-direction: column; align-items: center; gap: 8px;
  color: #d1d5db; font-size: 0.8rem;
}
.param-hidden-input { display: none; }
.param-logo-hint { font-size: 0.75rem; color: var(--ink-faint); margin: 10px 0 0; text-align: center; }
.param-registre-hint { font-size: 0.75rem; color: var(--ink-faint); margin: 14px 0 0; }
.param-panneaux { display: grid; gap: 6px; }
.param-panneau { display: grid; line-height: 1.25; }
.param-panneau span { font-size: 0.78rem; color: var(--ink-soft); }
.param-fiscalite-debut { display: grid; grid-template-columns: 1.4fr 1fr; gap: 10px; }

/* ── Couleur de marque ───────────────────────────────────── */
.param-color-row { display: flex; align-items: center; gap: 12px; margin-bottom: 16px; }
.param-color-swatch {
  position: relative;
  width: 44px; height: 44px;
  flex-shrink: 0;
  border-radius: 12px;
  border: 1.5px solid var(--hairline);
  overflow: hidden;
  cursor: pointer;
}
.param-color-native {
  position: absolute;
  inset: -4px;
  width: calc(100% + 8px);
  height: calc(100% + 8px);
  border: none;
  padding: 0;
  cursor: pointer;
}
.param-color-presets { display: flex; flex-wrap: wrap; gap: 10px; }
.param-color-preset {
  width: 28px; height: 28px;
  border-radius: 50%;
  border: 2px solid #fff;
  outline: 1.5px solid #e5e7eb;
  cursor: pointer;
  padding: 0;
  transition: transform 0.12s ease, outline-color 0.12s ease;
}
.param-color-preset:hover { transform: scale(1.12); }
.param-card--large { grid-column: 1 / -1; }
.param-entete-tete { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; margin-bottom: 8px; }
.param-entete-intro { font-size: 0.8125rem; color: var(--ink-soft); margin: 0 0 16px; }
.param-entete-grille { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(140px, 100%), 1fr)); gap: 14px; }
.param-entete-choix {
  display: flex; flex-direction: column; gap: 6px; text-align: left; padding: 10px; border-radius: 12px;
  border: 2px solid var(--hairline); background: var(--surface-2); cursor: pointer; font: inherit; transition: border-color 0.15s, background 0.15s;
}
.param-entete-choix:hover { border-color: #9ca3af; }
.param-entete-choix:focus-visible { outline: 2px solid var(--color-primary); outline-offset: 2px; }
.param-entete-choix.is-active { border-color: var(--color-primary); background: var(--color-primary-lighter); }
.param-entete-choix__titre { display: flex; align-items: center; gap: 4px; font-size: 0.875rem; font-weight: 700; color: var(--ink); margin-top: 4px; }
.param-entete-choix__desc { font-size: 0.75rem; color: var(--ink-soft); line-height: 1.35; }
.param-color-preset.is-active { outline: 2px solid #111827; outline-offset: 1px; }
</style>
