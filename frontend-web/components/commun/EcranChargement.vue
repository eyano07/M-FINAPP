<script setup lang="ts">
/**
 * Écran de chargement du démarrage (03/12/2026) : à l'ouverture du site, le logo animé reste affiché (comme Gmail) tant
 * que la première page n'a pas reçu ses données, au lieu de montrer la page vide. Il prend la suite de
 * spa-loading-template.html (affiché pendant le téléchargement de l'application), avec la même apparence.
 *
 * Il disparaît quand la première navigation est terminée et qu'aucune requête API n'est en cours depuis un court
 * instant ; au plus tard après 12 s (serveur lent ou injoignable : la page affiche alors son propre message).
 */
import { requetesApiEnCours } from '~/composables/useApi'
import '~/assets/chargement/ecran-chargement.css'

const visible = ref(true)
const sortie = ref(false)
const router = useRouter()
let navigationFaite = false
let attente: ReturnType<typeof setTimeout> | null = null

function terminer() {
  if (sortie.value) return
  sortie.value = true
  setTimeout(() => { visible.value = false }, 480)
}

function verifier() {
  if (attente) { clearTimeout(attente); attente = null }
  if (!navigationFaite || requetesApiEnCours.value > 0) return
  // Calme : plus aucune requête pendant 300 ms (une page enchaîne parfois plusieurs appels).
  attente = setTimeout(() => { if (requetesApiEnCours.value === 0) terminer() }, 300)
}

onMounted(async () => {
  await router.isReady()
  // Laisse la page monter et lancer ses premiers appels.
  await nextTick()
  setTimeout(() => { navigationFaite = true; verifier() }, 150)
  setTimeout(terminer, 12000)
})
watch(requetesApiEnCours, verifier)
onBeforeUnmount(() => { if (attente) clearTimeout(attente) })
</script>

<template>
  <div v-if="visible" class="mf-chargement mf-chargement--suite" :class="{ 'mf-chargement--sortie': sortie }" role="status" aria-label="Chargement de M-FINAPP">
    <svg class="mf-chargement__logo" viewBox="0 0 120 120" aria-hidden="true">
      <rect class="mf-chargement__fond" width="120" height="120" rx="28" fill="#0B2545" />
      <path class="mf-chargement__trait mf-chargement__trait--gauche" d="M28 90 V36 L60 66" stroke="#FFFFFF" stroke-width="13" />
      <path class="mf-chargement__trait mf-chargement__trait--jambe" d="M92 90 V36" stroke="#FFFFFF" stroke-width="13" />
      <path class="mf-chargement__trait mf-chargement__trait--diagonale" d="M60 66 L94 32" stroke="#10B981" stroke-width="13" />
      <path class="mf-chargement__trait mf-chargement__trait--pointe" d="M76 30 H96 V50" stroke="#10B981" stroke-width="10" />
    </svg>
    <div class="mf-chargement__nom"><b>M-FINAPP</b></div>
    <div class="mf-chargement__barre" />
  </div>
</template>
