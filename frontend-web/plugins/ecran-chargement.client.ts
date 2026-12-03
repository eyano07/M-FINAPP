import { requetesApiEnCours } from '~/composables/useApi'

/**
 * Écran de chargement unique (03/12/2026), comme Gmail : le logo animé et sa barre (spa-loading-template.html) restent
 * affichés, sans coupure ni second écran, jusqu'à ce que la première page ait reçu ses données ; puis fondu.
 *
 * Fin : première navigation faite et plus aucune requête API depuis 300 ms, l'animation jouée en entier (1,9 s) ; au plus tard 12 s (serveur lent ou
 * injoignable : la page affiche alors son propre message).
 */
export default defineNuxtPlugin((nuxtApp) => {
  const ecran = () => document.getElementById('mf-chargement')
  if (!ecran()) return

  let fini = false
  let attente: ReturnType<typeof setTimeout> | null = null
  let navigationFaite = false

  // L'animation (le « M » qui s'ouvre en flèche) se joue en entier même quand les données arrivent vite.
  const DUREE_MINIMALE = 1900

  function terminer() {
    if (fini) return
    const reste = DUREE_MINIMALE - performance.now()
    if (reste > 0) {
      setTimeout(terminer, reste)
      return
    }
    fini = true
    const e = ecran()
    if (!e) return
    e.classList.add('mf-chargement--sortie')
    setTimeout(() => {
      e.remove()
      document.getElementById('mf-chargement-style')?.remove()
    }, 500)
  }

  function verifier() {
    if (attente) { clearTimeout(attente); attente = null }
    if (fini || !navigationFaite || requetesApiEnCours.value > 0) return
    attente = setTimeout(() => { if (requetesApiEnCours.value === 0) terminer() }, 300)
  }

  watch(requetesApiEnCours, verifier)
  nuxtApp.hook('app:mounted', () => {
    // Laisse la première page monter et lancer ses appels.
    setTimeout(() => { navigationFaite = true; verifier() }, 150)
  })
  setTimeout(terminer, 12000)
})
