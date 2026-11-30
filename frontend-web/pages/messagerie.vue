<script setup lang="ts">
import { querySelection, type Selection } from '~/stores/messagerie'

// Messagerie interne (29/11/2026) : page plein écran, ouverte à tout compte connecté (aucun rôle ni module). La
// conversation ouverte est dans l'adresse (?canal=fil, ?avec=<agent> ou ?groupe=<groupe>), cible des notifications. Le même contenu
// s'ouvre aussi dans le panneau flottant du bouton en bas à droite (components/layout/BoutonMessagerie.vue).
definePageMeta({})

const route = useRoute()
const router = useRouter()

const selection = computed<Selection | null>(() => {
  const avec = Number(route.query.avec)
  if (Number.isInteger(avec) && avec > 0) return { type: 'prive', agentId: avec }
  const groupe = Number(route.query.groupe)
  if (Number.isInteger(groupe) && groupe > 0) return { type: 'groupe', groupeId: groupe }
  if (route.query.canal === 'fil') return { type: 'fil' }
  return null
})

function choisir(s: Selection | null) {
  void router.replace({ path: '/messagerie', query: querySelection(s) })
}
</script>

<template>
  <MessageriePanneauMessagerie :selection="selection" @update:selection="choisir" />
</template>
