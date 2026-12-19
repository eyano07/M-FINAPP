-- 19/12/2026 : préfixe des matricules des agents (ex. ABC → ABC-001), défini par l'administrateur avant la création des
-- agents. Vide : la création d'un agent est refusée. Les matricules déjà attribués ne changent pas.
ALTER TABLE parametres_entreprise ADD COLUMN IF NOT EXISTS prefixe_matricule VARCHAR(10);
