<template>
  <div>
    <NuxtLayout>
      <NuxtPage />
    </NuxtLayout>
    <!-- Boîte de confirmation et de saisie, commune à toutes les pages (voir composables/useDialogues.ts). -->
    <CommunBoiteDialogue />
    <!-- Logo animé tant que la première page charge ses données (03/12/2026). -->
    <CommunEcranChargement />
  </div>
</template>
