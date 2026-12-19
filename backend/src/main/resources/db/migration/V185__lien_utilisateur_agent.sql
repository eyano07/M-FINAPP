-- 19/12/2026 : un utilisateur peut être rattaché à un agent (et inversement), au plus un de chaque côté.
ALTER TABLE drh_employes ADD COLUMN IF NOT EXISTS utilisateur_id BIGINT REFERENCES users(id) ON DELETE SET NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_drh_employes_utilisateur ON drh_employes(utilisateur_id) WHERE utilisateur_id IS NOT NULL;
