import { defineNuxtConfig } from 'nuxt/config'
import vuetify, { transformAssetUrls } from 'vite-plugin-vuetify'

// https://nuxt.com/docs/api/configuration/nuxt-config
export default defineNuxtConfig({
  // SPA plutôt que SSR : l'app est entièrement derrière connexion, aucune
  // page n'a besoin d'être indexée. Surtout, le rendu serveur est ce qui
  // provoquait la déconnexion à chaque rechargement — la session vit dans
  // localStorage (stores/auth.ts), invisible côté serveur ; le garde
  // (middleware/auth.global.ts) s'exécutait donc sans session lors du rendu
  // serveur et redirigeait vers /login avant même que le client ait pu
  // restaurer le token.
  ssr: false,
  // Écran affiché pendant le téléchargement de l'application (03/12/2026), relayé par components/commun/EcranChargement.vue.
  spaLoadingTemplate: 'spa-loading-template.html',
  compatibilityDate: '2025-01-01',
  devtools: { enabled: false },

  build: {
    transpile: ['vuetify'],
  },

  modules: [
    '@pinia/nuxt',
    (_options, nuxt) => {
      nuxt.hooks.hook('vite:extendConfig', (config) => {
        config.plugins = config.plugins || []
        config.plugins.push(vuetify({ autoImport: true }))
      })
    },
  ],

  css: [
    '@fontsource-variable/schibsted-grotesk',
    '@mdi/font/css/materialdesignicons.min.css',
    'vuetify/styles',
    '~/assets/styles/classroom.scss',
    '~/assets/styles/responsive.scss',
  ],

  vite: {
    vue: {
      template: { transformAssetUrls },
    },
  },

  app: {
    head: {
      htmlAttrs: { lang: 'fr' },
      title: 'MBSC Finapp',
      titleTemplate: (t?: string) => (t && t !== 'MBSC Finapp' ? `${t} — MBSC Finapp` : 'MBSC Finapp'),
      meta: [
        { charset: 'utf-8' },
        { name: 'viewport', content: 'width=device-width, initial-scale=1' },
      ],
      // Logo principal M-FINAPP (le logo de l'entreprise sert aux documents : en-têtes, factures, reçus).
      link: [{ rel: 'icon', type: 'image/svg+xml', href: '/logo-mfinapp.svg' }],
    },
  },

  runtimeConfig: {
    public: {
      apiBase: process.env.NUXT_PUBLIC_API_BASE || '/api',
      // Version affichée dans le pied du menu (modifiable sans recompiler : NUXT_PUBLIC_APP_VERSION).
      appVersion: '2.8',
    },
  },
})
