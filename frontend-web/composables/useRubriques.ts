import { estApplicationMobile, routePermiseDansApplication } from '~/utils/applicationMobile'
import { usePermissionsStore, type ModuleMetier, type NiveauPermission } from '~/stores/permissions'

/**
 * Rubriques à onglets (01/12/2026) : plusieurs pages proches regroupées derrière une seule entrée du menu, puis
 * présentées en onglets en haut de chacune (components/commun/OngletsRubrique.vue ; la trésorerie a sa propre
 * présentation, components/caisse/OngletsTresorerie.vue). Chaque onglet garde son adresse (liens et notifications
 * inchangés) et suit les mêmes règles qu'avant dans le menu : rôles, module activé, application mobile.
 */
export interface OngletRubrique {
  titre: string
  /** Libellé court, pour la grille de boutons sur téléphone. */
  court: string
  icone: string
  to: string
  module?: ModuleMetier
  niveau?: NiveauPermission
  roles?: string[]
}

export interface Rubrique {
  onglets: OngletRubrique[]
  /** Chemins sur lesquels l'entrée du menu reste active (par défaut : les onglets et leurs sous-pages). */
  racines?: string[]
}

export type IdRubrique = 'tresorerie' | 'budgets' | 'livres' | 'etats' | 'finExercice'

const BUDGET_TOUS = ['ADMIN', 'DFIN', 'DA', 'DG', 'COMPTABLE', 'CAISSIER']
const COMPTA = ['ADMIN', 'DFIN', 'DG', 'COMPTABLE']
const COMPTA_DA = ['ADMIN', 'DFIN', 'DA', 'DG', 'COMPTABLE']

export const RUBRIQUES: Record<IdRubrique, Rubrique> = {
  // Écrans d'opération réservés au caissier ; journaux pour qui a le module.
  tresorerie: {
    racines: ['/caisse', '/banque', '/mobile-money'],
    onglets: [
      { titre: 'Caisse', court: 'Caisse', icone: 'mdi-cash-register', to: '/caisse', module: 'CAISSE', niveau: 'ECRITURE', roles: ['CAISSIER'] },
      { titre: 'Journal de caisse', court: 'Journal caisse', icone: 'mdi-notebook-outline', to: '/caisse/journal', module: 'CAISSE' },
      { titre: 'Banque', court: 'Banque', icone: 'mdi-bank', to: '/banque', module: 'BANQUE', roles: ['CAISSIER'] },
      { titre: 'Journal de banque', court: 'Journal banque', icone: 'mdi-notebook-outline', to: '/banque/journal', module: 'BANQUE' },
      { titre: 'Mobile Money', court: 'Mobile Money', icone: 'mdi-cellphone', to: '/mobile-money', module: 'MOBILE_MONEY', roles: ['CAISSIER'] },
      { titre: 'Journal de mobile money', court: 'Journal MM', icone: 'mdi-notebook-outline', to: '/mobile-money/journal', module: 'MOBILE_MONEY' },
    ],
  },
  budgets: {
    racines: ['/budgets'],
    onglets: [
      { titre: 'Budgets', court: 'Budgets', icone: 'mdi-chart-box-outline', to: '/budgets', module: 'BUDGET', roles: BUDGET_TOUS },
      { titre: 'Budget consolidé', court: 'Consolidé', icone: 'mdi-sigma', to: '/budgets/consolide', module: 'BUDGET', roles: BUDGET_TOUS },
      { titre: 'Simulations', court: 'Simulations', icone: 'mdi-flask-outline', to: '/budgets/simulations', module: 'BUDGET', roles: ['COMPTABLE', 'DFIN'] },
      { titre: 'Projets à budgéter', court: 'Projets', icone: 'mdi-briefcase-plus-outline', to: '/budgets/projets', module: 'BUDGET', roles: ['COMPTABLE', 'DFIN'] },
      { titre: 'Services budgétaires', court: 'Services', icone: 'mdi-account-group-outline', to: '/budgets/services', module: 'BUDGET', roles: BUDGET_TOUS },
    ],
  },
  // Comptabilité : grand livre et journaux.
  livres: {
    onglets: [
      { titre: 'GL par compte', court: 'Grand livre', icone: 'mdi-book-account-outline', to: '/comptabilite/grand-livre', module: 'COMPTABILITE', roles: COMPTA },
      { titre: 'Livre-journal', court: 'Livre-journal', icone: 'mdi-notebook-outline', to: '/comptabilite/livre-journal', module: 'COMPTABILITE', roles: COMPTA },
      { titre: 'Journal des comptes', court: 'Journal comptes', icone: 'mdi-book-search-outline', to: '/comptabilite/journal-compte', module: 'COMPTABILITE', roles: COMPTA_DA },
    ],
  },
  // Comptabilité : balance, états de synthèse et analytique.
  etats: {
    onglets: [
      { titre: 'Balance de vérification', court: 'Balance', icone: 'mdi-table-check', to: '/comptabilite/balance-verification', module: 'COMPTABILITE', roles: COMPTA },
      { titre: 'Compte de résultat', court: 'Résultat', icone: 'mdi-finance', to: '/comptabilite/compte-resultat', module: 'COMPTABILITE', roles: COMPTA },
      { titre: 'Bilan', court: 'Bilan', icone: 'mdi-scale-balance', to: '/comptabilite/bilan', module: 'COMPTABILITE', roles: COMPTA },
      { titre: 'États financiers', court: 'États financiers', icone: 'mdi-file-document-multiple-outline', to: '/comptabilite/etats-financiers', module: 'COMPTABILITE', roles: ['ADMIN', 'DFIN'] },
      { titre: 'Comptabilité analytique', court: 'Analytique', icone: 'mdi-chart-tree', to: '/comptabilite/analytique', module: 'COMPTABILITE', roles: COMPTA_DA },
    ],
  },
  // Comptabilité : fin d'exercice.
  finExercice: {
    onglets: [
      { titre: 'Régularisations', court: 'Régularisations', icone: 'mdi-calendar-sync-outline', to: '/comptabilite/regularisations', module: 'COMPTABILITE', roles: COMPTA_DA },
      { titre: 'Clôture', court: 'Clôture', icone: 'mdi-lock-outline', to: '/comptabilite/cloture', module: 'COMPTABILITE', roles: COMPTA_DA },
    ],
  },
}

/** Chemins sur lesquels l'entrée de cette rubrique est active. */
export function racinesRubrique(id: IdRubrique): string[] {
  const r = RUBRIQUES[id]
  return r.racines ?? r.onglets.map(o => o.to)
}

/** Vrai si ce chemin appartient à la rubrique (une de ses racines ou une sous-page). */
export function cheminDansRubrique(id: IdRubrique, chemin: string): boolean {
  return racinesRubrique(id).some(r => chemin === r || chemin.startsWith(`${r}/`))
}

/** Onglets de cette rubrique que l'agent connecté peut ouvrir. */
export function useOngletsRubrique(id: IdRubrique) {
  const auth = useAuthStore()
  const permissions = usePermissionsStore()
  const application = estApplicationMobile()
  return computed(() => RUBRIQUES[id].onglets.filter((o) => {
    if (application && !routePermiseDansApplication(o.to, auth.user?.roles ?? [])) return false
    if (o.roles && !auth.hasAnyRole(o.roles)) return false
    return !o.module || permissions.satisfait(permissions.niveau(o.module), o.niveau ?? 'LECTURE')
  }))
}
