<script setup lang="ts">
/**
 * Charges préconfigurées des notes de frais (18/12/2026) : le DFIN (ou l'administrateur) nomme les charges courantes et
 * les relie à un compte de charge, au besoin un sous-compte dédié créé pour elles. Le comptable choisit ensuite la charge
 * par son nom dans la note de frais, sans avoir à connaître le compte.
 */
import { estContrepartieDecaissement } from '~/utils/contrepartieTresorerie'

definePageMeta({ roles: ['ADMIN', 'DFIN'] })
useHead({ title: 'Charges des notes de frais' })

interface Charge { id: number, libelle: string, compteNumero: string, compteLibelle: string, description: string | null,
  actif: boolean, creePar: string | null, creeLe: string | null }

const api = useApi()
const dialogues = useDialogues()
const charges = ref<Charge[]>([])
const chargement = ref(false)
const erreur = ref('')
const succes = ref('')
const recherche = ref('')

const affichees = computed(() => {
  const q = recherche.value.trim().toLowerCase()
  return charges.value.filter(c => !q || `${c.libelle} ${c.compteNumero} ${c.compteLibelle}`.toLowerCase().includes(q))
})

async function charger() {
  chargement.value = true
  try {
    charges.value = await api<Charge[]>('/notes-frais/charges-predefinies', { query: { toutes: true } })
  } catch (e) {
    erreur.value = messageErreurApi(e, 'Impossible de charger les charges.')
  } finally {
    chargement.value = false
  }
}
onMounted(charger)

const form = reactive({ ouvert: false, id: null as number | null, libelle: '', compteNumero: null as string | null,
  sousCompte: true, description: '', actif: true, envoi: false, erreur: '' })
function ouvrir(c?: Charge) {
  Object.assign(form, c
    ? { ouvert: true, id: c.id, libelle: c.libelle, compteNumero: c.compteNumero, sousCompte: false, description: c.description || '', actif: c.actif, erreur: '' }
    : { ouvert: true, id: null, libelle: '', compteNumero: null, sousCompte: true, description: '', actif: true, erreur: '' })
}
async function enregistrer() {
  form.envoi = true
  form.erreur = ''
  try {
    const body = { libelle: form.libelle.trim(), compteNumero: form.compteNumero, sousCompte: form.sousCompte,
      description: form.description.trim() || null, actif: form.actif }
    const c = await api<Charge>(form.id ? `/notes-frais/charges-predefinies/${form.id}` : '/notes-frais/charges-predefinies',
      { method: form.id ? 'PUT' : 'POST', body })
    form.ouvert = false
    succes.value = `Charge « ${c.libelle} » enregistrée sur le compte ${c.compteNumero} — ${c.compteLibelle}.`
    await charger()
  } catch (e) {
    form.erreur = messageErreurApi(e, "La charge n'a pas été enregistrée.")
  } finally {
    form.envoi = false
  }
}
async function supprimer(c: Charge) {
  if (!(await dialogues.confirmer({ titre: 'Retirer cette charge ?', bouton: 'Retirer', nature: 'danger',
    message: `« ${c.libelle} » ne sera plus proposée dans les notes de frais. Les notes déjà saisies gardent leur compte, et le compte ${c.compteNumero} reste dans le plan comptable.` }))) return
  try {
    await api(`/notes-frais/charges-predefinies/${c.id}`, { method: 'DELETE' })
    succes.value = `Charge « ${c.libelle} » retirée.`
    await charger()
  } catch (e) {
    erreur.value = messageErreurApi(e, "La charge n'a pas été retirée.")
  }
}
</script>

<template>
  <div>
    <CommunOngletsRubrique rubrique="configuration" />
    <div class="page-head">
      <div>
        <h1 class="page-title">Charges des notes de frais</h1>
        <p class="page-sub">Les charges que le comptable choisit par leur nom dans une note de frais, chacune reliée à son compte</p>
      </div>
      <v-btn color="primary" prepend-icon="mdi-plus" rounded="lg" @click="ouvrir()">Nouvelle charge</v-btn>
    </div>

    <v-alert v-if="erreur" type="error" variant="tonal" class="mb-4" closable @click:close="erreur = ''">{{ erreur }}</v-alert>
    <v-alert v-if="succes" type="success" variant="tonal" class="mb-4" closable @click:close="succes = ''">{{ succes }}</v-alert>
    <v-alert type="info" variant="tonal" class="mb-4" density="compact">
      Choisissez un compte de charge (classe 6, ou un autre compte admis pour un décaissement). Cochez « Créer un sous-compte
      dédié » pour que la charge ait son propre compte sous celui-ci (ex. « Carburant groupe électrogène » sous 6042).
    </v-alert>

    <v-card class="classroom-card">
      <div class="pa-4 pb-0">
        <v-text-field v-model="recherche" placeholder="Rechercher une charge ou un compte" prepend-inner-icon="mdi-magnify"
          density="compact" variant="outlined" rounded="lg" hide-details clearable style="max-width: 360px" />
      </div>
      <v-table density="comfortable">
        <thead>
          <tr><th>Charge</th><th>Compte</th><th>Description</th><th>État</th><th class="text-end">Actions</th></tr>
        </thead>
        <tbody>
          <tr v-if="!chargement && !affichees.length">
            <td colspan="5" class="text-center text-medium-emphasis py-6">Aucune charge : cliquez sur « Nouvelle charge ».</td>
          </tr>
          <tr v-for="c in affichees" :key="c.id">
            <td class="font-weight-medium">{{ c.libelle }}</td>
            <td><code>{{ c.compteNumero }}</code> <span class="text-medium-emphasis">{{ c.compteLibelle }}</span></td>
            <td class="text-medium-emphasis">{{ c.description || '—' }}</td>
            <td><v-chip :color="c.actif ? 'success' : 'grey'" size="small" variant="tonal">{{ c.actif ? 'Proposée' : 'Masquée' }}</v-chip></td>
            <td class="text-end text-no-wrap">
              <v-btn size="small" variant="text" prepend-icon="mdi-pencil-outline" @click="ouvrir(c)">Modifier</v-btn>
              <v-btn size="small" variant="text" color="error" prepend-icon="mdi-delete-outline" @click="supprimer(c)">Retirer</v-btn>
            </td>
          </tr>
        </tbody>
      </v-table>
    </v-card>

    <v-dialog v-model="form.ouvert" max-width="560">
      <v-card rounded="xl">
        <v-card-title class="pt-4">{{ form.id ? 'Modifier la charge' : 'Nouvelle charge' }}</v-card-title>
        <v-card-text>
          <v-alert v-if="form.erreur" type="error" variant="tonal" class="mb-3">{{ form.erreur }}</v-alert>
          <v-text-field v-model="form.libelle" label="Nom de la charge *" placeholder="ex. Carburant groupe électrogène"
            variant="outlined" density="comfortable" class="mb-3" />
          <ComptabiliteSelecteurCompte v-model="form.compteNumero" label="Compte de charge *" :filtre="estContrepartieDecaissement"
            :seulement-actifs="!form.sousCompte" />
          <v-switch v-model="form.sousCompte" color="primary" hide-details class="mt-2"
            label="Créer un sous-compte dédié, au nom de la charge, sous ce compte" />
          <v-textarea v-model="form.description" label="Description (facultatif)" rows="2" auto-grow variant="outlined"
            density="comfortable" class="mt-3" />
          <v-switch v-model="form.actif" color="primary" hide-details label="Proposée dans les notes de frais" />
        </v-card-text>
        <v-card-actions class="px-6 pb-4">
          <v-spacer />
          <v-btn variant="text" @click="form.ouvert = false">Annuler</v-btn>
          <v-btn color="primary" variant="flat" :loading="form.envoi" :disabled="!form.libelle.trim() || !form.compteNumero"
            @click="enregistrer">Enregistrer</v-btn>
        </v-card-actions>
      </v-card>
    </v-dialog>
  </div>
</template>
