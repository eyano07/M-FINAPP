-- Choix « amortissable » posé ligne par ligne sur la liste des biens, avant la valorisation : un bien non
-- amortissable est valorisé sans fiche d'amortissement ni écriture (statut PETIT_MATERIEL).
ALTER TABLE inventaire_biens ADD COLUMN IF NOT EXISTS amortissable BOOLEAN NOT NULL DEFAULT TRUE;
UPDATE inventaire_biens SET amortissable = FALSE WHERE statut = 'PETIT_MATERIEL';
