-- 19/12/2026 : photo d'identité (type passeport) facultative sur la fiche employé.
ALTER TABLE drh_employes ADD COLUMN IF NOT EXISTS photo_chemin_stockage VARCHAR(255);
ALTER TABLE drh_employes ADD COLUMN IF NOT EXISTS photo_type_mime VARCHAR(100);
