-- Tableau de bord (18/12/2026) : panneaux IPR, INSS (CNSS) et INPP — montants dus à l'État et dettes en retard,
-- calculés depuis les bulletins de paie validés. L'administrateur choisit d'afficher ou non chaque panneau.

ALTER TABLE parametres_entreprise
    ADD COLUMN panneau_ipr_visible  BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN panneau_inss_visible BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN panneau_inpp_visible BOOLEAN NOT NULL DEFAULT TRUE;
