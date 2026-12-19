<script setup lang="ts">
definePageMeta({ module: 'DRH_PERSONNEL' })

interface Employe {
  id: number
  matricule: string
  nomComplet: string
  categorie: string | null
  poste: string | null
  affectation: string | null
  email: string | null
  telephone: string | null
  dateEmbauche: string | null
  dateNaissance: string | null
  salaireBaseUsd: number
  situationFamiliale: string | null
  nombreEnfants: number
  diplome: string | null
  ancienneteAnnees: number
  rendementPct: number | null
  conforme: boolean
  superviseur: boolean
  expatrie: boolean
  actif: boolean
  /** Compte de rémunérations dues de l'agent (422111…), ouvert par le serveur à la création, jamais saisi. */
  compteRemuneration: string | null
  /** Compte 272… du prêt de l'agent, crédité par la retenue de prêt (à défaut 2728). */
  comptePret: string | null
  /** Compte d'avances de l'agent (42111…, sous 4211), ouvert par le serveur à la création (audit DRH, D-06). */
  compteAvance?: string | null
  /** Une photo d'identité (type passeport) est enregistrée. */
  aPhoto?: boolean
  /** Compte utilisateur rattaché à l'agent (null = aucun). */
  utilisateurId?: number | null
}

interface UtilisateurLiable {
  id: number
  identifiant: string
  prenom: string | null
  nom: string | null
  telephone: string | null
  emailNotification: string | null
  fonction: string | null
  affectation: string | null
  actif: boolean
  employeId: number | null
}

interface LignePaie {
  bulletinId: number
  mois: number
  annee: number
  statut: string
  salaireNet: number | null
  netFc: number | null
  notePaie: string | null
  payee: boolean
  datePaiement: string | null
}
interface HistoriquePaie { nombrePaiements: number, totalPaye: number, bulletins: LignePaie[] }

const MOIS = ['Janvier', 'Février', 'Mars', 'Avril', 'Mai', 'Juin', 'Juillet', 'Août', 'Septembre', 'Octobre', 'Novembre', 'Décembre']

const SITUATIONS = [
  { value: 'CELIBATAIRE', title: 'Célibataire' },
  { value: 'MARIE', title: 'Marié(e)' },
  { value: 'DIVORCE', title: 'Divorcé(e)' },
  { value: 'VEUF', title: 'Veuf/Veuve' },
]

const api = useApi()
const auth = useAuthStore()
const canWrite = computed(() => auth.hasAnyRole(['RESP_DRH']))
const parametresStore = useParametresStore()

// ── Compte utilisateur rattaché (19/12/2026) : choisir un utilisateur reprend ses données dans la fiche ──
const utilisateurs = ref<UtilisateurLiable[]>([])
const nomUtilisateur = (u: UtilisateurLiable) => `${u.prenom ?? ''} ${u.nom ?? ''}`.trim() || u.identifiant
const utilisateurDe = (id: number | null | undefined) => utilisateurs.value.find(u => u.id === id) ?? null
/** Comptes proposés : libres, ou déjà rattachés à l'agent en cours de modification. */
const utilisateursProposes = computed(() => utilisateurs.value
  .filter(u => u.employeId === null || u.employeId === editing.value?.id)
  .map(u => ({ value: u.id, title: `${nomUtilisateur(u)} — ${u.identifiant}${u.fonction ? ' (' + u.fonction + ')' : ''}` })))
async function chargerUtilisateurs() {
  if (!canWrite.value) return
  utilisateurs.value = await api<UtilisateurLiable[]>('/drh/employes/utilisateurs').catch(() => [])
}
function reprendreUtilisateur(id: number | null) {
  form.utilisateurId = id
  const u = utilisateurDe(id)
  if (!u) return
  form.nomComplet = nomUtilisateur(u)
  if (u.telephone) form.telephone = u.telephone
  const mail = u.emailNotification || (u.identifiant.includes('@') ? u.identifiant : '')
  if (mail) form.email = mail
  if (u.fonction) form.poste = u.fonction
  if (u.affectation) form.affectation = u.affectation
}

// ── Photo d'identité (facultative), servie avec le jeton : chargée en blob puis affichée par URL locale ──
const photos = reactive<Record<number, string>>({})
async function chargerPhoto(e: Employe) {
  if (!e.aPhoto || photos[e.id]) return
  try {
    const blob = await api<Blob>(`/drh/employes/${e.id}/photo`, { responseType: 'blob' })
    photos[e.id] = URL.createObjectURL(blob)
  } catch { /* photo illisible : on affiche les initiales */ }
}
function oublierPhoto(id: number) {
  if (photos[id]) { URL.revokeObjectURL(photos[id]); delete photos[id] }
}
const initiales = (nom: string) => nom.split(/\s+/).filter(Boolean).slice(0, 2).map(m => m[0]!.toUpperCase()).join('')

const photoFichier = ref<File | null>(null)
const photoApercu = ref<string | null>(null)
const photoRetiree = ref(false)
const photoInput = ref<HTMLInputElement | null>(null)
function reinitialiserPhoto() {
  if (photoApercu.value) URL.revokeObjectURL(photoApercu.value)
  photoFichier.value = null
  photoApercu.value = null
  photoRetiree.value = false
}
function choisirPhoto(ev: Event) {
  const f = (ev.target as HTMLInputElement).files?.[0]
  ;(ev.target as HTMLInputElement).value = ''
  if (!f) return
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(f.type)) { erreur.value = 'Format non autorisé. Formats acceptés : JPEG, PNG, WEBP.'; return }
  if (f.size > 5 * 1024 * 1024) { erreur.value = 'La photo dépasse la taille maximale autorisée (5 Mo).'; return }
  reinitialiserPhoto()
  photoFichier.value = f
  photoApercu.value = URL.createObjectURL(f)
}
function retirerPhoto() {
  reinitialiserPhoto()
  photoRetiree.value = true
}
const photoFormulaire = computed(() => {
  if (photoApercu.value) return photoApercu.value
  if (photoRetiree.value || !editing.value) return null
  return photos[editing.value.id] ?? null
})

// ── Fiche détaillée (clic sur une ligne), imprimable, avec le nombre de paiements ──
const detailDialog = ref(false)
const detail = ref<Employe | null>(null)
const historique = ref<HistoriquePaie | null>(null)
const chargementDetail = ref(false)
const dateImpression = ref('')
async function ouvrirDetail(e: Employe) {
  detail.value = e
  historique.value = null
  detailDialog.value = true
  chargerPhoto(e)
  chargerDocuments(e.id)
  chargementDetail.value = true
  try {
    historique.value = await api<HistoriquePaie>(`/drh/employes/${e.id}/paiements`)
  } catch (err: any) {
    erreur.value = messageErreurApi(err, "Impossible de charger l'historique de paie.")
  } finally {
    chargementDetail.value = false
  }
}
// ── Documents de l'agent (contrat, CV, aptitude physique…), PDF ou image : affichables et téléchargeables ──
interface DocumentEmploye {
  id: number
  type: string
  typeLibelle: string
  libelle: string | null
  nomFichier: string
  typeMime: string
  taille: number
  dateAjout: string
  ajoutePar: string | null
}
const dialogues = useDialogues()
const documents = ref<DocumentEmploye[]>([])
const typesDocuments = ref<{ value: string, title: string }[]>([])
const nouveauDocType = ref('CONTRAT')
const nouveauDocLibelle = ref('')
const documentInput = ref<HTMLInputElement | null>(null)
const envoiDocument = ref(false)
const apercu = ref<{ doc: DocumentEmploye, url: string } | null>(null)
async function chargerDocuments(id: number) {
  documents.value = []
  if (!typesDocuments.value.length) {
    const t = await api<Record<string, string>>('/drh/employes/documents/types').catch(() => ({}))
    typesDocuments.value = Object.entries(t).map(([value, title]) => ({ value, title }))
  }
  documents.value = await api<DocumentEmploye[]>(`/drh/employes/${id}/documents`).catch(() => [])
}
async function ajouterDocument(ev: Event) {
  const input = ev.target as HTMLInputElement
  const f = input.files?.[0]
  input.value = ''
  if (!f || !detail.value) return
  if (!['application/pdf', 'image/jpeg', 'image/png', 'image/webp'].includes(f.type)) { erreur.value = 'Format non autorisé. Formats acceptés : PDF, JPEG, PNG, WEBP.'; return }
  envoiDocument.value = true
  erreur.value = ''
  try {
    // 3 Mo au plus : une image plus lourde est compressée ici (qualité gardée au plus haut possible) ; un PDF est refusé.
    let fichier: Blob = f
    if (f.size > TAILLE_MAX_DOCUMENT) {
      if (f.type === 'application/pdf') {
        erreur.value = 'Le PDF dépasse 3 Mo. Réduisez-le (impression en PDF, scan en qualité standard) avant de le joindre.'
        return
      }
      fichier = await compresserImage(f)
    }
    const fd = new FormData()
    fd.append('type', nouveauDocType.value)
    if (nouveauDocLibelle.value.trim()) fd.append('libelle', nouveauDocLibelle.value.trim())
    fd.append('fichier', fichier, f.name)
    await api(`/drh/employes/${detail.value.id}/documents`, { method: 'POST', body: fd })
    nouveauDocLibelle.value = ''
    await chargerDocuments(detail.value.id)
  } catch (e: any) {
    erreur.value = e instanceof Error && !('data' in e) ? e.message : messageErreurApi(e, "Le document n'a pas pu être ajouté.")
  } finally {
    envoiDocument.value = false
  }
}
async function blobDocument(d: DocumentEmploye) {
  return await api<Blob>(`/drh/employes/${detail.value!.id}/documents/${d.id}`, { responseType: 'blob' })
}
async function afficherDocument(d: DocumentEmploye) {
  try {
    const blob = await blobDocument(d)
    fermerApercu()
    apercu.value = { doc: d, url: URL.createObjectURL(new Blob([blob], { type: d.typeMime })) }
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "Impossible d'ouvrir le document.")
  }
}
function fermerApercu() {
  if (apercu.value) URL.revokeObjectURL(apercu.value.url)
  apercu.value = null
}
async function telechargerDocument(d: DocumentEmploye) {
  try {
    const url = URL.createObjectURL(await blobDocument(d))
    const a = document.createElement('a')
    a.href = url
    a.download = d.nomFichier
    document.body.appendChild(a)
    a.click()
    a.remove()
    URL.revokeObjectURL(url)
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Impossible de télécharger le document.')
  }
}
async function supprimerDocument(d: DocumentEmploye) {
  const ok = await dialogues.confirmer({
    titre: 'Retirer ce document ?',
    message: `${d.typeLibelle}${d.libelle ? ' — ' + d.libelle : ''} (${d.nomFichier}) sera supprimé de la fiche de l'agent.`,
    bouton: 'Retirer',
    nature: 'danger',
    icone: 'mdi-file-remove-outline',
  })
  if (!ok || !detail.value) return
  try {
    await api(`/drh/employes/${detail.value.id}/documents/${d.id}`, { method: 'DELETE' })
    await chargerDocuments(detail.value.id)
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "Le document n'a pas pu être retiré.")
  }
}
const TAILLE_MAX_DOCUMENT = 3 * 1024 * 1024
/**
 * Compresse une image sous 3 Mo en gardant la meilleure qualité possible : JPEG de qualité 0,92 puis décroissante
 * (jusqu'à 0,6), et réduction des dimensions par paliers de 15 % seulement si cela ne suffit pas.
 */
async function compresserImage(f: File): Promise<Blob> {
  const image = await createImageBitmap(f)
  let largeur = image.width
  let hauteur = image.height
  const toile = document.createElement('canvas')
  for (let essai = 0; essai < 12; essai++) {
    toile.width = largeur
    toile.height = hauteur
    const ctx = toile.getContext('2d')!
    ctx.fillStyle = '#fff' // fond blanc pour les PNG transparents
    ctx.fillRect(0, 0, largeur, hauteur)
    ctx.drawImage(image, 0, 0, largeur, hauteur)
    for (const qualite of [0.92, 0.85, 0.78, 0.7, 0.6]) {
      const blob = await new Promise<Blob | null>(r => toile.toBlob(r, 'image/jpeg', qualite))
      if (blob && blob.size <= TAILLE_MAX_DOCUMENT) {
        image.close()
        return blob
      }
    }
    largeur = Math.round(largeur * 0.85)
    hauteur = Math.round(hauteur * 0.85)
  }
  image.close()
  throw new Error("L'image n'a pas pu être compressée sous 3 Mo.")
}
/** Titre affiché : la précision (avec majuscule) pour « Autre document », sinon le type. */
const titreDocument = (d: DocumentEmploye) => d.type === 'AUTRE' && d.libelle ? d.libelle.charAt(0).toUpperCase() + d.libelle.slice(1) : d.typeLibelle
const iconeDocument = (t: string) => t === 'application/pdf' ? 'mdi-file-pdf-box' : 'mdi-file-image-outline'

const tailleLisible = (o: number) => o < 1024 * 1024 ? `${Math.max(1, Math.round(o / 1024))} Ko` : `${(o / 1024 / 1024).toFixed(1)} Mo`

function clicLigne(_: Event, ligne: { item: Employe }) {
  ouvrirDetail(ligne.item)
}
function imprimerFiche() {
  dateImpression.value = new Date().toLocaleString('fr-FR', { dateStyle: 'medium', timeStyle: 'short' })
  nextTick(() => window.print())
}
const libelleStatut = (s: string) => ({ BROUILLON: 'Brouillon', VALIDE: 'Validé', ANNULE: 'Annulé' } as Record<string, string>)[s] ?? s

const loading = ref(false)
const saving = ref(false)
const exportEnCours = ref(false)
const erreur = ref('')
const succes = ref('')
const recherche = ref('')
const employes = ref<Employe[]>([])
const dialog = ref(false)
const editing = ref<Employe | null>(null)

const formVide = () => ({
  nomComplet: '', categorie: '', poste: '', affectation: '', email: '', telephone: '',
  dateEmbauche: new Date().toISOString().slice(0, 10),
  dateNaissance: '' as string | null,
  salaireBaseUsd: null as number | null,
  situationFamiliale: 'CELIBATAIRE',
  nombreEnfants: 0, diplome: '', ancienneteAnnees: 0, rendementPct: null as number | null,
  conforme: true, superviseur: false, expatrie: false,
  utilisateurId: null as number | null,
})
const form = reactive(formVide())

async function charger() {
  loading.value = true
  erreur.value = ''
  try {
    employes.value = await api<Employe[]>('/drh/employes', { params: recherche.value ? { q: recherche.value } : {} })
    employes.value.forEach(chargerPhoto)
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Impossible de charger la liste des employés.')
  } finally {
    loading.value = false
  }
}
onMounted(() => { charger(); chargerUtilisateurs(); parametresStore.charger() })
let rechercheTimer: ReturnType<typeof setTimeout> | null = null
watch(recherche, () => {
  if (rechercheTimer) clearTimeout(rechercheTimer)
  rechercheTimer = setTimeout(charger, 350)
})

function ouvrirAjout() {
  editing.value = null
  Object.assign(form, formVide())
  reinitialiserPhoto()
  erreur.value = ''
  dialog.value = true
}

function ouvrirEdition(e: Employe) {
  editing.value = e
  Object.assign(form, {
    nomComplet: e.nomComplet, categorie: e.categorie ?? '', poste: e.poste ?? '', affectation: e.affectation ?? '',
    email: e.email ?? '', telephone: e.telephone ?? '', dateEmbauche: e.dateEmbauche ?? '',
    dateNaissance: e.dateNaissance ?? '',
    salaireBaseUsd: e.salaireBaseUsd, situationFamiliale: e.situationFamiliale ?? 'CELIBATAIRE',
    nombreEnfants: e.nombreEnfants, diplome: e.diplome ?? '', ancienneteAnnees: e.ancienneteAnnees,
    rendementPct: e.rendementPct, conforme: e.conforme, superviseur: e.superviseur, expatrie: e.expatrie,
    utilisateurId: e.utilisateurId ?? null,
  })
  reinitialiserPhoto()
  chargerPhoto(e)
  erreur.value = ''
  dialog.value = true
}

async function enregistrer() {
  if (!form.nomComplet || form.salaireBaseUsd === null) {
    erreur.value = 'Le nom complet et le salaire de base sont obligatoires.'
    return
  }
  saving.value = true
  erreur.value = ''
  try {
    let enregistre: Employe
    if (editing.value) {
      enregistre = await api<Employe>(`/drh/employes/${editing.value.id}`, { method: 'PUT', body: form })
      succes.value = 'Employé modifié.'
    } else {
      enregistre = await api<Employe>('/drh/employes', { method: 'POST', body: form })
      succes.value = 'Employé créé.'
    }
    // Photo facultative : envoyée après la fiche (il faut l'identifiant de l'agent).
    if (photoFichier.value) {
      const fd = new FormData()
      fd.append('fichier', photoFichier.value)
      oublierPhoto(enregistre.id)
      try {
        await api(`/drh/employes/${enregistre.id}/photo`, { method: 'POST', body: fd })
      } catch (e: any) {
        succes.value += ' ' + messageErreurApi(e, "La photo n'a pas pu être enregistrée.")
      }
    } else if (photoRetiree.value && editing.value?.aPhoto) {
      oublierPhoto(enregistre.id)
      await api(`/drh/employes/${enregistre.id}/photo`, { method: 'DELETE' })
    }
    reinitialiserPhoto()
    chargerUtilisateurs()
    dialog.value = false
    await charger()
  } catch (e: any) {
    erreur.value = messageErreurApi(e, "Échec de l'enregistrement.")
  } finally {
    saving.value = false
  }
}

async function basculerActif(e: Employe) {
  saving.value = true
  erreur.value = ''
  try {
    await api(`/drh/employes/${e.id}/${e.actif ? 'desactiver' : 'reactiver'}`, { method: 'PATCH' })
    succes.value = e.actif ? 'Employé désactivé.' : 'Employé réactivé.'
    await charger()
  } catch (err: any) {
    erreur.value = messageErreurApi(err, 'Échec de la mise à jour.')
  } finally {
    saving.value = false
  }
}

async function exporterExcel() {
  exportEnCours.value = true
  erreur.value = ''
  try {
    await telechargerFichier(api, '/drh/employes/export', 'Employes_MBSC.xlsx')
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Impossible de générer le classeur.')
  } finally {
    exportEnCours.value = false
  }
}

const fmtUsd = (v: number | null) =>
  v === null || v === undefined ? '—' : new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' }).format(v)
const fmtDate = (d: string | null) => (d ? new Date(d).toLocaleDateString('fr-FR') : '—')
const situationLabel = (v: string | null) => SITUATIONS.find(s => s.value === v)?.title ?? (v ?? '—')
</script>

<template>
  <div>
    <div class="page-head no-print">
      <div>
        <h1 class="page-title">Employés</h1>
        <p class="page-sub">Fiches du personnel MBSC — matricule, salaire de base, situation familiale</p>
      </div>
      <div class="d-flex ga-2">
        <v-btn color="success" variant="tonal" rounded="lg" prepend-icon="mdi-file-excel-outline"
          :loading="exportEnCours" @click="exporterExcel">
          Classeur Excel
        </v-btn>
        <v-btn v-if="canWrite" color="success" variant="flat" rounded="lg" prepend-icon="mdi-plus" @click="ouvrirAjout">
          Nouvel employé
        </v-btn>
      </div>
    </div>

    <v-alert v-if="succes" type="success" variant="tonal" class="mb-4 no-print" closable @click:close="succes = ''">{{ succes }}</v-alert>
    <v-alert v-if="erreur && !dialog && !detailDialog" type="error" variant="tonal" class="mb-4 no-print" closable @click:close="erreur = ''">{{ erreur }}</v-alert>

    <v-text-field v-model="recherche" prepend-inner-icon="mdi-magnify" placeholder="Rechercher un employé (nom, matricule...)"
      variant="outlined" density="comfortable" rounded="lg" hide-details class="mb-4 no-print" style="max-width: 420px" clearable />

    <v-card class="classroom-card no-print">
      <v-data-table
        :headers="[
          { title: 'Matricule', key: 'matricule' },
          { title: 'Nom complet', key: 'nomComplet' },
          { title: 'Catégorie', key: 'categorie' },
          { title: 'Poste', key: 'poste' },
          { title: 'Affectation', key: 'affectation' },
          { title: 'Salaire de base', key: 'salaireBaseUsd', align: 'end' },
          { title: 'Situation', key: 'situationFamiliale' },
          { title: 'Enfants', key: 'nombreEnfants', align: 'center' },
          { title: 'Compte', key: 'compteRemuneration' },
          { title: 'Parafiscalité', key: 'conforme' },
          { title: 'Statut', key: 'actif' },
          { title: 'Actions', key: 'actions', sortable: false, align: 'end' },
        ]"
        :items="employes"
        :loading="loading"
        items-per-page="25"
        hover
        class="lignes-cliquables"
        @click:row="clicLigne"
      >
        <template #item.nomComplet="{ item }">
          <div class="d-flex align-center ga-2">
            <v-avatar size="28" color="primary" variant="tonal">
              <v-img v-if="photos[item.id]" :src="photos[item.id]" cover />
              <span v-else class="text-caption font-weight-bold">{{ initiales(item.nomComplet) }}</span>
            </v-avatar>
            <span>{{ item.nomComplet }}</span>
          </div>
        </template>
        <template #item.salaireBaseUsd="{ item }">{{ fmtUsd(item.salaireBaseUsd) }}</template>
        <template #item.situationFamiliale="{ item }">{{ situationLabel(item.situationFamiliale) }}</template>
        <template #item.compteRemuneration="{ item }">{{ item.compteRemuneration ?? '—' }}</template>
        <template #item.conforme="{ item }">
          <span class="chip-soft" :style="item.conforme ? { background: 'var(--color-primary-light)', color: 'var(--color-primary-dark)' } : { background: '#fff4e5', color: '#b45309' }">
            {{ item.conforme ? 'Conforme' : 'Non conforme' }}
          </span>
        </template>
        <template #item.actif="{ item }">
          <span class="chip-soft" :style="item.actif ? { background: 'var(--color-primary-light)', color: 'var(--color-primary-dark)' } : { background: '#f3f4f6', color: '#6b7280' }">
            {{ item.actif ? 'Actif' : 'Désactivé' }}
          </span>
        </template>
        <template #item.actions="{ item }">
          <v-btn v-if="canWrite" size="small" variant="text" icon="mdi-pencil-outline" title="Modifier" @click.stop="ouvrirEdition(item)" />
          <v-btn v-if="canWrite" size="small" variant="text" :color="item.actif ? 'error' : 'success'"
            :icon="item.actif ? 'mdi-account-off-outline' : 'mdi-account-check-outline'"
            :title="item.actif ? 'Désactiver' : 'Réactiver'" @click.stop="basculerActif(item)" />
        </template>
        <template #no-data>
          <div class="pa-6 text-center text-medium-emphasis">Aucun employé enregistré.</div>
        </template>
      </v-data-table>
    </v-card>

    <v-dialog v-model="dialog" max-width="760" scrollable>
      <v-card>
        <v-card-title>{{ editing ? 'Modifier l’employé' : 'Nouvel employé' }}</v-card-title>
        <v-divider />
        <v-card-text>
          <v-alert v-if="erreur" type="error" variant="tonal" density="compact" class="mb-3">{{ erreur }}</v-alert>
          <v-autocomplete
            :model-value="form.utilisateurId"
            :items="utilisateursProposes"
            label="Compte utilisateur rattaché (facultatif)"
            prepend-inner-icon="mdi-account-key-outline"
            variant="outlined" density="comfortable" clearable class="mb-2"
            no-data-text="Aucun utilisateur libre"
            hint="Reprend le nom, le téléphone, l'e-mail, la fonction et l'affectation du compte. Un utilisateur ne peut être rattaché qu'à un seul agent."
            persistent-hint
            @update:model-value="reprendreUtilisateur"
          />
          <!-- Photo d'identité (type passeport), facultative : JPEG, PNG ou WEBP, 5 Mo au plus. -->
          <div class="d-flex align-center ga-4 mb-4">
            <div class="photo-passeport">
              <img v-if="photoFormulaire" :src="photoFormulaire" alt="Photo d'identité">
              <v-icon v-else icon="mdi-account" size="44" color="grey-lighten-1" />
            </div>
            <div>
              <div class="text-body-2 font-weight-medium">Photo d'identité (facultative)</div>
              <div class="text-caption text-medium-emphasis mb-2">Format passeport — JPEG, PNG ou WEBP, 5 Mo au plus</div>
              <input ref="photoInput" type="file" accept="image/jpeg,image/png,image/webp" hidden @change="choisirPhoto">
              <v-btn size="small" variant="tonal" color="primary" prepend-icon="mdi-camera-outline" @click="photoInput?.click()">
                {{ photoFormulaire ? 'Changer la photo' : 'Ajouter une photo' }}
              </v-btn>
              <v-btn v-if="photoFormulaire" size="small" variant="text" color="error" class="ml-2" @click="retirerPhoto">Retirer</v-btn>
            </div>
          </div>
          <v-row>
            <v-col cols="12" md="6"><v-text-field v-model="form.nomComplet" label="Nom complet *" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="3"><v-text-field v-model="form.poste" label="Poste" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="3"><v-text-field v-model="form.categorie" label="Catégorie (n° CNSS + lettre)" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="6"><v-text-field v-model="form.affectation" label="Affectation" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="3"><v-text-field v-model="form.dateEmbauche" type="date" label="Date d'embauche" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="3"><v-text-field v-model="form.dateNaissance" type="date" label="Date de naissance" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="6"><v-text-field v-model="form.email" type="email" label="Email" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="6"><v-text-field v-model="form.telephone" label="Téléphone" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="4"><v-text-field v-model.number="form.salaireBaseUsd" type="number" label="Salaire de base (USD) *" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="4"><v-select v-model="form.situationFamiliale" :items="SITUATIONS" label="Situation familiale" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="4"><v-text-field v-model.number="form.nombreEnfants" type="number" label="Nombre d'enfants" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="6"><v-text-field v-model="form.diplome" label="Diplôme" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="3"><v-text-field v-model.number="form.ancienneteAnnees" type="number" label="Ancienneté (années)" variant="outlined" density="comfortable" /></v-col>
            <v-col cols="12" md="3"><v-text-field v-model.number="form.rendementPct" type="number" label="Rendement (%)" variant="outlined" density="comfortable" /></v-col>
            <!-- Audit DRH du 15/11/2026 (D-02, D-03) : comptes de paie de l'agent. -->
            <v-col cols="12" md="6">
              <v-text-field :model-value="editing?.compteRemuneration ?? 'Ouvert à l’enregistrement (422111…)'"
                label="Compte de rémunérations dues" variant="outlined" density="comfortable" readonly
                hint="Ouvert automatiquement sous 42211 ; crédité du net à payer, débité par la note de paie" persistent-hint />
            </v-col>
            <v-col cols="12" md="6">
              <v-text-field :model-value="editing?.comptePret ?? 'Ouvert à l’enregistrement (27281…)'"
                label="Compte de prêt" variant="outlined" density="comfortable" readonly
                hint="Ouvert automatiquement sous 2728 ; crédité par la retenue de prêt des bulletins" persistent-hint />
            </v-col>
            <!-- Audit DRH du 15/11/2026 (D-06) : avances sur salaire reliées au bulletin. -->
            <v-col cols="12" md="6">
              <v-text-field :model-value="editing?.compteAvance ?? 'Ouvert à l’enregistrement (42111…)'"
                label="Compte d'avances" variant="outlined" density="comfortable" readonly
                hint="Ouvert automatiquement sous 4211 « Personnel, avances »" persistent-hint />
            </v-col>
            <v-col cols="12" md="6">
              <div class="text-caption text-medium-emphasis">
                Pour verser une avance à l'agent, créez une note de frais dont la ligne est imputée à ce compte : son
                paiement le débite. Le bulletin du mois retient ensuite l'avance (au plus l'avance ouverte, proposée
                automatiquement) et la constatation de la paie crédite le même compte.
              </div>
            </v-col>
            <v-col cols="12">
              <v-checkbox v-model="form.conforme" hide-details
                label="Agent conforme à la parafiscalité (IPR, CNSS, INPP et ONEM déclarés et comptabilisés)" />
              <div class="text-caption text-medium-emphasis ml-10 mb-2">
                Non coché : agent non conforme — la parafiscalité figure sur son bulletin à titre informatif seulement ; elle
                n'est ni comptabilisée, ni déclarée, ni affichée au tableau de bord.
              </div>
              <v-checkbox v-model="form.expatrie" hide-details label="Expatrié (personnel non national — écritures comptables 6621/6642)" />
            </v-col>
          </v-row>
        </v-card-text>
        <v-divider />
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" :disabled="saving" @click="dialog = false">Annuler</v-btn>
          <v-btn color="success" variant="flat" :loading="saving" @click="enregistrer">Enregistrer</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>
    <!-- Fiche détaillée de l'agent : contenu commun à la boîte de dialogue et à l'impression. -->
    <v-dialog v-model="detailDialog" max-width="820" scrollable>
      <v-card v-if="detail">
        <v-card-title class="d-flex align-center">
          <span>Fiche de l'agent</span>
          <v-spacer />
          <v-btn variant="tonal" color="primary" size="small" prepend-icon="mdi-printer-outline" class="mr-2" @click="imprimerFiche">Imprimer</v-btn>
          <v-btn v-if="canWrite" variant="text" size="small" prepend-icon="mdi-pencil-outline" class="mr-1"
            @click="detailDialog = false; ouvrirEdition(detail)">Modifier</v-btn>
          <v-btn icon="mdi-close" variant="text" size="small" @click="detailDialog = false" />
        </v-card-title>
        <v-divider />
        <v-card-text>
          <v-alert v-if="erreur" type="error" variant="tonal" density="compact" class="mb-3">{{ erreur }}</v-alert>
          <div class="fiche-agent">
            <div class="fiche-agent__entete">
              <div class="photo-passeport">
                <img v-if="photos[detail.id]" :src="photos[detail.id]" alt="Photo d'identité">
                <v-icon v-else icon="mdi-account" size="44" color="grey-lighten-1" />
              </div>
              <div>
                <div class="fiche-agent__nom">{{ detail.nomComplet }}</div>
                <div class="fiche-agent__sous">{{ detail.matricule }} · {{ detail.poste || '—' }} · {{ detail.affectation || '—' }}</div>
                <div class="fiche-agent__badges">
                  <span>{{ detail.conforme ? 'Conforme à la parafiscalité' : 'Non conforme à la parafiscalité' }}</span>
                  <span>{{ detail.actif ? 'Actif' : 'Désactivé' }}</span>
                  <span v-if="detail.expatrie">Expatrié</span>
                </div>
              </div>
              <div class="fiche-agent__compteur">
                <div class="fiche-agent__compteur-nb">{{ historique ? historique.nombrePaiements : '…' }}</div>
                <div class="fiche-agent__compteur-lib">fois payé</div>
                <div class="fiche-agent__compteur-total">{{ historique ? fmtUsd(historique.totalPaye) : '' }}</div>
              </div>
            </div>

            <h3 class="fiche-agent__titre">Identité et contrat</h3>
            <table class="fiche-agent__table">
              <tbody>
                <tr><th>Catégorie</th><td>{{ detail.categorie || '—' }}</td><th>Date d'embauche</th><td>{{ fmtDate(detail.dateEmbauche) }}</td></tr>
                <tr><th>Email</th><td>{{ detail.email || '—' }}</td><th>Date de naissance</th><td>{{ fmtDate(detail.dateNaissance) }}</td></tr>
                <tr><th>Téléphone</th><td>{{ detail.telephone || '—' }}</td><th>Salaire de base</th><td>{{ fmtUsd(detail.salaireBaseUsd) }}</td></tr>
                <tr><th>Situation familiale</th><td>{{ situationLabel(detail.situationFamiliale) }}</td><th>Enfants</th><td>{{ detail.nombreEnfants }}</td></tr>
                <tr><th>Diplôme</th><td>{{ detail.diplome || '—' }}</td><th>Ancienneté</th><td>{{ detail.ancienneteAnnees }} an(s)</td></tr>
                <tr><th>Rendement</th><td>{{ detail.rendementPct != null ? detail.rendementPct + ' %' : '—' }}</td><th>Compte de rémunérations</th><td>{{ detail.compteRemuneration || '—' }}</td></tr>
                <tr><th>Compte d'avances</th><td>{{ detail.compteAvance || '—' }}</td><th>Compte de prêt</th><td>{{ detail.comptePret || '—' }}</td></tr>
                <tr><th>Compte utilisateur</th><td colspan="3">{{ utilisateurDe(detail.utilisateurId) ? nomUtilisateur(utilisateurDe(detail.utilisateurId)!) + ' — ' + utilisateurDe(detail.utilisateurId)!.identifiant : (detail.utilisateurId ? 'Rattaché' : 'Aucun') }}</td></tr>
              </tbody>
            </table>

            <h3 class="fiche-agent__titre">
              Paiements — {{ historique ? `payé ${historique.nombrePaiements} fois, ${fmtUsd(historique.totalPaye)} au total` : '…' }}
            </h3>
            <v-progress-linear v-if="chargementDetail" indeterminate color="primary" class="mb-2 no-print" />
            <table class="fiche-agent__liste">
              <thead>
                <tr><th>Période</th><th>Bulletin</th><th class="text-right">Net à payer</th><th>Note de paie</th><th>Payé le</th></tr>
              </thead>
              <tbody>
                <tr v-for="l in historique?.bulletins ?? []" :key="l.bulletinId">
                  <td>{{ MOIS[l.mois - 1] }} {{ l.annee }}</td>
                  <td>{{ libelleStatut(l.statut) }}</td>
                  <td class="text-right">{{ fmtUsd(l.salaireNet) }}</td>
                  <td>{{ l.notePaie || '—' }}</td>
                  <td>{{ l.payee ? (l.datePaiement ? fmtDate(l.datePaiement) : 'Payé') : 'Non payé' }}</td>
                </tr>
                <tr v-if="historique && !historique.bulletins.length">
                  <td colspan="5" class="text-center text-medium-emphasis">Aucun bulletin pour cet agent.</td>
                </tr>
              </tbody>
            </table>

            <h3 class="fiche-agent__titre">Documents ({{ documents.length }})</h3>
            <div class="docs-agent">
              <div v-for="d in documents" :key="d.id" class="doc-agent">
                <div class="doc-agent__icone" :class="d.typeMime === 'application/pdf' ? 'doc-agent__icone--pdf' : 'doc-agent__icone--image'">
                  <v-icon :icon="iconeDocument(d.typeMime)" size="22" />
                </div>
                <div class="doc-agent__texte">
                  <div class="doc-agent__type">{{ titreDocument(d) }}</div>
                  <div class="doc-agent__meta">
                    <span class="doc-agent__fichier" :title="d.nomFichier">{{ d.nomFichier }}</span>
                    <span>{{ d.typeMime === 'application/pdf' ? 'PDF' : 'Image' }} · {{ tailleLisible(d.taille) }} · ajouté le {{ fmtDate(d.dateAjout) }}</span>
                  </div>
                </div>
                <div class="doc-agent__actions">
                  <v-btn size="small" variant="text" icon="mdi-eye-outline" title="Afficher" @click="afficherDocument(d)" />
                  <v-btn size="small" variant="text" icon="mdi-download-outline" title="Télécharger" @click="telechargerDocument(d)" />
                  <v-btn v-if="canWrite" size="small" variant="text" color="error" icon="mdi-delete-outline" title="Retirer" @click="supprimerDocument(d)" />
                </div>
              </div>
              <div v-if="!documents.length" class="text-center text-medium-emphasis py-3">Aucun document attaché à cet agent.</div>
            </div>
            <div v-if="canWrite" class="d-flex flex-wrap align-center ga-2 mt-3">
              <v-select v-model="nouveauDocType" :items="typesDocuments" label="Type de document" variant="outlined"
                density="compact" hide-details style="max-width: 280px" />
              <v-text-field v-model="nouveauDocLibelle" label="Précision (facultatif)" variant="outlined" density="compact"
                hide-details style="max-width: 240px" />
              <input ref="documentInput" type="file" accept="application/pdf,image/jpeg,image/png,image/webp" hidden @change="ajouterDocument">
              <v-btn color="primary" variant="tonal" prepend-icon="mdi-paperclip" :loading="envoiDocument" @click="documentInput?.click()">
                Joindre un document
              </v-btn>
              <span class="text-caption text-medium-emphasis">PDF ou image, 3 Mo au plus (une image plus lourde est compressée)</span>
            </div>
          </div>
        </v-card-text>
      </v-card>
    </v-dialog>

    <!-- Aperçu d'un document de l'agent (PDF ou image). -->
    <v-dialog :model-value="!!apercu" max-width="1000" @update:model-value="v => { if (!v) fermerApercu() }">
      <v-card v-if="apercu">
        <v-card-title class="d-flex align-center">
          <span class="text-truncate">{{ apercu.doc.typeLibelle }}<span v-if="apercu.doc.libelle"> — {{ apercu.doc.libelle }}</span></span>
          <v-spacer />
          <v-btn variant="tonal" size="small" prepend-icon="mdi-download-outline" class="mr-2" @click="telechargerDocument(apercu.doc)">Télécharger</v-btn>
          <v-btn icon="mdi-close" variant="text" size="small" @click="fermerApercu" />
        </v-card-title>
        <v-divider />
        <div class="apercu-document">
          <iframe v-if="apercu.doc.typeMime === 'application/pdf'" :src="apercu.url" title="Document" />
          <img v-else :src="apercu.url" :alt="apercu.doc.nomFichier">
        </div>
      </v-card>
    </v-dialog>

    <!-- Impression : la boîte de dialogue n'est pas imprimée (overlays masqués) ; la fiche est reprise ici. -->
    <div v-if="detail && detailDialog" class="fiche-impression">
      <div class="etat-print-header print-entete">
        <div class="etat-print-header__brand print-entete__marque">
          <div class="etat-print-header__logo print-entete__logo" :class="{ 'etat-print-header__logo--image': parametresStore.parametres.logoUrl }">
            <img v-if="parametresStore.parametres.logoUrl" :src="parametresStore.parametres.logoUrl" alt="Logo">
            <v-icon v-else icon="mdi-finance" size="16" color="white" />
          </div>
          <div>
            <span class="etat-print-header__company print-entete__nom">{{ parametresStore.parametres.nom }}</span>
            <span class="etat-print-header__service">Direction des Ressources Humaines</span>
            <span class="etat-print-header__doc">Fiche de l'agent — {{ detail.matricule }}</span>
          </div>
        </div>
        <div class="etat-print-header__meta print-entete__meta">
          <span>Imprimé le : {{ dateImpression }}</span>
        </div>
      </div>
      <div class="fiche-agent">
        <div class="fiche-agent__entete">
          <div class="photo-passeport">
            <img v-if="photos[detail.id]" :src="photos[detail.id]" alt="Photo d'identité">
          </div>
          <div>
            <div class="fiche-agent__nom">{{ detail.nomComplet }}</div>
            <div class="fiche-agent__sous">{{ detail.matricule }} · {{ detail.poste || '—' }} · {{ detail.affectation || '—' }}</div>
            <div class="fiche-agent__badges">
              <span>{{ detail.conforme ? 'Conforme à la parafiscalité' : 'Non conforme à la parafiscalité' }}</span>
              <span>{{ detail.actif ? 'Actif' : 'Désactivé' }}</span>
              <span v-if="detail.expatrie">Expatrié</span>
            </div>
          </div>
          <div class="fiche-agent__compteur">
            <div class="fiche-agent__compteur-nb">{{ historique?.nombrePaiements ?? 0 }}</div>
            <div class="fiche-agent__compteur-lib">fois payé</div>
            <div class="fiche-agent__compteur-total">{{ fmtUsd(historique?.totalPaye ?? 0) }}</div>
          </div>
        </div>
        <h3 class="fiche-agent__titre">Identité et contrat</h3>
        <table class="fiche-agent__table">
          <tbody>
            <tr><th>Catégorie</th><td>{{ detail.categorie || '—' }}</td><th>Date d'embauche</th><td>{{ fmtDate(detail.dateEmbauche) }}</td></tr>
            <tr><th>Email</th><td>{{ detail.email || '—' }}</td><th>Date de naissance</th><td>{{ fmtDate(detail.dateNaissance) }}</td></tr>
            <tr><th>Téléphone</th><td>{{ detail.telephone || '—' }}</td><th>Salaire de base</th><td>{{ fmtUsd(detail.salaireBaseUsd) }}</td></tr>
            <tr><th>Situation familiale</th><td>{{ situationLabel(detail.situationFamiliale) }}</td><th>Enfants</th><td>{{ detail.nombreEnfants }}</td></tr>
            <tr><th>Diplôme</th><td>{{ detail.diplome || '—' }}</td><th>Ancienneté</th><td>{{ detail.ancienneteAnnees }} an(s)</td></tr>
            <tr><th>Rendement</th><td>{{ detail.rendementPct != null ? detail.rendementPct + ' %' : '—' }}</td><th>Compte de rémunérations</th><td>{{ detail.compteRemuneration || '—' }}</td></tr>
            <tr><th>Compte d'avances</th><td>{{ detail.compteAvance || '—' }}</td><th>Compte de prêt</th><td>{{ detail.comptePret || '—' }}</td></tr>
            <tr><th>Compte utilisateur</th><td colspan="3">{{ utilisateurDe(detail.utilisateurId) ? nomUtilisateur(utilisateurDe(detail.utilisateurId)!) + ' — ' + utilisateurDe(detail.utilisateurId)!.identifiant : (detail.utilisateurId ? 'Rattaché' : 'Aucun') }}</td></tr>
          </tbody>
        </table>
        <h3 class="fiche-agent__titre">Paiements — payé {{ historique?.nombrePaiements ?? 0 }} fois, {{ fmtUsd(historique?.totalPaye ?? 0) }} au total</h3>
        <table class="fiche-agent__liste">
          <thead>
            <tr><th>Période</th><th>Bulletin</th><th class="text-right">Net à payer</th><th>Note de paie</th><th>Payé le</th></tr>
          </thead>
          <tbody>
            <tr v-for="l in historique?.bulletins ?? []" :key="l.bulletinId">
              <td>{{ MOIS[l.mois - 1] }} {{ l.annee }}</td>
              <td>{{ libelleStatut(l.statut) }}</td>
              <td class="text-right">{{ fmtUsd(l.salaireNet) }}</td>
              <td>{{ l.notePaie || '—' }}</td>
              <td>{{ l.payee ? (l.datePaiement ? fmtDate(l.datePaiement) : 'Payé') : 'Non payé' }}</td>
            </tr>
            <tr v-if="!historique?.bulletins.length"><td colspan="5">Aucun bulletin pour cet agent.</td></tr>
          </tbody>
        </table>
        <h3 class="fiche-agent__titre">Documents au dossier ({{ documents.length }})</h3>
        <table class="fiche-agent__liste fiche-agent__docs">
          <thead>
            <tr><th>Document</th><th>Format</th><th>Ajouté le</th></tr>
          </thead>
          <tbody>
            <tr v-for="d in documents" :key="d.id">
              <td><strong>{{ titreDocument(d) }}</strong></td>
              <td>{{ d.typeMime === 'application/pdf' ? 'PDF' : 'Image' }} · {{ tailleLisible(d.taille) }}</td>
              <td>{{ fmtDate(d.dateAjout) }}</td>
            </tr>
            <tr v-if="!documents.length"><td colspan="3">Aucun document attaché.</td></tr>
          </tbody>
        </table>
        <div class="fiche-agent__signature">Le Responsable des Ressources Humaines</div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.lignes-cliquables :deep(tbody tr) { cursor: pointer; }
.photo-passeport {
  width: 96px;
  height: 120px;
  flex-shrink: 0;
  border: 1px solid var(--hairline, #e5e7eb);
  border-radius: 6px;
  background: #f9fafb;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}
.photo-passeport img { width: 100%; height: 100%; object-fit: cover; }
.fiche-agent__entete { display: flex; align-items: center; gap: 16px; margin-bottom: 16px; }
.fiche-agent__nom { font-size: 1.25rem; font-weight: 700; }
.fiche-agent__sous { color: #6b7280; font-size: 0.9rem; }
.fiche-agent__badges { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 6px; }
.fiche-agent__badges span { font-size: 0.75rem; padding: 2px 8px; border-radius: 10px; background: #eef2f7; color: #374151; }
.fiche-agent__compteur { margin-left: auto; text-align: center; padding: 8px 16px; border: 1px solid #d1fae5; border-radius: 10px; background: #f0fdf4; }
.fiche-agent__compteur-nb { font-size: 1.8rem; font-weight: 800; color: #15803d; line-height: 1.1; }
.fiche-agent__compteur-lib { font-size: 0.75rem; color: #166534; }
.fiche-agent__compteur-total { font-size: 0.8rem; font-weight: 600; color: #166534; }
.fiche-agent__titre { font-size: 0.85rem; text-transform: uppercase; letter-spacing: 0.04em; color: #374151; margin: 16px 0 6px; }
.fiche-agent__table, .fiche-agent__liste { width: 100%; border-collapse: collapse; font-size: 0.85rem; }
.fiche-agent__table th { text-align: left; font-weight: 500; color: #6b7280; padding: 5px 8px; width: 20%; }
.fiche-agent__table td { padding: 5px 8px; width: 30%; }
.fiche-agent__table tr { border-bottom: 1px solid #f1f5f9; }
.fiche-agent__liste th { text-align: left; padding: 6px 8px; font-size: 0.7rem; text-transform: uppercase; color: #6b7280; border-bottom: 1px solid #e5e7eb; }
.fiche-agent__liste td { padding: 6px 8px; border-bottom: 1px solid #f1f5f9; }
.fiche-agent__signature { display: none; }
.fiche-impression { display: none; }
.fiche-agent__liste td { overflow-wrap: anywhere; }
.docs-agent { display: flex; flex-direction: column; gap: 8px; }
.doc-agent { display: flex; align-items: center; gap: 12px; padding: 10px 12px; border: 1px solid #e5e7eb; border-radius: 10px; background: #fff; min-width: 0; }
.doc-agent__icone { width: 40px; height: 40px; border-radius: 8px; display: flex; align-items: center; justify-content: center; flex-shrink: 0; }
.doc-agent__icone--pdf { background: #fee2e2; color: #b91c1c; }
.doc-agent__icone--image { background: #dbeafe; color: #1d4ed8; }
.doc-agent__texte { flex: 1; min-width: 0; }
.doc-agent__type { font-weight: 600; font-size: 0.92rem; color: #111827; }
.doc-agent__meta { display: flex; flex-direction: column; font-size: 0.78rem; color: #6b7280; min-width: 0; }
.doc-agent__fichier { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.doc-agent__actions { display: flex; flex-shrink: 0; }
.apercu-document { height: 75vh; background: #f3f4f6; display: flex; align-items: center; justify-content: center; }
.apercu-document iframe { width: 100%; height: 100%; border: 0; }
.apercu-document img { max-width: 100%; max-height: 100%; object-fit: contain; }

@media print {
  .fiche-impression { display: block; }
  .fiche-agent__compteur { border-color: #999; background: #fff; }
  .fiche-agent__signature { display: block; margin: 48px 0 0 auto; width: 260px; padding-top: 40px; border-top: 1px solid #333; text-align: center; font-size: 0.85rem; }
}
</style>
