-- Demande de clôture de la paie d'un mois (18/12/2026) : le DRH, ayant fini ses bulletins, demande au DFIN de clôturer.
-- Tant que la demande est EN_ATTENTE, le DRH ne crée ni ne modifie plus aucun bulletin du mois. Le DFIN clôture
-- (ACCEPTEE) ou rejette avec un motif (REJETEE) : le DRH peut alors corriger ses bulletins et redemander.
-- Une ligne par mois, mise à jour à chaque demande.
CREATE TABLE drh_demandes_cloture_paie (
    id              BIGSERIAL PRIMARY KEY,
    mois            INTEGER      NOT NULL CHECK (mois BETWEEN 1 AND 12),
    annee           INTEGER      NOT NULL,
    statut          VARCHAR(20)  NOT NULL CHECK (statut IN ('EN_ATTENTE', 'REJETEE', 'ACCEPTEE')),
    demande_par_id  BIGINT       REFERENCES users(id),
    demande_le      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    motif_rejet     VARCHAR(500),
    traite_par_id   BIGINT       REFERENCES users(id),
    traite_le       TIMESTAMPTZ,
    CONSTRAINT uq_demande_cloture_paie_periode UNIQUE (mois, annee)
);
