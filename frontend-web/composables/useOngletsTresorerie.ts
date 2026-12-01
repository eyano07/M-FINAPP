import { estApplicationMobile, routePermiseDansApplication } from '~/utils/applicationMobile'
import { usePermissionsStore, type ModuleMetier, type NiveauPermission } from '~/stores/permissions'

/**
 * Trésorerie (01/12/2026) : une seule entrée « Trésorerie » dans le menu, puis la caisse, la banque, le mobile money
 * et leurs journaux en onglets en haut de ces pages (components/caisse/OngletsTresorerie.vue). Chaque onglet garde son
 * adresse et suit les mêmes règles qu'avant dans le menu : les écrans d'opération restent réservés au caissier, les
 * journaux à qui a le module.
 */
export interface OngletTresorerie {
  titre: string
  icone: string
  to: string
  module: ModuleMetier
  niveau?: NiveauPermission
  roles?: string[]
}

export const ONGLETS_TRESORERIE: OngletTresorerie[] = [
  { titre: 'Caisse', icone: 'mdi-cash-register', to: '/caisse', module: 'CAISSE', niveau: 'ECRITURE', roles: ['CAISSIER'] },
  { titre: 'Journal de caisse', icone: 'mdi-notebook-outline', to: '/caisse/journal', module: 'CAISSE' },
  { titre: 'Banque', icone: 'mdi-bank', to: '/banque', module: 'BANQUE', roles: ['CAISSIER'] },
  { titre: 'Journal de banque', icone: 'mdi-notebook-outline', to: '/banque/journal', module: 'BANQUE' },
  { titre: 'Mobile Money', icone: 'mdi-cellphone', to: '/mobile-money', module: 'MOBILE_MONEY', roles: ['CAISSIER'] },
  { titre: 'Journal de mobile money', icone: 'mdi-notebook-outline', to: '/mobile-money/journal', module: 'MOBILE_MONEY' },
]

/** Racines des pages de trésorerie (entrée du menu active sur toutes). */
export const RACINES_TRESORERIE = ['/caisse', '/banque', '/mobile-money']

/** Onglets que l'agent connecté peut ouvrir (rôle, module activé, application mobile). */
export function useOngletsTresorerie() {
  const auth = useAuthStore()
  const permissions = usePermissionsStore()
  const application = estApplicationMobile()
  return computed(() => ONGLETS_TRESORERIE.filter((o) => {
    if (application && !routePermiseDansApplication(o.to, auth.user?.roles ?? [])) return false
    if (o.roles && !auth.hasAnyRole(o.roles)) return false
    return permissions.satisfait(permissions.niveau(o.module), o.niveau ?? 'LECTURE')
  }))
}
