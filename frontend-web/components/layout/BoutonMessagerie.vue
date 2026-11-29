<script setup lang="ts">
import { useMessagerieStore } from '~/stores/messagerie'
import { estApplicationMobile, routePermiseDansApplication } from '~/utils/applicationMobile'

// Bouton flottant de la messagerie interne (29/11/2026), en bas à droite de toutes les pages, avec la pastille des
// messages non lus (fil général et privés). Masqué sur la page de la messagerie elle-même et à l'impression.
const props = defineProps<{ avecBarreBas?: boolean }>()

const route = useRoute()
const auth = useAuthStore()
const messagerie = useMessagerieStore()

const visible = computed(() => auth.isAuthenticated
  && route.path !== '/messagerie'
  && (!estApplicationMobile() || routePermiseDansApplication('/messagerie', auth.user?.roles ?? [])))
const libelle = computed(() => messagerie.nonLus > 0
  ? `Messagerie : ${messagerie.nonLus} message(s) non lu(s)`
  : 'Messagerie')
</script>

<template>
  <Transition name="bouton-messagerie">
    <nuxt-link
      v-if="visible"
      to="/messagerie"
      class="bouton-messagerie"
      :class="{ 'bouton-messagerie--haut': props.avecBarreBas, 'bouton-messagerie--non-lus': messagerie.nonLus > 0 }"
      :aria-label="libelle"
      :title="libelle"
    >
      <v-icon icon="mdi-forum" size="26" />
      <span v-if="messagerie.nonLus > 0" class="bouton-messagerie__pastille">
        {{ messagerie.nonLus > 99 ? '99+' : messagerie.nonLus }}
      </span>
    </nuxt-link>
  </Transition>
</template>

<style scoped>
.bouton-messagerie {
  position: fixed;
  right: 24px;
  bottom: calc(24px + env(safe-area-inset-bottom, 0px));
  z-index: 1004;
  width: 58px;
  height: 58px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #fff;
  text-decoration: none;
  background: linear-gradient(135deg, var(--color-primary), color-mix(in srgb, var(--color-primary) 70%, #0f766e));
  box-shadow: 0 10px 24px -8px color-mix(in srgb, var(--color-primary) 70%, #000), 0 2px 6px rgba(0, 0, 0, 0.18);
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}
.bouton-messagerie:hover { transform: translateY(-2px) scale(1.04); }
.bouton-messagerie:active { transform: scale(0.96); }
.bouton-messagerie:focus-visible { outline: 3px solid color-mix(in srgb, var(--color-primary) 45%, #fff); outline-offset: 3px; }
/* Application Android (caissier, comptable) : au-dessus de la barre de navigation du bas. */
.bouton-messagerie--haut { right: 16px; bottom: calc(96px + env(safe-area-inset-bottom, 0px)); }
/* Messages non lus : un halo discret attire l'œil. */
.bouton-messagerie--non-lus::after {
  content: ''; position: absolute; inset: 0; border-radius: 50%;
  box-shadow: 0 0 0 0 color-mix(in srgb, var(--color-primary) 55%, transparent);
  animation: halo-messagerie 2.4s ease-out infinite;
}
.bouton-messagerie__pastille {
  position: absolute; top: -3px; right: -3px; min-width: 22px; height: 22px; padding: 0 6px; border-radius: 999px;
  display: inline-flex; align-items: center; justify-content: center; font-size: 0.72rem; font-weight: 700;
  color: #fff; background: #dc2626; border: 2px solid var(--surface, #fff); font-variant-numeric: tabular-nums;
}
@keyframes halo-messagerie {
  0% { box-shadow: 0 0 0 0 color-mix(in srgb, var(--color-primary) 55%, transparent); }
  70%, 100% { box-shadow: 0 0 0 14px transparent; }
}
@media (prefers-reduced-motion: reduce) {
  .bouton-messagerie, .bouton-messagerie--non-lus::after { transition: none; animation: none; }
}
@media (max-width: 599px) {
  .bouton-messagerie { right: 16px; bottom: calc(16px + env(safe-area-inset-bottom, 0px)); width: 54px; height: 54px; }
  .bouton-messagerie--haut { bottom: calc(96px + env(safe-area-inset-bottom, 0px)); }
}
@media print { .bouton-messagerie { display: none; } }

.bouton-messagerie-enter-active, .bouton-messagerie-leave-active { transition: opacity 0.2s, transform 0.2s; }
.bouton-messagerie-enter-from, .bouton-messagerie-leave-to { opacity: 0; transform: scale(0.6); }
</style>
