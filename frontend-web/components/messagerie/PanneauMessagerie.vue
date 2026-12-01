<script setup lang="ts">
import { useDisplay } from 'vuetify'
import { useMessagerieStore, cleConversation, type MessageItem, type Selection } from '~/stores/messagerie'
import { useNotificationsStore } from '~/stores/notifications'

// Messagerie interne (29/11/2026) : fil général commun à tous les agents actifs, messages privés entre deux agents et
// (30/11/2026) groupes de discussion créés par le DFIN ou le DA (nom, objectif, membres), avec mentions « @agent »
// comme sur WhatsApp dans le fil général et les groupes. Le serveur réserve chaque conversation privée à ses deux
// participants et chaque groupe à ses membres. Les messages arrivent en direct par le flux
// des notifications (événement « messagerie »). Sert à la page /messagerie et au panneau flottant (bouton en bas à
// droite, comme la fenêtre de rédaction de Gmail) : `compact` force l'affichage étroit (liste ou conversation).

interface Agent { id: number; nom: string; fonction?: string | null; actif: boolean }
interface Conversation { id: number; interlocuteur: Agent; dernierMessage: MessageItem | null; nonLus: number }
interface GroupeResume { id: number; nom: string; objectif: string; nombreMembres: number; dernierMessage: MessageItem | null; nonLus: number }
interface GroupeDetail { id: number; nom: string; objectif: string; createur: Agent | null; creeLe: string; membres: Agent[]; modifiable: boolean }
interface Resume {
  dernierMessageFil: MessageItem | null; nonLusFil: number; conversations: Conversation[]
  groupes: GroupeResume[]; peutCreerGroupe: boolean
}

const props = defineProps<{
  /** Conversation ouverte (null : la liste, sur un écran étroit). */
  selection: Selection | null
  /** Panneau flottant : toujours en affichage étroit, sans titre de page. */
  compact?: boolean
}>()
const emit = defineEmits<{ (e: 'update:selection', s: Selection | null): void }>()

const api = useApi()
const auth = useAuthStore()
const display = useDisplay()
const messagerie = useMessagerieStore()
const notifications = useNotificationsStore()

const moi = computed(() => auth.user?.id ?? null)
const etroit = computed(() => !!props.compact || display.smAndDown.value)

// ── Liste de gauche ────────────────────────────────────────────────────────────────────────────────────────────────
const resume = ref<Resume>({ dernierMessageFil: null, nonLusFil: 0, conversations: [], groupes: [], peutCreerGroupe: false })
const chargementResume = ref(true)
const recherche = ref('')

async function chargerResume() {
  try {
    resume.value = await api<Resume>('/messagerie')
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Impossible de charger la messagerie.')
  } finally {
    chargementResume.value = false
  }
}

const conversationsFiltrees = computed(() => {
  const q = normaliser(recherche.value)
  if (!q) return resume.value.conversations
  return resume.value.conversations.filter(c => normaliser(c.interlocuteur.nom).includes(q))
})
const groupesFiltres = computed(() => {
  const q = normaliser(recherche.value)
  const liste = resume.value.groupes ?? []
  return q ? liste.filter(g => normaliser(`${g.nom} ${g.objectif}`).includes(q)) : liste
})

// ── Conversation sélectionnée (choisie par le parent : adresse de la page, ou état du panneau flottant) ─────────────
const selection = computed<Selection | null>(() => props.selection ?? (etroit.value ? null : { type: 'fil' }))
const cle = computed(() => {
  const s = selection.value
  if (!s) return null
  if (s.type === 'fil') return cleConversation('FIL', null)
  return s.type === 'groupe' ? cleConversation('GROUPE', s.groupeId) : cleConversation('PRIVE', s.agentId)
})

function ouvrir(s: Selection | null) {
  emit('update:selection', s)
}

/** Interlocuteur de la conversation privée ouverte (liste, annuaire ou, à défaut, lu sur le serveur). */
const interlocuteur = ref<Agent | null>(null)
async function chargerInterlocuteur(agentId: number) {
  const connu = resume.value.conversations.find(c => c.interlocuteur.id === agentId)?.interlocuteur
    ?? agents.value.find(a => a.id === agentId)
  if (connu) { interlocuteur.value = connu; return }
  try {
    interlocuteur.value = await api<Agent>(`/messagerie/prives/${agentId}/agent`)
  } catch {
    interlocuteur.value = { id: agentId, nom: 'Agent inconnu', actif: false }
  }
}

// ── Messages ───────────────────────────────────────────────────────────────────────────────────────────────────────
const messages = ref<MessageItem[]>([])
const chargementMessages = ref(false)
const plusAnciens = ref(true)
const chargementAnciens = ref(false)
const erreur = ref('')
const zone = ref<HTMLElement | null>(null)
const TAILLE_PAGE = 50

function urlMessages(s: Selection) {
  if (s.type === 'fil') return '/messagerie/fil'
  return s.type === 'groupe' ? `/messagerie/groupes/${s.groupeId}` : `/messagerie/prives/${s.agentId}`
}
function urlEnvoi(s: Selection) {
  return s.type === 'groupe' ? `/messagerie/groupes/${s.groupeId}/messages` : urlMessages(s)
}
function urlLu(s: Selection) {
  if (s.type === 'fil') return '/messagerie/fil/lu'
  return s.type === 'groupe' ? `/messagerie/groupes/${s.groupeId}/lu` : `/messagerie/prives/${s.agentId}/lu`
}

/** Groupe ouvert : nom, objectif et membres (relu à chaque changement du groupe). */
const groupe = ref<GroupeDetail | null>(null)
async function chargerGroupe(groupeId: number) {
  try {
    const g = await api<GroupeDetail>(`/messagerie/groupes/${groupeId}/details`)
    if (selection.value?.type === 'groupe' && selection.value.groupeId === groupeId) groupe.value = g
  } catch (e) {
    groupe.value = null
    erreur.value = messageErreurApi(e, 'Ce groupe n’existe plus ou vous n’en faites plus partie.')
  }
}

async function chargerMessages() {
  const s = selection.value
  messages.value = []
  plusAnciens.value = true
  if (!s) return
  chargementMessages.value = true
  erreur.value = ''
  const cleDemandee = cle.value
  mentionsChoisies.value = []
  requeteMention.value = null
  if (s.type === 'prive') void chargerInterlocuteur(s.agentId)
  if (s.type === 'groupe') { groupe.value = null; void chargerGroupe(s.groupeId) }
  if (s.type === 'fil' && !agents.value.length) void chargerAgents()   // candidats des mentions « @ »
  try {
    const liste = await api<MessageItem[]>(urlMessages(s))
    if (cle.value !== cleDemandee) return   // autre conversation ouverte entre-temps
    messages.value = liste
    plusAnciens.value = liste.length >= TAILLE_PAGE
    await defilerEnBas()
    void marquerLu()
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Impossible de charger les messages.')
  } finally {
    chargementMessages.value = false
  }
}

async function chargerAnciens() {
  const s = selection.value
  const premier = messages.value[0]
  if (!s || !premier || chargementAnciens.value) return
  chargementAnciens.value = true
  const el = zone.value
  const hauteurAvant = el?.scrollHeight ?? 0
  try {
    const liste = await api<MessageItem[]>(urlMessages(s), { query: { avant: premier.id } })
    messages.value = [...liste, ...messages.value]
    plusAnciens.value = liste.length >= TAILLE_PAGE
    await nextTick()
    if (el) el.scrollTop = el.scrollHeight - hauteurAvant   // garde la lecture à sa place
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Impossible de charger les messages précédents.')
  } finally {
    chargementAnciens.value = false
  }
}

/** Rattrapage (flux temps réel coupé, onglet revenu au premier plan) : les messages arrivés depuis le dernier affiché. */
async function rattraper() {
  const s = selection.value
  if (!s) return
  const dernier = messages.value[messages.value.length - 1]
  try {
    const liste = await api<MessageItem[]>(urlMessages(s), { query: dernier ? { apres: dernier.id } : {} })
    if (liste.length) ajouter(liste)
  } catch {
    // Silencieux : nouvel essai au prochain relevé.
  }
}

function ajouter(nouveaux: MessageItem[]) {
  const ids = new Set(messages.value.map(m => m.id))
  const ajoutes = nouveaux.filter(m => !ids.has(m.id))
  if (!ajoutes.length) return
  const enBas = estEnBas()
  messages.value = [...messages.value, ...ajoutes].sort((a, b) => a.id - b.id)
  if (enBas || ajoutes.some(m => m.auteurId === moi.value)) void defilerEnBas()
  void marquerLu()
}

let marquage: ReturnType<typeof setTimeout> | null = null
/** Conversation lue (à l'écran, onglet visible) : non-lus remis à zéro et notifications éteintes. */
function marquerLu() {
  if (marquage) clearTimeout(marquage)
  marquage = setTimeout(async () => {
    const s = selection.value
    if (!s || document.visibilityState !== 'visible') return
    try {
      await api(urlLu(s), { method: 'POST' })
      if (s.type === 'fil') resume.value.nonLusFil = 0
      else if (s.type === 'groupe') {
        const g = resume.value.groupes.find(x => x.id === s.groupeId)
        if (g) g.nonLus = 0
      } else {
        const c = resume.value.conversations.find(x => x.interlocuteur.id === s.agentId)
        if (c) c.nonLus = 0
      }
      void messagerie.chargerNonLus()
      void notifications.charger()   // cloche : les notifications de cette conversation sont désormais lues
    } catch {
      // Best-effort.
    }
  }, 250)
}

// ── Envoi ──────────────────────────────────────────────────────────────────────────────────────────────────────────
const texte = ref('')
const envoi = ref(false)
const saisie = ref<{ focus: () => void } | null>(null)
const peutEcrire = computed(() => selection.value?.type !== 'prive' || interlocuteur.value?.actif !== false)

async function envoyer() {
  const s = selection.value
  const contenu = texte.value.trim()
  if (!s || !contenu || envoi.value || !peutEcrire.value) return
  envoi.value = true
  erreur.value = ''
  // Mentions encore présentes dans le texte (« @Nom » effacé avant l'envoi : plus de mention).
  const mentions = [...new Set(mentionsChoisies.value.filter(a => contenu.includes(`@${a.nom}`)).map(a => a.id))]
  try {
    const m = await api<MessageItem>(urlEnvoi(s), { method: 'POST', body: { contenu, mentions } })
    texte.value = ''
    mentionsChoisies.value = []
    requeteMention.value = null
    ajouter([m])
    void chargerResume()
  } catch (e) {
    erreur.value = messageErreurApi(e, "Le message n'a pas pu être envoyé.")
  } finally {
    envoi.value = false
    nextTick(() => saisie.value?.focus())
  }
}

/**
 * Entrée envoie ; Maj + Entrée passe à la ligne (et jamais pendant la composition d'un caractère accentué). Pendant
 * une mention « @ », les flèches parcourent les suggestions, Entrée ou Tab en choisit une, Échap les ferme.
 */
function toucheSaisie(e: KeyboardEvent) {
  if (suggestions.value.length && !e.isComposing) {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault()
      const n = suggestions.value.length
      indexSuggestion.value = (indexSuggestion.value + (e.key === 'ArrowDown' ? 1 : n - 1)) % n
      return
    }
    if ((e.key === 'Enter' && !e.shiftKey) || e.key === 'Tab') {
      e.preventDefault()
      choisirMention(suggestions.value[indexSuggestion.value]!)
      return
    }
    if (e.key === 'Escape') {
      e.preventDefault()
      e.stopPropagation()
      requeteMention.value = null
      return
    }
  }
  if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
    e.preventDefault()
    void envoyer()
  }
}

// ── Nouvelle conversation ──────────────────────────────────────────────────────────────────────────────────────────
const dialogueAgents = ref(false)
const agents = ref<Agent[]>([])
const rechercheAgent = ref('')
async function chargerAgents() {
  try {
    agents.value = await api<Agent[]>('/messagerie/agents')
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Impossible de charger la liste des agents.')
  }
}
function ouvrirAnnuaire() {
  rechercheAgent.value = ''
  dialogueAgents.value = true
  if (!agents.value.length) void chargerAgents()
}
const agentsFiltres = computed(() => {
  const q = normaliser(rechercheAgent.value)
  return q ? agents.value.filter(a => normaliser(`${a.nom} ${a.fonction ?? ''}`).includes(q)) : agents.value
})
function ecrireA(agent: Agent) {
  dialogueAgents.value = false
  interlocuteur.value = agent
  ouvrir({ type: 'prive', agentId: agent.id })
}

// ── Mentions « @ » (fil général et groupes) ───────────────────────────────────────────────────────────────────────
const zoneSaisie = ref<HTMLElement | null>(null)
const mentionsChoisies = ref<Agent[]>([])
/** Texte tapé après « @ » (null : pas de mention en cours). */
const requeteMention = ref<string | null>(null)
const indexSuggestion = ref(0)
let debutMention = -1

/** Qui peut être mentionné ici : les autres agents actifs (fil général) ou les autres membres actifs (groupe). */
const candidatsMention = computed<Agent[]>(() => {
  const s = selection.value
  if (!s || s.type === 'prive') return []
  const liste = s.type === 'fil' ? agents.value : (groupe.value?.membres ?? [])
  return liste.filter(a => a.id !== moi.value && a.actif)
})
const suggestions = computed<Agent[]>(() => {
  if (requeteMention.value === null) return []
  const q = normaliser(requeteMention.value)
  const commence = (a: Agent) => normaliser(a.nom).split(/\s+/).some(p => p.startsWith(q))
  return candidatsMention.value
    .filter(a => !q || normaliser(a.nom).includes(q))
    .sort((a, b) => Number(commence(b)) - Number(commence(a)) || a.nom.localeCompare(b.nom, 'fr'))
    .slice(0, 8)
})

function champTexte(): HTMLTextAreaElement | null {
  return zoneSaisie.value?.querySelector('textarea') ?? null
}
/** Repère un « @ » en cours de frappe juste avant le curseur (en début de texte ou après un espace). */
function analyserMention() {
  const el = champTexte()
  if (!el || !candidatsMention.value.length) { requeteMention.value = null; return }
  const pos = el.selectionStart ?? texte.value.length
  const m = /(^|\s)@([^@\n]{0,40})$/.exec(texte.value.slice(0, pos))
  // Pas de « @ » en cours, ou nom suivi d'un espace (mention terminée) : rien à proposer.
  if (!m || /\s$/.test(m[2]!)) { requeteMention.value = null; return }
  const precedente = requeteMention.value
  debutMention = pos - m[2]!.length - 1
  requeteMention.value = m[2]!
  if (precedente !== m[2]) indexSuggestion.value = 0
  // Plus aucun nom ne correspond et un espace a été tapé : ce n'était pas une mention.
  if (!suggestions.value.length && /\s/.test(m[2]!)) requeteMention.value = null
}
watch(texte, () => nextTick(analyserMention))

function choisirMention(a: Agent) {
  const el = champTexte()
  const fin = el?.selectionStart ?? texte.value.length
  if (debutMention < 0) return
  const insere = `@${a.nom} `
  texte.value = texte.value.slice(0, debutMention) + insere + texte.value.slice(fin)
  if (!mentionsChoisies.value.some(x => x.id === a.id)) mentionsChoisies.value.push(a)
  const curseur = debutMention + insere.length
  requeteMention.value = null
  debutMention = -1
  nextTick(() => {
    const t = champTexte()
    if (t) { t.focus(); t.setSelectionRange(curseur, curseur) }
    requeteMention.value = null
  })
}
/** Curseur déplacé au clavier : la mention en cours est relue. */
function toucheRelachee(e: KeyboardEvent) {
  if (['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(e.key)) analyserMention()
}
/** Bouton « @ » (pratique sur téléphone) : insère « @ » au curseur et ouvre les suggestions. */
function insererArobase() {
  const el = champTexte()
  const pos = el?.selectionStart ?? texte.value.length
  const avant = texte.value.slice(0, pos)
  const ajout = !avant || /\s$/.test(avant) ? '@' : ' @'
  texte.value = avant + ajout + texte.value.slice(pos)
  nextTick(() => {
    const t = champTexte()
    if (t) { t.focus(); t.setSelectionRange(pos + ajout.length, pos + ajout.length) }
    analyserMention()
  })
}

/** Texte d'un message découpé en morceaux, les mentions à part (mises en valeur, sans HTML). */
function segments(m: MessageItem): Array<{ t: string; id?: number }> {
  const noms = (m.mentions ?? []).map(x => ({ t: `@${x.nom}`, id: x.id })).sort((a, b) => b.t.length - a.t.length)
  if (!noms.length) return [{ t: m.contenu }]
  const bas = m.contenu.toLowerCase()
  const res: Array<{ t: string; id?: number }> = []
  let i = 0
  while (i < m.contenu.length) {
    let trouve: { t: string; id: number } | null = null
    let a = -1
    for (const n of noms) {
      const k = bas.indexOf(n.t.toLowerCase(), i)
      if (k >= 0 && (a < 0 || k < a)) { a = k; trouve = n }
    }
    if (!trouve) { res.push({ t: m.contenu.slice(i) }); break }
    if (a > i) res.push({ t: m.contenu.slice(i, a) })
    res.push({ t: m.contenu.slice(a, a + trouve.t.length), id: trouve.id })
    i = a + trouve.t.length
  }
  return res
}

// ── Groupes : création, modification, départ ─────────────────────────────────────────────────────────────────────
const dialogueGroupe = ref(false)
const groupeEnEdition = ref<number | null>(null)
const formGroupe = reactive({ nom: '', objectif: '', membres: [] as number[] })
const enregistrementGroupe = ref(false)
const erreurGroupe = ref('')
const dialogueInfos = ref(false)
const confirmation = ref<'supprimer' | 'quitter' | null>(null)
const actionGroupe = ref(false)

const membresPossibles = computed(() => {
  // Agents actifs, plus les membres actuels (même désactivés depuis) pour qu'ils restent affichés.
  const liste = [...agents.value]
  for (const m of groupeEnEdition.value && groupe.value ? groupe.value.membres : []) {
    if (m.id !== moi.value && !liste.some(a => a.id === m.id)) liste.push(m)
  }
  return liste.map(a => ({ value: a.id, title: a.nom, subtitle: a.fonction || 'Agent' }))
})

function ouvrirCreationGroupe() {
  groupeEnEdition.value = null
  Object.assign(formGroupe, { nom: '', objectif: '', membres: [] })
  erreurGroupe.value = ''
  dialogueGroupe.value = true
  if (!agents.value.length) void chargerAgents()
}
function ouvrirModificationGroupe() {
  const g = groupe.value
  if (!g) return
  groupeEnEdition.value = g.id
  Object.assign(formGroupe, { nom: g.nom, objectif: g.objectif, membres: g.membres.map(m => m.id).filter(id => id !== moi.value) })
  erreurGroupe.value = ''
  dialogueInfos.value = false
  dialogueGroupe.value = true
  if (!agents.value.length) void chargerAgents()
}
async function enregistrerGroupe() {
  if (!formGroupe.nom.trim() || !formGroupe.objectif.trim() || !formGroupe.membres.length) {
    erreurGroupe.value = 'Le nom, l’objectif et au moins un membre sont obligatoires.'
    return
  }
  enregistrementGroupe.value = true
  erreurGroupe.value = ''
  try {
    const body = { nom: formGroupe.nom.trim(), objectif: formGroupe.objectif.trim(), membres: formGroupe.membres }
    const g = groupeEnEdition.value
      ? await api<GroupeDetail>(`/messagerie/groupes/${groupeEnEdition.value}`, { method: 'PUT', body })
      : await api<GroupeDetail>('/messagerie/groupes', { method: 'POST', body })
    dialogueGroupe.value = false
    await chargerResume()
    if (groupeEnEdition.value) groupe.value = g
    else ouvrir({ type: 'groupe', groupeId: g.id })
  } catch (e) {
    erreurGroupe.value = messageErreurApi(e, 'Le groupe n’a pas pu être enregistré.')
  } finally {
    enregistrementGroupe.value = false
  }
}
async function confirmerActionGroupe() {
  const g = groupe.value
  const action = confirmation.value
  if (!g || !action) return
  actionGroupe.value = true
  try {
    if (action === 'supprimer') await api(`/messagerie/groupes/${g.id}`, { method: 'DELETE' })
    else await api(`/messagerie/groupes/${g.id}/quitter`, { method: 'POST' })
    confirmation.value = null
    dialogueInfos.value = false
    groupe.value = null
    await chargerResume()
    ouvrir(etroit.value ? null : { type: 'fil' })
    void messagerie.chargerNonLus()
  } catch (e) {
    erreur.value = messageErreurApi(e, action === 'supprimer' ? 'Le groupe n’a pas pu être supprimé.' : 'Impossible de quitter le groupe.')
    confirmation.value = null
  } finally {
    actionGroupe.value = false
  }
}

// ── Temps réel ─────────────────────────────────────────────────────────────────────────────────────────────────────
let rechargementResume: ReturnType<typeof setTimeout> | null = null
watch(() => messagerie.evenements, () => {
  const ev = messagerie.dernier
  if (!ev) return
  const memeConversation = cleConversation(ev.canal, ev.avecId) === cle.value
  if (memeConversation && ev.message) ajouter([ev.message])
  // Groupe ouvert modifié ou supprimé : son en-tête est relu (ou le groupe se ferme s'il n'existe plus).
  if (memeConversation && !ev.message && selection.value?.type === 'groupe') {
    const id = selection.value.groupeId
    api<GroupeDetail>(`/messagerie/groupes/${id}/details`).then((g) => { groupe.value = g }).catch(() => {
      groupe.value = null
      ouvrir(etroit.value ? null : { type: 'fil' })
    })
  }
  if (rechargementResume) clearTimeout(rechargementResume)
  rechargementResume = setTimeout(chargerResume, 300)
})

watch(cle, (c) => {
  messagerie.ouverte = c
  void chargerMessages()
}, { immediate: false })

function auPremierPlan() {
  if (document.visibilityState !== 'visible') return
  void rattraper()
  void chargerResume()
}

let releve: ReturnType<typeof setInterval> | null = null
onMounted(async () => {
  messagerie.ouverte = cle.value
  await chargerResume()
  void chargerMessages()
  document.addEventListener('visibilitychange', auPremierPlan)
  // Filet de sécurité si le flux temps réel est coupé (proxy, veille) : relevé toutes les 20 s.
  releve = setInterval(() => { if (!notifications.controleur || document.visibilityState === 'visible') void rattraper() }, 20_000)
})
onUnmounted(() => {
  messagerie.ouverte = null
  document.removeEventListener('visibilitychange', auPremierPlan)
  if (releve) clearInterval(releve)
  if (marquage) clearTimeout(marquage)
  if (rechargementResume) clearTimeout(rechargementResume)
})

// ── Affichage ──────────────────────────────────────────────────────────────────────────────────────────────────────
const titreConversation = computed(() => {
  const s = selection.value
  if (!s) return 'Messagerie'
  if (s.type === 'fil') return 'Fil général'
  if (s.type === 'groupe') return groupe.value?.nom ?? resume.value.groupes.find(g => g.id === s.groupeId)?.nom ?? '…'
  return interlocuteur.value?.nom ?? '…'
})
// Titre de la barre du haut (téléphone) : seulement pour la page, pas pour le panneau flottant.
if (!props.compact) usePageTitle(() => (etroit.value && selection.value ? titreConversation.value : 'Messagerie'))

/** Messages groupés : séparateur de jour, et auteur affiché seulement en tête d'une suite de messages du même agent. */
const lignes = computed(() => {
  const res: Array<{ sorte: 'jour'; cle: string; libelle: string } | { sorte: 'message'; cle: string; m: MessageItem; mien: boolean; tete: boolean; fin: boolean }> = []
  let jourPrecedent = ''
  messages.value.forEach((m, i) => {
    const jour = new Date(m.envoyeLe).toDateString()
    if (jour !== jourPrecedent) {
      res.push({ sorte: 'jour', cle: `j-${jour}`, libelle: libelleJour(m.envoyeLe) })
      jourPrecedent = jour
    }
    const precedent = messages.value[i - 1]
    const suivant = messages.value[i + 1]
    const memeSuite = (a?: MessageItem) => !!a && a.auteurId === m.auteurId
      && new Date(a.envoyeLe).toDateString() === jour
      && Math.abs(new Date(a.envoyeLe).getTime() - new Date(m.envoyeLe).getTime()) < 5 * 60_000
    res.push({ sorte: 'message', cle: `m-${m.id}`, m, mien: m.auteurId === moi.value, tete: !memeSuite(precedent), fin: !memeSuite(suivant) })
  })
  return res
})

function libelleJour(iso: string) {
  const d = new Date(iso)
  const aujourdhui = new Date()
  const hier = new Date(); hier.setDate(aujourdhui.getDate() - 1)
  if (d.toDateString() === aujourdhui.toDateString()) return "Aujourd'hui"
  if (d.toDateString() === hier.toDateString()) return 'Hier'
  return d.toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', year: d.getFullYear() === aujourdhui.getFullYear() ? undefined : 'numeric' })
}
const heure = (iso: string) => new Date(iso).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' })
/** Heure (aujourd'hui), « Hier » ou date courte, pour la liste de gauche. */
function quand(iso?: string | null) {
  if (!iso) return ''
  const d = new Date(iso)
  const lj = libelleJour(iso)
  if (lj === "Aujourd'hui") return heure(iso)
  if (lj === 'Hier') return 'Hier'
  return d.toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit' })
}
function apercu(m: MessageItem | null, prefixeAuteur: boolean) {
  if (!m) return 'Aucun message pour le moment'
  const qui = m.auteurId === moi.value ? 'Vous' : (prefixeAuteur ? m.auteurNom.split(' ')[0] : '')
  return `${qui ? qui + ' : ' : ''}${m.contenu.replace(/\s+/g, ' ')}`
}
function initiales(nom: string) {
  return nom.split(/\s+/).filter(Boolean).slice(0, 2).map(p => p[0]!.toUpperCase()).join('') || '?'
}
/** Couleur stable par agent (avatars et noms dans le fil général). */
const TEINTES = ['#2563eb', '#7c3aed', '#db2777', '#ea580c', '#0d9488', '#16a34a', '#0891b2', '#b45309']
const teinte = (id: number) => TEINTES[Math.abs(id) % TEINTES.length]
function normaliser(t: string) {
  return t.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim()
}

function estEnBas() {
  const el = zone.value
  return !el || el.scrollHeight - el.scrollTop - el.clientHeight < 120
}
async function defilerEnBas() {
  await nextTick()
  const el = zone.value
  if (el) el.scrollTop = el.scrollHeight
}
</script>

<template>
  <div class="msg" :class="{ 'msg--etroit': etroit, 'msg--conversation': etroit && selection, 'msg--compact': compact }">
    <!-- ── Liste des conversations ─────────────────────────────────────────────────────────────────────────── -->
    <aside class="msg__liste" aria-label="Conversations">
      <header class="msg__liste-entete">
        <component :is="compact ? 'div' : 'h1'" class="msg__titre">{{ compact ? 'Conversations' : 'Messagerie' }}</component>
        <v-btn
          color="primary"
          variant="flat"
          size="small"
          rounded="lg"
          prepend-icon="mdi-message-plus-outline"
          @click="ouvrirAnnuaire"
        >
          Nouveau
        </v-btn>
      </header>

      <v-text-field
        v-model="recherche"
        class="msg__recherche"
        density="compact"
        variant="solo-filled"
        flat
        rounded="lg"
        hide-details
        clearable
        prepend-inner-icon="mdi-magnify"
        placeholder="Rechercher une conversation"
      />

      <div class="msg__elements">
        <button
          type="button"
          class="msg__element"
          :class="{ 'msg__element--actif': cle === 'fil' }"
          @click="ouvrir({ type: 'fil' })"
        >
          <span class="msg__avatar msg__avatar--fil"><v-icon icon="mdi-account-group" size="22" /></span>
          <span class="msg__element-corps">
            <span class="msg__element-ligne">
              <span class="msg__element-nom">Fil général</span>
              <span class="msg__element-heure">{{ quand(resume.dernierMessageFil?.envoyeLe) }}</span>
            </span>
            <span class="msg__element-ligne">
              <span class="msg__element-apercu" :class="{ 'msg__element-apercu--fort': resume.nonLusFil > 0 }">
                {{ apercu(resume.dernierMessageFil, true) }}
              </span>
              <span v-if="resume.nonLusFil > 0" class="msg__pastille">{{ resume.nonLusFil > 99 ? '99+' : resume.nonLusFil }}</span>
            </span>
          </span>
        </button>

        <div class="msg__section msg__section--actions">
          <span>Groupes</span>
          <v-btn
            v-if="resume.peutCreerGroupe"
            variant="text"
            color="primary"
            size="x-small"
            prepend-icon="mdi-account-multiple-plus-outline"
            @click="ouvrirCreationGroupe"
          >
            Nouveau groupe
          </v-btn>
        </div>
        <div v-if="!chargementResume && !groupesFiltres.length" class="msg__vide msg__vide--petit">
          {{ recherche ? 'Aucun groupe trouvé.' : (resume.peutCreerGroupe ? 'Aucun groupe : créez-en un pour une discussion ciblée.' : 'Vous ne faites partie d’aucun groupe.') }}
        </div>
        <button
          v-for="g in groupesFiltres"
          :key="`g-${g.id}`"
          type="button"
          class="msg__element"
          :class="{ 'msg__element--actif': cle === `g:${g.id}` }"
          @click="ouvrir({ type: 'groupe', groupeId: g.id })"
        >
          <span class="msg__avatar msg__avatar--groupe" :style="{ '--teinte': teinte(g.id + 3) }"><v-icon icon="mdi-account-multiple" size="22" /></span>
          <span class="msg__element-corps">
            <span class="msg__element-ligne">
              <span class="msg__element-nom">{{ g.nom }}</span>
              <span class="msg__element-heure">{{ quand(g.dernierMessage?.envoyeLe) }}</span>
            </span>
            <span class="msg__element-ligne">
              <span class="msg__element-apercu" :class="{ 'msg__element-apercu--fort': g.nonLus > 0 }">
                {{ g.dernierMessage ? apercu(g.dernierMessage, true) : `${g.nombreMembres} membres · ${g.objectif}` }}
              </span>
              <span v-if="g.nonLus > 0" class="msg__pastille">{{ g.nonLus > 99 ? '99+' : g.nonLus }}</span>
            </span>
          </span>
        </button>

        <div class="msg__section">Messages privés</div>

        <div v-if="chargementResume" class="msg__vide"><v-progress-circular indeterminate size="22" width="2" /></div>
        <div v-else-if="!conversationsFiltrees.length" class="msg__vide">
          {{ recherche ? 'Aucune conversation trouvée.' : 'Aucune conversation privée.' }}
          <v-btn v-if="!recherche" variant="text" color="primary" size="small" class="mt-1" @click="ouvrirAnnuaire">
            Écrire à un agent
          </v-btn>
        </div>
        <button
          v-for="c in conversationsFiltrees"
          :key="c.id"
          type="button"
          class="msg__element"
          :class="{ 'msg__element--actif': cle === `p:${c.interlocuteur.id}` }"
          @click="ouvrir({ type: 'prive', agentId: c.interlocuteur.id })"
        >
          <span class="msg__avatar" :style="{ '--teinte': teinte(c.interlocuteur.id) }">{{ initiales(c.interlocuteur.nom) }}</span>
          <span class="msg__element-corps">
            <span class="msg__element-ligne">
              <span class="msg__element-nom">{{ c.interlocuteur.nom }}</span>
              <span class="msg__element-heure">{{ quand(c.dernierMessage?.envoyeLe) }}</span>
            </span>
            <span class="msg__element-ligne">
              <span class="msg__element-apercu" :class="{ 'msg__element-apercu--fort': c.nonLus > 0 }">
                {{ apercu(c.dernierMessage, false) }}
              </span>
              <span v-if="c.nonLus > 0" class="msg__pastille">{{ c.nonLus > 99 ? '99+' : c.nonLus }}</span>
            </span>
          </span>
        </button>
      </div>
    </aside>

    <!-- ── Conversation ouverte ────────────────────────────────────────────────────────────────────────────── -->
    <section class="msg__fil" aria-live="polite">
      <template v-if="selection">
        <header class="msg__fil-entete">
          <v-btn
            v-if="etroit"
            icon="mdi-arrow-left"
            variant="text"
            size="small"
            aria-label="Retour aux conversations"
            @click="ouvrir(null)"
          />
          <span v-if="selection.type === 'fil'" class="msg__avatar msg__avatar--fil"><v-icon icon="mdi-account-group" size="22" /></span>
          <span v-else-if="selection.type === 'groupe'" class="msg__avatar msg__avatar--groupe" :style="{ '--teinte': teinte(selection.groupeId + 3) }"><v-icon icon="mdi-account-multiple" size="22" /></span>
          <span v-else class="msg__avatar" :style="{ '--teinte': teinte(selection.agentId) }">{{ initiales(interlocuteur?.nom ?? '?') }}</span>
          <div class="msg__fil-titres">
            <div class="msg__fil-titre">{{ titreConversation }}</div>
            <div class="msg__fil-sous-titre">
              <template v-if="selection.type === 'fil'">Tous les agents · visible par tous</template>
              <template v-else-if="selection.type === 'groupe'">
                <template v-if="groupe">{{ groupe.membres.length }} membres · {{ groupe.objectif }}</template>
                <template v-else>Groupe de discussion</template>
              </template>
              <template v-else-if="interlocuteur && !interlocuteur.actif">Compte désactivé</template>
              <template v-else>{{ interlocuteur?.fonction || 'Conversation privée' }}</template>
            </div>
          </div>
          <v-spacer />
          <v-btn
            v-if="selection.type === 'groupe' && groupe"
            icon="mdi-information-outline"
            variant="text"
            size="small"
            aria-label="Infos du groupe"
            @click="dialogueInfos = true"
          />
        </header>

        <div ref="zone" class="msg__messages">
          <div v-if="plusAnciens && messages.length" class="msg__anciens">
            <v-btn variant="tonal" size="small" rounded="lg" :loading="chargementAnciens" @click="chargerAnciens">
              Messages précédents
            </v-btn>
          </div>

          <div v-if="chargementMessages" class="msg__vide msg__vide--centre">
            <v-progress-circular indeterminate size="28" width="3" color="primary" />
          </div>
          <div v-else-if="!messages.length" class="msg__vide msg__vide--centre">
            <v-icon icon="mdi-chat-outline" size="40" class="mb-2" />
            <template v-if="selection.type === 'fil'">Aucun message dans le fil général. Lancez la discussion !</template>
            <template v-else-if="selection.type === 'groupe'">
              Aucun message dans ce groupe.<br><span v-if="groupe" class="msg__objectif">Objectif : {{ groupe.objectif }}</span>
            </template>
            <template v-else>Démarrez la conversation avec {{ interlocuteur?.nom ?? 'cet agent' }}.</template>
          </div>

          <template v-for="l in lignes" :key="l.cle">
            <div v-if="l.sorte === 'jour'" class="msg__jour"><span>{{ l.libelle }}</span></div>
            <div
              v-else
              class="msg__rangee"
              :class="{ 'msg__rangee--mien': l.mien, 'msg__rangee--tete': l.tete }"
            >
              <span
                v-if="!l.mien && selection.type !== 'prive'"
                class="msg__avatar msg__avatar--petit"
                :class="{ 'msg__avatar--cache': !l.fin }"
                :style="{ '--teinte': teinte(l.m.auteurId) }"
                aria-hidden="true"
              >{{ initiales(l.m.auteurNom) }}</span>
              <div class="msg__bulle" :class="{ 'msg__bulle--mien': l.mien, 'msg__bulle--fin': l.fin }">
                <div
                  v-if="!l.mien && l.tete && selection.type !== 'prive'"
                  class="msg__auteur"
                  :style="{ color: teinte(l.m.auteurId) }"
                >
                  {{ l.m.auteurNom }}<span v-if="l.m.auteurFonction" class="msg__fonction"> · {{ l.m.auteurFonction }}</span>
                </div>
                <div class="msg__texte"><template v-for="(seg, k) in segments(l.m)" :key="k"><span v-if="seg.id" class="msg__mention" :class="{ 'msg__mention--moi': seg.id === moi, 'msg__mention--mien': l.mien }">{{ seg.t }}</span><template v-else>{{ seg.t }}</template></template></div>
                <div class="msg__heure" :title="new Date(l.m.envoyeLe).toLocaleString('fr-FR')">{{ heure(l.m.envoyeLe) }}</div>
              </div>
            </div>
          </template>
        </div>

        <v-alert v-if="erreur" type="error" variant="tonal" density="compact" closable class="mx-3 mb-2" @click:close="erreur = ''">
          {{ erreur }}
        </v-alert>

        <form ref="zoneSaisie" class="msg__saisie" @submit.prevent="envoyer">
          <div v-if="suggestions.length" class="msg__suggestions" role="listbox" aria-label="Mentionner un agent">
            <button
              v-for="(a, i) in suggestions"
              :key="a.id"
              type="button"
              role="option"
              class="msg__suggestion"
              :class="{ 'msg__suggestion--active': i === indexSuggestion }"
              :aria-selected="i === indexSuggestion"
              @mousedown.prevent="choisirMention(a)"
              @mouseenter="indexSuggestion = i"
            >
              <span class="msg__avatar msg__avatar--petit" :style="{ '--teinte': teinte(a.id) }">{{ initiales(a.nom) }}</span>
              <span class="msg__element-corps">
                <span class="msg__element-nom">{{ a.nom }}</span>
                <span class="msg__element-apercu">{{ a.fonction || 'Agent' }}</span>
              </span>
            </button>
          </div>
          <v-btn
            v-if="candidatsMention.length && peutEcrire"
            icon="mdi-at"
            variant="text"
            size="small"
            class="msg__arobase"
            aria-label="Mentionner un agent"
            title="Mentionner un agent (@)"
            @click="insererArobase"
          />
          <v-textarea
            ref="saisie"
            v-model="texte"
            class="msg__zone-texte"
            :placeholder="peutEcrire ? (candidatsMention.length ? 'Écrire un message… (@ pour mentionner)' : 'Écrire un message…') : 'Ce compte est désactivé : il ne reçoit plus de messages.'"
            :disabled="!peutEcrire"
            variant="solo-filled"
            flat
            rounded="xl"
            density="comfortable"
            rows="1"
            max-rows="6"
            auto-grow
            hide-details
            :counter="texte.length > 3500 ? 4000 : undefined"
            maxlength="4000"
            @keydown="toucheSaisie"
            @keyup="toucheRelachee"
            @click="analyserMention"
            @blur="requeteMention = null"
          />
          <v-btn
            type="submit"
            icon="mdi-send"
            color="primary"
            variant="flat"
            :loading="envoi"
            :disabled="!texte.trim() || !peutEcrire"
            aria-label="Envoyer"
          />
        </form>
        <div v-if="!compact" class="msg__aide">
          Entrée pour envoyer · Maj + Entrée pour aller à la ligne<template v-if="candidatsMention.length"> · @ pour mentionner un agent</template>
        </div>
      </template>

      <div v-else class="msg__vide msg__vide--centre">
        <v-icon icon="mdi-forum-outline" size="44" class="mb-2" />
        Choisissez une conversation.
      </div>
    </section>

    <!-- ── Annuaire des agents ─────────────────────────────────────────────────────────────────────────────── -->
    <v-dialog v-model="dialogueAgents" max-width="460" :fullscreen="display.xs.value" scrollable>
      <v-card rounded="xl">
        <v-card-title class="d-flex align-center">
          <span>Nouvelle conversation</span>
          <v-spacer />
          <v-btn icon="mdi-close" variant="text" size="small" aria-label="Fermer" @click="dialogueAgents = false" />
        </v-card-title>
        <div class="px-4 pb-2">
          <v-text-field
            v-model="rechercheAgent"
            density="compact"
            variant="solo-filled"
            flat
            rounded="lg"
            hide-details
            autofocus
            clearable
            prepend-inner-icon="mdi-magnify"
            placeholder="Nom ou fonction de l'agent"
          />
        </div>
        <v-card-text class="pa-2" style="max-height: 60vh;">
          <div v-if="!agents.length" class="msg__vide"><v-progress-circular indeterminate size="22" width="2" /></div>
          <div v-else-if="!agentsFiltres.length" class="msg__vide">Aucun agent trouvé.</div>
          <button
            v-for="a in agentsFiltres"
            :key="a.id"
            type="button"
            class="msg__element"
            @click="ecrireA(a)"
          >
            <span class="msg__avatar" :style="{ '--teinte': teinte(a.id) }">{{ initiales(a.nom) }}</span>
            <span class="msg__element-corps">
              <span class="msg__element-nom">{{ a.nom }}</span>
              <span class="msg__element-apercu">{{ a.fonction || 'Agent' }}</span>
            </span>
          </button>
        </v-card-text>
      </v-card>
    </v-dialog>

    <!-- ── Création / modification d'un groupe (DFIN, DA) ─────────────────────────────────────────────────── -->
    <v-dialog v-model="dialogueGroupe" max-width="560" :fullscreen="display.xs.value" scrollable>
      <v-card rounded="xl">
        <v-card-title class="d-flex align-center">
          <span>{{ groupeEnEdition ? 'Modifier le groupe' : 'Nouveau groupe de discussion' }}</span>
          <v-spacer />
          <v-btn icon="mdi-close" variant="text" size="small" aria-label="Fermer" @click="dialogueGroupe = false" />
        </v-card-title>
        <v-card-text>
          <v-text-field
            v-model="formGroupe.nom"
            label="Nom du groupe"
            variant="outlined"
            density="comfortable"
            maxlength="120"
            counter="120"
            autofocus
          />
          <v-textarea
            v-model="formGroupe.objectif"
            label="Objectif du groupe"
            placeholder="Ex. : préparer la clôture de l’exercice 2026"
            variant="outlined"
            density="comfortable"
            rows="2"
            auto-grow
            maxlength="1000"
            counter="1000"
            class="mt-2"
          />
          <v-autocomplete
            v-model="formGroupe.membres"
            :items="membresPossibles"
            :loading="!agents.length"
            label="Membres"
            placeholder="Choisir les agents"
            variant="outlined"
            density="comfortable"
            multiple
            chips
            closable-chips
            clearable
            class="mt-2"
            :hint="`${formGroupe.membres.length} agent(s) choisi(s) · vous faites partie du groupe`"
            persistent-hint
          >
            <template #item="{ props: p, item }">
              <v-list-item v-bind="p" :subtitle="item.raw.subtitle">
                <template #prepend>
                  <span class="msg__avatar msg__avatar--petit mr-3" :style="{ '--teinte': teinte(item.raw.value) }">{{ initiales(item.raw.title) }}</span>
                </template>
              </v-list-item>
            </template>
          </v-autocomplete>
          <v-alert v-if="erreurGroupe" type="error" variant="tonal" density="compact" class="mt-3">{{ erreurGroupe }}</v-alert>
        </v-card-text>
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" @click="dialogueGroupe = false">Annuler</v-btn>
          <v-btn color="primary" variant="flat" :loading="enregistrementGroupe" @click="enregistrerGroupe">
            {{ groupeEnEdition ? 'Enregistrer' : 'Créer le groupe' }}
          </v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <!-- ── Infos du groupe ouvert ─────────────────────────────────────────────────────────────────────────── -->
    <v-dialog v-model="dialogueInfos" max-width="480" :fullscreen="display.xs.value" scrollable>
      <v-card v-if="groupe" rounded="xl">
        <v-card-title class="d-flex align-center">
          <span class="text-truncate">{{ groupe.nom }}</span>
          <v-spacer />
          <v-btn icon="mdi-close" variant="text" size="small" aria-label="Fermer" @click="dialogueInfos = false" />
        </v-card-title>
        <v-card-text>
          <div class="msg__section pa-0 mb-1">Objectif</div>
          <p class="msg__objectif-texte">{{ groupe.objectif }}</p>
          <div class="text-caption text-medium-emphasis mt-2">
            Créé par {{ groupe.createur?.nom ?? 'un compte supprimé' }} le {{ new Date(groupe.creeLe).toLocaleDateString('fr-FR') }}
          </div>
          <div class="msg__section pa-0 mt-4 mb-1">{{ groupe.membres.length }} membres</div>
          <div v-for="a in groupe.membres" :key="a.id" class="d-flex align-center ga-3 py-1">
            <span class="msg__avatar msg__avatar--petit" :style="{ '--teinte': teinte(a.id) }">{{ initiales(a.nom) }}</span>
            <div class="msg__element-corps">
              <span class="msg__element-nom">{{ a.nom }}<span v-if="a.id === moi" class="text-medium-emphasis font-weight-regular"> (vous)</span></span>
              <span class="msg__element-apercu">{{ a.actif ? (a.fonction || 'Agent') : 'Compte désactivé' }}</span>
            </div>
            <v-chip v-if="groupe.createur?.id === a.id" size="x-small" variant="tonal" color="primary">Créateur</v-chip>
          </div>
        </v-card-text>
        <v-card-actions class="flex-wrap">
          <v-btn
            v-if="groupe.createur?.id !== moi"
            color="error"
            variant="text"
            prepend-icon="mdi-exit-run"
            @click="confirmation = 'quitter'"
          >
            Quitter
          </v-btn>
          <v-btn v-if="groupe.modifiable" color="error" variant="text" prepend-icon="mdi-delete-outline" @click="confirmation = 'supprimer'">
            Supprimer
          </v-btn>
          <v-spacer />
          <v-btn v-if="groupe.modifiable" color="primary" variant="flat" prepend-icon="mdi-pencil" @click="ouvrirModificationGroupe">
            Modifier
          </v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>

    <v-dialog :model-value="!!confirmation" max-width="440" @update:model-value="confirmation = null">
      <v-card v-if="groupe" rounded="xl">
        <v-card-title>{{ confirmation === 'supprimer' ? 'Supprimer le groupe ?' : 'Quitter le groupe ?' }}</v-card-title>
        <v-card-text>
          <template v-if="confirmation === 'supprimer'">
            « {{ groupe.nom }} » et tous ses messages seront supprimés pour ses {{ groupe.membres.length }} membres.
          </template>
          <template v-else>Vous ne verrez plus « {{ groupe.nom }} » ni ses messages.</template>
        </v-card-text>
        <v-card-actions>
          <v-spacer />
          <v-btn variant="text" @click="confirmation = null">Annuler</v-btn>
          <v-btn color="error" variant="flat" :loading="actionGroupe" @click="confirmerActionGroupe">
            {{ confirmation === 'supprimer' ? 'Supprimer' : 'Quitter' }}
          </v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>
  </div>
</template>

<style scoped>
.msg {
  display: grid;
  grid-template-columns: minmax(260px, 340px) 1fr;
  gap: 16px;
  height: calc(100dvh - var(--mbsc-appbar-h, 60px) - 48px);
  min-height: 480px;
}
.msg--etroit { grid-template-columns: 1fr; height: calc(100dvh - var(--mbsc-appbar-h, 60px) - 24px); min-height: 420px; }
.msg--etroit .msg__fil { display: none; }
.msg--etroit.msg--conversation .msg__liste { display: none; }
.msg--etroit.msg--conversation .msg__fil { display: flex; }

/* ── Colonnes ─────────────────────────────────────────── */
.msg__liste,
.msg__fil {
  display: flex; flex-direction: column; min-height: 0;
  background: var(--surface); border: 1px solid var(--hairline); border-radius: 20px; overflow: hidden;
}

.msg__liste-entete { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding: 16px 16px 10px; }
.msg__titre { margin: 0; font-size: 1.3rem; font-weight: 750; color: var(--ink); letter-spacing: -0.01em; }
.msg__recherche { flex: 0 0 auto; margin: 0 12px 8px; }

.msg__elements { flex: 1; overflow-y: auto; padding: 4px 8px 12px; }
.msg__section { font-size: 0.75rem; font-weight: 650; text-transform: uppercase; letter-spacing: 0.04em; color: var(--ink-faint); padding: 14px 10px 6px; }

.msg__element {
  display: flex; align-items: center; gap: 12px; width: 100%; padding: 10px; border: none; border-radius: 14px;
  background: none; font: inherit; color: inherit; text-align: left; cursor: pointer; transition: background 0.15s;
}
.msg__element:hover { background: var(--surface-2); }
.msg__element:focus-visible { outline: 2px solid var(--color-primary); outline-offset: -2px; }
.msg__element--actif { background: color-mix(in srgb, var(--color-primary) 12%, transparent) !important; }
.msg__element-corps { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px; }
.msg__element-ligne { display: flex; align-items: center; gap: 8px; min-width: 0; }
.msg__element-nom { flex: 1; min-width: 0; font-weight: 650; font-size: 0.93rem; color: var(--ink); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.msg__element-heure { flex: 0 0 auto; font-size: 0.75rem; color: var(--ink-faint); font-variant-numeric: tabular-nums; }
.msg__element-apercu { flex: 1; min-width: 0; font-size: 0.84rem; color: var(--ink-soft); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.msg__element-apercu--fort { color: var(--ink); font-weight: 600; }

.msg__pastille {
  flex: 0 0 auto; min-width: 20px; height: 20px; padding: 0 6px; border-radius: 999px; display: inline-flex;
  align-items: center; justify-content: center; font-size: 0.72rem; font-weight: 700; color: #fff;
  background: var(--color-primary); font-variant-numeric: tabular-nums;
}

.msg__avatar {
  --teinte: var(--color-primary);
  flex: 0 0 auto; width: 44px; height: 44px; border-radius: 50%; display: grid; place-items: center;
  font-size: 0.85rem; font-weight: 700; color: var(--teinte);
  background: color-mix(in srgb, var(--teinte) 16%, transparent);
}
.msg__avatar--fil { color: #fff; background: linear-gradient(135deg, var(--color-primary), color-mix(in srgb, var(--color-primary) 55%, #1e3a8a)); }
.msg__avatar--petit { width: 30px; height: 30px; font-size: 0.7rem; align-self: flex-end; }
.msg__avatar--cache { visibility: hidden; }

/* ── Conversation ─────────────────────────────────────── */
.msg__fil-entete { display: flex; align-items: center; gap: 12px; padding: 12px 16px; border-bottom: 1px solid var(--hairline); }
.msg__fil-titres { min-width: 0; }
.msg__fil-titre { font-weight: 700; color: var(--ink); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.msg__fil-sous-titre { font-size: 0.8rem; color: var(--ink-soft); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }

.msg__messages {
  flex: 1; min-height: 0; overflow-y: auto; padding: 12px 16px 8px; display: flex; flex-direction: column;
  background:
    radial-gradient(circle at 20% 10%, color-mix(in srgb, var(--color-primary) 5%, transparent), transparent 40%),
    var(--surface-2);
}
.msg__anciens { display: flex; justify-content: center; padding: 4px 0 10px; }
.msg__jour { display: flex; justify-content: center; margin: 12px 0 8px; }
.msg__jour span {
  font-size: 0.74rem; font-weight: 600; color: var(--ink-soft); padding: 3px 12px; border-radius: 999px;
  background: var(--surface); border: 1px solid var(--hairline); text-transform: capitalize;
}

.msg__rangee { display: flex; align-items: flex-end; gap: 8px; margin-top: 2px; }
.msg__rangee--tete { margin-top: 10px; }
.msg__rangee--mien { justify-content: flex-end; }

.msg__bulle {
  position: relative; max-width: min(72%, 560px); padding: 7px 12px 6px; border-radius: 18px;
  background: var(--surface); color: var(--ink); border: 1px solid var(--hairline);
  box-shadow: 0 1px 1px rgba(0, 0, 0, 0.04);
}
.msg__bulle--fin { border-bottom-left-radius: 6px; }
.msg__bulle--mien {
  color: #fff; border-color: transparent;
  background: linear-gradient(135deg, var(--color-primary), color-mix(in srgb, var(--color-primary) 78%, #0f766e));
}
.msg__bulle--mien.msg__bulle--fin { border-bottom-left-radius: 18px; border-bottom-right-radius: 6px; }
.msg__auteur { font-size: 0.78rem; font-weight: 700; margin-bottom: 2px; }
.msg__fonction { font-weight: 500; opacity: 0.75; }
.msg__texte { white-space: pre-wrap; overflow-wrap: anywhere; font-size: 0.93rem; line-height: 1.4; }
.msg__heure { margin-top: 2px; text-align: right; font-size: 0.68rem; opacity: 0.65; font-variant-numeric: tabular-nums; }

.msg__saisie { display: flex; align-items: flex-end; gap: 8px; padding: 10px 12px 4px; border-top: 1px solid var(--hairline); }
.msg__zone-texte { flex: 1; }
.msg__aide { padding: 0 16px 8px; font-size: 0.72rem; color: var(--ink-faint); }

.msg__vide { display: flex; flex-direction: column; align-items: center; padding: 18px 12px; color: var(--ink-soft); font-size: 0.88rem; text-align: center; }
.msg__vide--centre { flex: 1; justify-content: center; }
.msg__vide--petit { padding: 6px 12px 10px; font-size: 0.8rem; }
.msg__section--actions { display: flex; align-items: center; justify-content: space-between; padding-right: 2px; }
.msg__avatar--groupe { color: #fff; background: linear-gradient(135deg, var(--teinte), color-mix(in srgb, var(--teinte) 60%, #111827)); }
.msg__objectif { display: inline-block; margin-top: 6px; font-size: 0.82rem; color: var(--ink-faint); max-width: 420px; }
.msg__objectif-texte { margin: 0; white-space: pre-wrap; color: var(--ink); }

/* Mentions « @agent » */
.msg__mention { font-weight: 650; color: var(--color-primary); }
.msg__mention--moi { padding: 0 3px; border-radius: 5px; background: color-mix(in srgb, var(--color-primary) 16%, transparent); }
.msg__mention--mien { color: #fff; text-decoration: underline; text-decoration-color: rgba(255, 255, 255, 0.5); text-underline-offset: 2px; background: none; }
.msg__saisie { position: relative; }
.msg__arobase { align-self: center; flex: 0 0 auto; }
.msg__suggestions {
  position: absolute; left: 12px; right: 12px; bottom: calc(100% + 4px); z-index: 5; max-height: 280px; overflow-y: auto;
  padding: 6px; border-radius: 14px; background: var(--surface); border: 1px solid var(--hairline);
  box-shadow: 0 10px 30px rgba(15, 23, 42, 0.18);
}
.msg__suggestion {
  display: flex; align-items: center; gap: 10px; width: 100%; padding: 7px 8px; border: none; border-radius: 10px;
  background: none; font: inherit; color: inherit; text-align: left; cursor: pointer;
}
.msg__suggestion--active { background: color-mix(in srgb, var(--color-primary) 12%, transparent); }

/* Panneau flottant : remplit le panneau, sans cadre propre. */
.msg--compact { height: 100%; min-height: 0; }
.msg--compact .msg__liste,
.msg--compact .msg__fil { border: none; border-radius: 0; background: transparent; }
.msg--compact .msg__liste-entete { padding: 12px 14px 8px; }
.msg--compact .msg__titre { font-size: 1rem; }
.msg--compact .msg__fil-entete { padding: 8px 10px; }
.msg--compact .msg__bulle { max-width: 82%; }
.msg--compact .msg__saisie { padding-bottom: 10px; }

@media (max-width: 599px) {
  .msg__bulle { max-width: 84%; }
  .msg__aide { display: none; }
  .msg__messages { padding: 10px 10px 6px; }
}
</style>
