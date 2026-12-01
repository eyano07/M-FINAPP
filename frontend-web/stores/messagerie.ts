import { defineStore } from 'pinia'
import { useAuthStore } from '~/stores/auth'

/** Message de la messagerie interne (fil général ou conversation privée). */
export interface MessageItem {
  id: number
  auteurId: number
  auteurNom: string
  auteurFonction?: string | null
  contenu: string
  envoyeLe: string
  /** Agents mentionnés (« @Prénom Nom »). */
  mentions?: Array<{ id: number; nom: string }>
}

/**
 * Événement `messagerie` du flux des notifications : un nouveau message, ou (groupe, `message` nul) un groupe créé,
 * modifié ou supprimé.
 */
export interface EvenementMessagerie {
  canal: 'FIL' | 'PRIVE' | 'GROUPE'
  /** Conversation privée : l'autre participant, vu par l'agent connecté ; groupe : le groupe. Nul pour le fil général. */
  avecId: number | null
  message: MessageItem | null
}

/** Conversation ouverte : le fil général, la conversation privée avec un agent ou un groupe de discussion. */
export type Selection = { type: 'fil' } | { type: 'prive'; agentId: number } | { type: 'groupe'; groupeId: number }

/** Clé d'une conversation : `fil`, `p:<agent>` (conversation privée) ou `g:<groupe>`. */
export function cleConversation(canal: 'FIL' | 'PRIVE' | 'GROUPE', avecId: number | null): string {
  return canal === 'FIL' ? 'fil' : canal === 'GROUPE' ? `g:${avecId}` : `p:${avecId}`
}

/** Paramètres d'adresse de la page /messagerie pour cette conversation. */
export function querySelection(s: Selection | null): Record<string, string> {
  if (s === null) return {}
  if (s.type === 'fil') return { canal: 'fil' }
  if (s.type === 'groupe') return { groupe: String(s.groupeId) }
  return { avec: String(s.agentId) }
}

/**
 * Messagerie interne (29/11/2026) : non-lus du badge du menu et diffusion des messages reçus en direct à la page
 * ouverte. Le flux temps réel est celui des notifications (stores/notifications) ; un relevé périodique des non-lus
 * rattrape un flux coupé.
 */
export const useMessagerieStore = defineStore('messagerie', {
  state: () => ({
    nonLus: 0,
    /** Dernier message reçu en direct et compteur d'événements (la page les surveille). */
    dernier: null as EvenementMessagerie | null,
    evenements: 0,
    /** Conversation affichée à l'écran (ses messages arrivent lus) : clé de cleConversation, ou null. */
    ouverte: null as string | null,
    minuterie: null as ReturnType<typeof setInterval> | null,
  }),

  actions: {
    async chargerNonLus() {
      try {
        const n = await useApi()<{ fil: number; prives: number; total: number }>('/messagerie/non-lus')
        this.nonLus = n.total
      } catch {
        // Best-effort : le badge garde sa valeur.
      }
    },

    /** Relève les non-lus maintenant puis toutes les 60 s (filet de sécurité si le flux temps réel est coupé). */
    demarrer() {
      void this.chargerNonLus()
      if (this.minuterie) return
      this.minuterie = setInterval(() => {
        if (useAuthStore().isAuthenticated) void this.chargerNonLus()
      }, 60_000)
    },

    arreter() {
      if (this.minuterie) clearInterval(this.minuterie)
      this.minuterie = null
    },

    recevoir(evenement: EvenementMessagerie) {
      this.dernier = evenement
      this.evenements++
      const moi = useAuthStore().user?.id
      const visible = import.meta.client && document.visibilityState === 'visible'
      const ouverte = visible && this.ouverte === cleConversation(evenement.canal, evenement.avecId)
      if (evenement.message && evenement.message.auteurId !== moi && !ouverte) this.nonLus++
    },
  },
})
