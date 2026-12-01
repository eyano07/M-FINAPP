<script setup lang="ts">
import { useExerciceStore } from '~/stores/exercice'
// StockService.listerMouvements exclut le caissier, qui a pourtant le
// module en LECTURE pour le catalogue : sans ce controle il voyait la page.
definePageMeta({ module: 'LOGISTIQUE', roles: ['LOGISTIQUE', 'DFIN', 'DA', 'DG', 'COMPTABLE', 'RESP_CUISINE', 'RESP_BAR', 'ADMIN'] })

interface Mouvement {
  id: number
  reference: string
  type: string
  dateMouvement: string
  libelle?: string
  statut: string
  pieceReference?: string
  /** Validé et hors de toute opération (vente, production, camion) qui doive l'annuler elle-même. */
  annulable: boolean
  /** Porte sur un plat, une boisson ou une provision : seul l'administrateur l'annule d'ici. */
  moduleRestaurant: boolean
}

const api = useApi()
const dialogues = useDialogues()
const auth = useAuthStore()
const loading = ref(false)
const erreur = ref('')
const mouvements = ref<Mouvement[]>([])

// Mêmes rôles que StockService (créer, valider, annuler). L'administrateur y
// est le dernier recours pour les articles du module Restaurant — voir
// StockService.exigerHorsModuleDedie.
const canWrite = computed(() => auth.hasAnyRole(['LOGISTIQUE', 'ADMIN']))
const estAdmin = computed(() => auth.hasRole('ADMIN'))
const peutAnnuler = (m: Mouvement) =>
  m.statut === 'VALIDE' && m.annulable && (!m.moduleRestaurant || estAdmin.value)
function motifNonAnnulable(m: Mouvement): string | null {
  if (m.statut !== 'VALIDE') return null
  if (!m.annulable) return "Appartient à une vente, une production, un camion ou une perte de boisson : s'annule depuis cette opération."
  if (m.moduleRestaurant && !estAdmin.value) return "Article du module Restaurant : s'annule depuis ses écrans."
  return null
}

const statutColor: Record<string, string> = {
  BROUILLON: 'grey',
  VALIDE: 'success',
  ANNULE: 'error',
}
const typeColor: Record<string, string> = {
  ENTREE: 'teal',
  SORTIE: 'orange',
  TRANSFERT: 'indigo',
}

async function charger() {
  loading.value = true
  erreur.value = ''
  try {
    // Ancien exercice choisi dans la barre du haut : ses mouvements seulement.
    mouvements.value = (await api<Mouvement[]>('/logistique/mouvements')).filter(m => useExerciceStore().dansExercice(m.dateMouvement))
  } catch (e: any) {
    erreur.value = e?.data?.message || 'Impossible de charger les mouvements.'
  } finally {
    loading.value = false
  }
}
onMounted(charger)

async function valider(id: number) {
  erreur.value = ''
  try {
    await api(`/logistique/mouvements/${id}/valider`, { method: 'POST' })
    await charger()
  } catch (e: any) {
    erreur.value = e?.data?.message || 'Validation impossible.'
  }
}

async function annuler(id: number) {
  const confirme = await dialogues.confirmer({
    titre: 'Annuler ce mouvement ?',
    message: 'Les stocks et écritures seront extournés.',
    bouton: 'Annuler le mouvement',
    abandon: 'Retour',
    nature: 'danger',
    icone: 'mdi-cancel',
  })
  if (!confirme) return
  erreur.value = ''
  try {
    await api(`/logistique/mouvements/${id}/annuler`, { method: 'POST' })
    await charger()
  } catch (e: any) {
    erreur.value = e?.data?.message || 'Annulation impossible.'
  }
}

function fmtDate(d: string) {
  return new Date(d).toLocaleDateString('fr-FR')
}
</script>

<template>
  <div>
    <CommunOngletsRubrique rubrique="stock" />
    <div class="page-head">
      <div>
        <h1 class="page-title">Mouvements de stock</h1>
        <p class="page-sub">Entrées, sorties et transferts (inventaire permanent)</p>
      </div>
      <v-btn v-if="canWrite" color="primary" prepend-icon="mdi-plus" to="/logistique/mouvements/nouvelle">
        Nouveau mouvement
      </v-btn>
    </div>

    <v-alert v-if="erreur" type="error" variant="tonal" class="mb-4">{{ erreur }}</v-alert>

    <v-card class="classroom-card">
      <v-data-table
        :headers="[
          { title: 'Référence', key: 'reference' },
          { title: 'Type', key: 'type' },
          { title: 'Date', key: 'dateMouvement' },
          { title: 'Libellé', key: 'libelle' },
          { title: 'Statut', key: 'statut' },
          { title: 'Pièce', key: 'pieceReference' },
          { title: 'Actions', key: 'actions', sortable: false },
        ]"
        :items="mouvements"
        :loading="loading"
        items-per-page="15"
      >
        <template #item.type="{ item }">
          <v-chip :color="typeColor[item.type] || 'grey'" size="small" variant="flat">{{ item.type }}</v-chip>
        </template>
        <template #item.dateMouvement="{ item }">{{ fmtDate(item.dateMouvement) }}</template>
        <template #item.statut="{ item }">
          <v-chip :color="statutColor[item.statut] || 'grey'" size="small" variant="flat">{{ item.statut }}</v-chip>
        </template>
        <template #item.pieceReference="{ item }">{{ item.pieceReference || '—' }}</template>
        <template #item.actions="{ item }">
          <div v-if="canWrite" class="d-flex ga-1">
            <v-btn v-if="item.statut === 'BROUILLON'" size="small" color="success" variant="tonal" @click="valider(item.id)">
              Valider
            </v-btn>
            <v-btn v-if="peutAnnuler(item)" size="small" color="error" variant="tonal" @click="annuler(item.id)">
              Annuler
            </v-btn>
            <v-icon
              v-else-if="motifNonAnnulable(item)"
              icon="mdi-lock-outline"
              size="18"
              class="text-medium-emphasis"
              :title="motifNonAnnulable(item)!"
              :aria-label="motifNonAnnulable(item)!"
            />
          </div>
        </template>
      </v-data-table>
    </v-card>
  </div>
</template>
