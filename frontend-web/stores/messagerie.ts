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
}

/** Nouveau message reçu en direct (événement `messagerie` du flux des notifications). */
export interface EvenementMessagerie {
  canal: 'FIL' | 'PRIVE'
  /** Conversation privée : l'autre participant, vu par l'agent connecté. Nul pour le fil général. */
  avecId: number | null
  message: MessageItem
}

/** Conversation ouverte : le fil général ou la conversation privée avec un agent. */
export type Selection = { type: 'fil' } | { type: 'prive'; agentId: number }

/** Clé d'une conversation : `fil` pour le fil général, `p:<agent>` pour une conversation privée. */
export function cleConversation(canal: 'FIL' | 'PRIVE', avecId: number | null): string {
  return canal === 'FIL' ? 'fil' : `p:${avecId}`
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
      if (evenement.message.auteurId !== moi && !ouverte) this.nonLus++
    },
  },
})
