-- Mode « Fiscalité fixe » (18/12/2026) : l'administrateur fixe un montant mensuel (USD) à verser à chaque institution
-- (IPR à la DGI, INSS à la CNSS, INPP à l'INPP) à partir d'un mois donné. Les montants dus à l'État ne sont alors plus
-- calculés depuis les bulletins de paie ; chaque mois se règle par une note de versement par institution.

ALTER TABLE parametres_entreprise
    ADD COLUMN fiscalite_fixe       BOOLEAN       NOT NULL DEFAULT FALSE,
    ADD COLUMN fiscalite_fixe_debut DATE,
    ADD COLUMN montant_fixe_ipr     NUMERIC(18,2) NOT NULL DEFAULT 0,
    ADD COLUMN montant_fixe_inss    NUMERIC(18,2) NOT NULL DEFAULT 0,
    ADD COLUMN montant_fixe_inpp    NUMERIC(18,2) NOT NULL DEFAULT 0;
