-- 19/12/2026 : documents facultatifs attachés à un agent (contrat, CV, aptitude physique, bonne vie et mœurs,
-- carte d'identité, carte ONEM…), PDF ou image.
CREATE TABLE IF NOT EXISTS drh_documents_employe (
    id              BIGSERIAL PRIMARY KEY,
    employe_id      BIGINT       NOT NULL REFERENCES drh_employes(id) ON DELETE CASCADE DEFERRABLE,
    type_document   VARCHAR(40)  NOT NULL,
    libelle         VARCHAR(200),
    nom_fichier     VARCHAR(255) NOT NULL,
    chemin_stockage VARCHAR(255) NOT NULL,
    type_mime       VARCHAR(100) NOT NULL,
    taille          BIGINT       NOT NULL,
    date_ajout      TIMESTAMP    NOT NULL DEFAULT now(),
    ajoute_par      VARCHAR(150)
);
CREATE INDEX IF NOT EXISTS ix_drh_documents_employe ON drh_documents_employe(employe_id);
