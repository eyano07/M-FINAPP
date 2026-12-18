<script setup lang="ts">
import { usePermissionsStore } from '~/stores/permissions'
// Boîte de saisie d'un article du catalogue, partagée par trois pages qui ne mélangent plus les natures (16/11/2026) :
//   - Logistique › Articles      : MARCHANDISE (biens stockés destinés à la vente, minerais compris) ;
//   - Logistique › Services      : SERVICE (vendable, ni stock, ni entrepôt, ni coût des ventes) ;
//   - Patrimoine › Consommables  : CONSOMMABLE (stocké, consommé en interne, jamais vendu).
// La nature est fixée par la page : plus de sélecteur de type dans la boîte. Les biens durables de l'entreprise
// (immobilier, matériel roulant…) ne sont pas des articles : ils vivent dans Patrimoine › Immobilisations.
// Usage : <LogistiqueFormulaireArticle ref="formulaire" type="SERVICE" :taux-change="taux" @enregistre="charger" />
// puis formulaire.value.ouvrir() (création) ou formulaire.value.ouvrir(article) (modification).

export type TypeArticleCatalogue = 'MARCHANDISE' | 'SERVICE' | 'CONSOMMABLE'

export interface ArticleCatalogue {
  id: number
  code: string
  libelle: string
  uniteMesure?: string
  type: string
  compteStockNumero?: string
  compteChargeNumero?: string
  compteProduitNumero?: string
  compteAchatNumero?: string
  minerais?: boolean
  prixVente?: number
  prixAchat?: number
  soumisTva: boolean
  stockMin: number
  actif: boolean
  fournisseurId?: number | null
  fournisseurNom?: string | null
  entrepotId?: number | null
}

const props = defineProps<{ type: TypeArticleCatalogue; tauxChange: number }>()
const emit = defineEmits<{ enregistre: [] }>()

const api = useApi()
const dialog = ref(false)
const saving = ref(false)
const erreur = ref('')
const editId = ref<number | null>(null)

// Fournisseur habituel (facultatif), chargé à l'ouverture du formulaire.
interface FournisseurOption { id: number, code: string | null, nom: string }
const fournisseurs = ref<FournisseurOption[]>([])
async function chargerFournisseurs() {
  try {
    fournisseurs.value = await api<FournisseurOption[]>('/fournisseurs')
  } catch {
    fournisseurs.value = []
  }
}

// Entrepôt de l'article (29/11/2026) : la demande d'achat ne propose que les articles de l'entrepôt choisi.
interface EntrepotOption { id: number, code: string, nom: string, actif: boolean }
const entrepots = ref<EntrepotOption[]>([])
async function chargerEntrepots() {
  try {
    entrepots.value = (await api<EntrepotOption[]>('/logistique/entrepots')).filter(e => e.actif)
  } catch {
    entrepots.value = []
  }
  if (!editId.value && !form.entrepotId && entrepots.value.length) form.entrepotId = entrepots.value[0].id
}

const NOMS: Record<TypeArticleCatalogue, { nouveau: string; modifier: string; icone: string }> = {
  MARCHANDISE: { nouveau: 'Nouvel article à vendre', modifier: "Modifier l'article", icone: 'mdi-package-variant-closed' },
  SERVICE: { nouveau: 'Nouveau service', modifier: 'Modifier le service', icone: 'mdi-hand-extended-outline' },
  CONSOMMABLE: { nouveau: 'Nouveau consommable', modifier: 'Modifier le consommable', icone: 'mdi-package-variant' },
}

const estService = computed(() => props.type === 'SERVICE')
const estConsommable = computed(() => props.type === 'CONSOMMABLE')
const estMarchandise = computed(() => props.type === 'MARCHANDISE')

const form = reactive({
  code: '',
  libelle: '',
  uniteMesure: '',
  compteStockNumero: '' as string | null,
  compteChargeNumero: '' as string | null,
  compteProduitNumero: '' as string | null,
  compteAchatNumero: '' as string | null,
  minerais: false,
  prixVenteUSD: null as number | null,
  prixAchatUSD: null as number | null,
  soumisTva: true,
  stockMin: 0,
  actif: true,
  fournisseurId: null as number | null,
  entrepotId: null as number | null,
})

function ouvrir(a?: ArticleCatalogue) {
  erreur.value = ''
  editId.value = a?.id ?? null
  const taux = props.tauxChange
  Object.assign(form, {
    code: a?.code ?? '',
    libelle: a?.libelle ?? '',
    uniteMesure: a?.uniteMesure ?? '',
    compteStockNumero: a?.compteStockNumero ?? '',
    compteChargeNumero: a?.compteChargeNumero ?? '',
    compteProduitNumero: a?.compteProduitNumero ?? '',
    compteAchatNumero: a?.compteAchatNumero ?? '',
    minerais: !!a?.minerais,
    prixVenteUSD: a?.prixVente != null && taux > 0 ? a.prixVente / taux : null,
    prixAchatUSD: a?.prixAchat != null && taux > 0 ? a.prixAchat / taux : null,
    soumisTva: a?.soumisTva ?? true,
    stockMin: a?.stockMin ?? 0,
    actif: a?.actif ?? true,
    fournisseurId: a?.fournisseurId ?? null,
    entrepotId: a?.entrepotId ?? null,
  })
  dialog.value = true
  void chargerFournisseurs()
  if (!estService.value) void chargerEntrepots()
}
defineExpose({ ouvrir })

async function enregistrer() {
  if (!form.libelle.trim()) {
    erreur.value = 'Le libellé est obligatoire.'
    return
  }
  saving.value = true
  erreur.value = ''
  try {
    const taux = props.tauxChange
    // Les prix sont saisis en USD et stockés en FC — un choix indépendant de la devise de base du grand livre
    // (article.prixVente n'est jamais touché par ConversionDeviseService), géré côté client de bout en bout.
    const body = {
      // Code généré par le serveur à la création (ART-0001, SRV-0001, CSM-0001) ; inchangé en modification.
      code: editId.value ? form.code : null,
      libelle: form.libelle,
      uniteMesure: form.uniteMesure,
      fournisseurId: form.fournisseurId,
      entrepotId: estService.value ? null : form.entrepotId,
      type: props.type,
      // Article à vendre et service : comptes attribués par le serveur (gardés en modification).
      compteStockNumero: estConsommable.value ? form.compteStockNumero : null,
      compteChargeNumero: estConsommable.value ? form.compteChargeNumero : null,
      compteAchatNumero: estConsommable.value ? form.compteAchatNumero : null,
      minerais: estMarchandise.value ? form.minerais : false,
      // Un consommable ne se vend pas : ni prix de vente, ni compte de produit.
      compteProduitNumero: null,
      prixVente: estConsommable.value || form.prixVenteUSD == null ? null : form.prixVenteUSD * taux,
      // Un minerais n'a pas de prix d'achat au niveau de l'article : il se saisit chargement par chargement à la
      // réception du camion. Un service n'en a pas non plus.
      prixAchat: estService.value || form.minerais || form.prixAchatUSD == null ? null : form.prixAchatUSD * taux,
      soumisTva: form.soumisTva,
      stockMin: estService.value ? 0 : form.stockMin,
      actif: form.actif,
    }
    if (editId.value) {
      await api(`/logistique/articles/${editId.value}`, { method: 'PUT', body })
    } else {
      await api('/logistique/articles', { method: 'POST', body })
    }
    dialog.value = false
    emit('enregistre')
  } catch (e: any) {
    erreur.value = messageErreurApi(e, 'Enregistrement impossible.')
  } finally {
    saving.value = false
  }
}

const fc = (usd: number | null) => new Intl.NumberFormat('fr-FR').format(Math.round((usd || 0) * props.tauxChange))
</script>

<template>
  <v-dialog v-model="dialog" max-width="560" scrollable>
    <v-card class="dialog-card" rounded="xl">
      <div class="dialog-header">
        <v-icon :icon="NOMS[type].icone" size="28" color="white" class="mb-2" />
        <div class="text-h6 font-weight-bold text-white">
          {{ editId ? NOMS[type].modifier : NOMS[type].nouveau }}
        </div>
      </div>

      <v-card-text class="pa-6 pt-5">
        <v-alert v-if="erreur" type="error" variant="tonal" class="mb-4" density="compact">{{ erreur }}</v-alert>

        <!-- Minerais : suivi camion par camion, chaque chargement ayant son propre prix de vente
             (voir Logistique > Camions de minerais). -->
        <div v-if="estMarchandise && (usePermissionsStore().peutVoir('MINE') || form.minerais)" class="minerai-toggle mb-4">
          <div class="minerai-toggle__texte">
            <span class="minerai-toggle__titre">
              <v-icon icon="mdi-dump-truck" size="18" class="mr-1" />Minerais
            </span>
            <span class="minerai-toggle__desc">
              Suivi camion par camion : chaque chargement (plaque + date) se revend à son propre prix.
            </span>
          </div>
          <v-switch v-model="form.minerais" color="primary" density="compact" hide-details inset />
        </div>

        <v-text-field :model-value="editId ? form.code : ''" label="Code" readonly prepend-inner-icon="mdi-auto-fix"
          :placeholder="editId ? '' : 'Généré automatiquement à l’enregistrement'"
          :hint="editId ? 'Code attribué à la création' : `Généré automatiquement (${estService ? 'SRV' : estConsommable ? 'CSM' : 'ART'}-0001, -0002…)`"
          persistent-hint variant="outlined" density="comfortable" class="mb-3" />
        <v-text-field v-model="form.libelle" label="Libellé *" variant="outlined" density="comfortable" class="mb-3" />
        <v-text-field v-model="form.uniteMesure" :label="estService ? 'Unité (heure, forfait, jour…)' : 'Unité de mesure'"
          variant="outlined" density="comfortable" class="mb-3" />
        <v-select v-if="!estService" v-model="form.entrepotId" :items="entrepots" item-value="id"
          :item-title="(e: EntrepotOption) => `${e.code} — ${e.nom}`" label="Entrepôt" prepend-inner-icon="mdi-warehouse"
          hint="Entrepôt où l'article est stocké" persistent-hint variant="outlined" density="comfortable" class="mb-3" />
        <v-autocomplete v-model="form.fournisseurId" :items="fournisseurs" item-value="id"
          :item-title="(f: FournisseurOption) => f.code ? `${f.nom} (${f.code})` : f.nom"
          label="Fournisseur (facultatif)" prepend-inner-icon="mdi-truck-outline" clearable
          no-data-text="Aucun fournisseur : créez-le depuis Fournisseurs"
          variant="outlined" density="comfortable" class="mb-3" />

        <!-- Achat (facultatif) : masqué pour un minerais (prix saisi au chargement) et pour un service. -->
        <template v-if="!estService && !form.minerais">
          <p class="art-section">Achat</p>
          <v-text-field
            v-model.number="form.prixAchatUSD"
            label="Prix d'achat HT (USD)"
            type="number" min="0" step="0.01"
            prepend-inner-icon="mdi-cart-outline"
            variant="outlined" density="comfortable"
            :hint="form.prixAchatUSD ? `≈ ${fc(form.prixAchatUSD)} FC` : 'Facultatif : prérempli à l\'achat en caisse, corrigeable au prix réellement payé'"
            persistent-hint
            class="mb-3"
          />
        </template>

        <!-- Vente : pas pour un consommable, qui ne se vend jamais. -->
        <template v-if="!estConsommable">
          <p class="art-section">Vente</p>
          <v-text-field
            v-model.number="form.prixVenteUSD"
            label="Prix de vente HT (USD)"
            type="number" min="0" step="0.01"
            prepend-inner-icon="mdi-currency-usd"
            variant="outlined" density="comfortable"
            :hint="form.prixVenteUSD ? `≈ ${fc(form.prixVenteUSD)} FC` : (estService ? 'Sans prix, le service ne peut pas être vendu' : 'Sans prix, l\'article ne peut pas être vendu')"
            persistent-hint
            class="mb-3"
          />
          <!-- Compte de produit attribué automatiquement (7011 pour un article, 7061 pour un service). -->
          <v-switch v-model="form.soumisTva" label="Soumis à la TVA" color="primary" density="compact" class="mb-2" />
        </template>

        <!-- Stock : marchandise et consommable. -->
        <template v-if="!estService">
          <p class="art-section">Stock</p>
          <v-alert type="info" variant="tonal" density="compact" class="mb-3">
            La quantité en stock s'ajoute depuis
            <NuxtLink to="/logistique/stock" class="text-primary">État du stock</NuxtLink>,
            une fois {{ estConsommable ? 'le consommable créé' : "l'article créé" }}.
          </v-alert>
          <template v-if="estConsommable">
            <ComptabiliteSelecteurCompte v-model="form.compteStockNumero" label="Compte de stock (ex. 331)" class="mb-3" />
            <ComptabiliteSelecteurCompte v-model="form.compteChargeNumero" label="Compte de charge (ex. 6033)" class="mb-3" />
            <ComptabiliteSelecteurCompte v-model="form.compteAchatNumero" label="Compte d'achat (ex. 6041)" class="mb-3" />
          </template>
          <v-text-field v-model.number="form.stockMin" label="Stock minimum" type="number" variant="outlined" density="comfortable" class="mb-3" />
        </template>
        <v-alert v-else type="info" variant="tonal" density="compact" class="mb-3">
          Un service n'est pas stocké : ni entrepôt, ni coût des ventes.
        </v-alert>
        <p v-if="!estConsommable" class="text-caption text-medium-emphasis mb-3">
          <v-icon icon="mdi-auto-fix" size="14" class="mr-1" />Comptes attribués automatiquement :
          <template v-if="estService">vente 7061.</template>
          <template v-else>à la création, un sous-compte au nom de l'article est ouvert pour la vente (sous 7011 : 70111…),
            le stock (sous 3111 : 31111…) et l'achat (sous 6011 : 60111…) ; variation de stock 6031.</template>
        </p>

        <v-switch v-model="form.actif" label="Actif" color="primary" hide-details />
      </v-card-text>

      <v-card-actions class="px-6 pb-5 pt-0 gap-2">
        <v-btn variant="tonal" rounded="lg" :disabled="saving" @click="dialog = false">Annuler</v-btn>
        <v-spacer />
        <v-btn color="primary" variant="flat" rounded="lg" :loading="saving" prepend-icon="mdi-check" @click="enregistrer">
          Enregistrer
        </v-btn>
      </v-card-actions>
    </v-card>
  </v-dialog>
</template>

<style scoped>
.dialog-card { overflow: hidden; }
.dialog-header {
  padding: 26px 26px 20px;
  text-align: center;
  background: linear-gradient(140deg, #34d399 0%, var(--color-primary) 50%, var(--color-primary-darker) 100%);
}
.art-section {
  font-size: 0.72rem;
  font-weight: 700;
  color: var(--ink-faint);
  text-transform: uppercase;
  letter-spacing: 0.5px;
  margin: 4px 0 10px;
}
.minerai-toggle {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 12px 14px;
  border: 1px solid var(--hairline);
  border-radius: 12px;
  background: #fffbeb;
}
.minerai-toggle__texte { display: flex; flex-direction: column; gap: 2px; }
.minerai-toggle__titre { font-size: 0.9rem; font-weight: 700; color: #92400e; display: flex; align-items: center; }
.minerai-toggle__desc { font-size: 0.75rem; color: #a16207; line-height: 1.35; }
</style>

<style>
/* Thème nuit (généré le 17/11) : fonds pastel fixes remplacés par un fond sombre teinté. */
html[data-theme='dark'] .minerai-toggle { background: color-mix(in srgb, #f2c66d 11%, var(--surface)) !important; }
</style>
