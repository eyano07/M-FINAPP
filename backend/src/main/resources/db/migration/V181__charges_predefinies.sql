-- Charges préconfigurées des notes de frais (18/12/2026) : le DFIN (ou l'administrateur) prépare une liste de charges
-- nommées (« Carburant groupe électrogène », « Internet bureau »…), chacune reliée à un compte de charge, au besoin un
-- sous-compte dédié créé pour elle. Le comptable choisit la charge par son nom dans la note de frais, sans connaître le compte.
CREATE TABLE IF NOT EXISTS charges_predefinies (
    id          BIGSERIAL PRIMARY KEY,
    libelle     VARCHAR(150) NOT NULL,
    compte_id   BIGINT       NOT NULL REFERENCES comptes_ohada(id),
    description VARCHAR(500),
    actif       BOOLEAN      NOT NULL DEFAULT TRUE,
    cree_par    VARCHAR(255),
    cree_le     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    maj_le      TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_charges_predefinies_libelle ON charges_predefinies (lower(libelle));
