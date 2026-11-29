-- Fournisseur habituel d'un article ou d'un service (29/11/2026), facultatif.
ALTER TABLE articles ADD COLUMN fournisseur_id BIGINT REFERENCES fournisseurs(id);
CREATE INDEX idx_articles_fournisseur ON articles (fournisseur_id);
