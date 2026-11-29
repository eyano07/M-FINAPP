<script setup lang="ts">
import { useDisplay } from 'vuetify'
import { useMessagerieStore, type Selection } from '~/stores/messagerie'
import { estApplicationMobile, routePermiseDansApplication } from '~/utils/applicationMobile'

// Messagerie interne (29/11/2026) : bouton flottant en bas à droite de toutes les pages (site et applications
// Android), avec la pastille des non-lus. Il ouvre la messagerie dans un panneau flottant ancré en bas à droite, comme
// la fenêtre de rédaction de Gmail : réduire (barre de titre seule), agrandir (page /messagerie), fermer. Sur
// téléphone, le panneau occupe tout l'écran. Masqué sur la page de la messagerie elle-même et à l'impression.
const props = defineProps<{ avecBarreBas?: boolean }>()

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const display = useDisplay()
const messagerie = useMessagerieStore()

const permis = computed(() => auth.isAuthenticated
  && route.path !== '/messagerie'
  && (!estApplicationMobile() || routePermiseDansApplication('/messagerie', auth.user?.roles ?? [])))

/** ferme : seul le bouton ; ouvert : panneau complet ; reduit : barre de titre seule, en bas à droite. */
const etat = ref<'ferme' | 'ouvert' | 'reduit'>('ferme')
/** Conversation ouverte dans le panneau, gardée d'une ouverture à l'autre. */
const selection = ref<Selection | null>(null)
const plein = computed(() => display.xs.value)

// Passage sur la page de la messagerie (agrandir, notification, menu) : le panneau se ferme.
watch(() => route.path, (chemin) => { if (chemin === '/messagerie') etat.value = 'ferme' })

function basculer() {
  etat.value = etat.value === 'ouvert' ? 'reduit' : 'ouvert'
}
function agrandir() {
  const s = selection.value
  const query = s === null ? {} : s.type === 'fil' ? { canal: 'fil' } : { avec: String(s.agentId) }
  etat.value = 'ferme'
  void router.push({ path: '/messagerie', query })
}
function fermer() {
  etat.value = 'ferme'
}
function toucheEchap(e: KeyboardEvent) {
  if (e.key === 'Escape' && etat.value === 'ouvert') etat.value = 'reduit'
}

const libelle = computed(() => messagerie.nonLus > 0
  ? `Messagerie : ${messagerie.nonLus} message(s) non lu(s)`
  : 'Messagerie')
const pastille = computed(() => (messagerie.nonLus > 99 ? '99+' : String(messagerie.nonLus)))
</script>

<template>
  <template v-if="permis">
    <!-- Bouton : visible tant que le panneau est fermé. -->
    <Transition name="bouton-messagerie">
      <button
        v-if="etat === 'ferme'"
        type="button"
        class="bouton-messagerie"
        :class="{ 'bouton-messagerie--haut': props.avecBarreBas, 'bouton-messagerie--non-lus': messagerie.nonLus > 0 }"
        :aria-label="libelle"
        :title="libelle"
        @click="etat = 'ouvert'"
      >
        <v-icon icon="mdi-forum" size="26" />
        <span v-if="messagerie.nonLus > 0" class="bouton-messagerie__pastille">{{ pastille }}</span>
      </button>
    </Transition>

    <!-- Panneau flottant (ouvert ou réduit à sa barre de titre). -->
    <Transition name="panneau-messagerie">
      <section
        v-if="etat !== 'ferme'"
        class="panneau-messagerie"
        :class="{
          'panneau-messagerie--reduit': etat === 'reduit',
          'panneau-messagerie--plein': plein && etat === 'ouvert',
          'panneau-messagerie--haut': props.avecBarreBas,
        }"
        role="dialog"
        aria-label="Messagerie"
        @keydown="toucheEchap"
      >
        <header class="panneau-messagerie__barre" @click="etat === 'reduit' && basculer()">
          <v-icon icon="mdi-forum" size="18" />
          <span class="panneau-messagerie__titre">Messagerie</span>
          <span v-if="messagerie.nonLus > 0 && etat === 'reduit'" class="panneau-messagerie__pastille">{{ pastille }}</span>
          <span class="panneau-messagerie__espace" />
          <button
            v-if="!plein"
            type="button"
            class="panneau-messagerie__action"
            :aria-label="etat === 'reduit' ? 'Déplier' : 'Réduire'"
            :title="etat === 'reduit' ? 'Déplier' : 'Réduire'"
            @click.stop="basculer"
          >
            <v-icon :icon="etat === 'reduit' ? 'mdi-chevron-up' : 'mdi-minus'" size="18" />
          </button>
          <button
            type="button"
            class="panneau-messagerie__action"
            aria-label="Ouvrir en plein écran"
            title="Ouvrir en plein écran"
            @click.stop="agrandir"
          >
            <v-icon icon="mdi-arrow-expand" size="16" />
          </button>
          <button
            type="button"
            class="panneau-messagerie__action"
            aria-label="Fermer"
            title="Fermer"
            @click.stop="fermer"
          >
            <v-icon icon="mdi-close" size="18" />
          </button>
        </header>
        <div v-if="etat === 'ouvert'" class="panneau-messagerie__corps">
          <MessageriePanneauMessagerie v-model:selection="selection" compact />
        </div>
      </section>
    </Transition>
  </template>
</template>

<style scoped>
/* ── Bouton ─────────────────────────────────────────────── */
.bouton-messagerie {
  position: fixed;
  right: 24px;
  bottom: calc(24px + env(safe-area-inset-bottom, 0px));
  z-index: 1004;
  width: 58px;
  height: 58px;
  border: none;
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #fff;
  cursor: pointer;
  background: linear-gradient(135deg, var(--color-primary), color-mix(in srgb, var(--color-primary) 70%, #0f766e));
  box-shadow: 0 10px 24px -8px color-mix(in srgb, var(--color-primary) 70%, #000), 0 2px 6px rgba(0, 0, 0, 0.18);
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}
.bouton-messagerie:hover { transform: translateY(-2px) scale(1.04); }
.bouton-messagerie:active { transform: scale(0.96); }
.bouton-messagerie:focus-visible { outline: 3px solid color-mix(in srgb, var(--color-primary) 45%, #fff); outline-offset: 3px; }
/* Application Android (caissier, comptable) : au-dessus de la barre de navigation du bas. */
.bouton-messagerie--haut { right: 16px; bottom: calc(96px + env(safe-area-inset-bottom, 0px)); }
.bouton-messagerie--non-lus::after {
  content: ''; position: absolute; inset: 0; border-radius: 50%;
  animation: halo-messagerie 2.4s ease-out infinite;
}
.bouton-messagerie__pastille,
.panneau-messagerie__pastille {
  min-width: 22px; height: 22px; padding: 0 6px; border-radius: 999px;
  display: inline-flex; align-items: center; justify-content: center; font-size: 0.72rem; font-weight: 700;
  color: #fff; background: #dc2626; font-variant-numeric: tabular-nums;
}
.bouton-messagerie__pastille { position: absolute; top: -3px; right: -3px; border: 2px solid var(--surface, #fff); }
@keyframes halo-messagerie {
  0% { box-shadow: 0 0 0 0 color-mix(in srgb, var(--color-primary) 55%, transparent); }
  70%, 100% { box-shadow: 0 0 0 14px transparent; }
}

/* ── Panneau flottant (façon fenêtre de rédaction de Gmail) ─────────── */
.panneau-messagerie {
  position: fixed;
  right: 24px;
  bottom: 0;
  z-index: 1006;
  width: 400px;
  height: min(620px, calc(100dvh - var(--mbsc-appbar-h, 60px) - 24px));
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border-radius: 16px 16px 0 0;
  background: var(--surface);
  border: 1px solid var(--hairline);
  border-bottom: none;
  box-shadow: 0 18px 50px -12px rgba(0, 0, 0, 0.45), 0 4px 14px rgba(0, 0, 0, 0.18);
}
.panneau-messagerie--reduit { height: auto; width: 300px; }
.panneau-messagerie--haut { bottom: calc(84px + env(safe-area-inset-bottom, 0px)); border-radius: 16px; border-bottom: 1px solid var(--hairline); }
/* Téléphone : plein écran, au-dessus de la barre du haut. */
.panneau-messagerie--plein {
  inset: 0; width: auto; height: 100dvh; border-radius: 0; border: none; z-index: 2000;
  padding-bottom: env(safe-area-inset-bottom, 0px);
}

.panneau-messagerie__barre {
  flex: 0 0 auto; display: flex; align-items: center; gap: 8px; height: 46px; padding: 0 6px 0 14px;
  color: #fff; cursor: default; user-select: none;
  background: linear-gradient(135deg, var(--color-primary), color-mix(in srgb, var(--color-primary) 72%, #0f766e));
}
.panneau-messagerie--reduit .panneau-messagerie__barre { cursor: pointer; }
.panneau-messagerie__titre { font-weight: 650; font-size: 0.95rem; }
.panneau-messagerie__espace { flex: 1; }
.panneau-messagerie__action {
  width: 32px; height: 32px; border: none; border-radius: 8px; display: grid; place-items: center;
  color: inherit; background: none; cursor: pointer; transition: background 0.15s;
}
.panneau-messagerie__action:hover { background: rgba(255, 255, 255, 0.16); }
.panneau-messagerie__action:focus-visible { outline: 2px solid #fff; outline-offset: -2px; }
.panneau-messagerie__corps { flex: 1; min-height: 0; display: flex; flex-direction: column; }
.panneau-messagerie__corps > * { flex: 1; }

@media (prefers-reduced-motion: reduce) {
  .bouton-messagerie, .bouton-messagerie--non-lus::after { transition: none; animation: none; }
}
@media (max-width: 599px) {
  .bouton-messagerie { right: 16px; bottom: calc(16px + env(safe-area-inset-bottom, 0px)); width: 54px; height: 54px; }
  .bouton-messagerie--haut { bottom: calc(96px + env(safe-area-inset-bottom, 0px)); }
  .panneau-messagerie--reduit { right: 12px; }
}
@media print { .bouton-messagerie, .panneau-messagerie { display: none; } }

.bouton-messagerie-enter-active, .bouton-messagerie-leave-active { transition: opacity 0.2s, transform 0.2s; }
.bouton-messagerie-enter-from, .bouton-messagerie-leave-to { opacity: 0; transform: scale(0.6); }
.panneau-messagerie-enter-active, .panneau-messagerie-leave-active { transition: opacity 0.2s, transform 0.22s ease; }
.panneau-messagerie-enter-from, .panneau-messagerie-leave-to { opacity: 0; transform: translateY(24px); }
</style>
