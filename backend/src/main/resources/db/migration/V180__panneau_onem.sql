-- Tableau de bord (18/12/2026) : panneau ONEM (Office national de l'emploi) à côté de l'IPR, de l'INSS et de l'INPP,
-- avec son montant mensuel en mode « Fiscalité fixe ».
ALTER TABLE parametres_entreprise
    ADD COLUMN IF NOT EXISTS panneau_onem_visible BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS montant_fixe_onem NUMERIC(18, 2) NOT NULL DEFAULT 0;
