-- Besoins d'un projet saisis en francs (29/11/2026) : le prix est gardé tel que saisi (prix_saisi, devise_prix) ;
-- prix_estime_usd reste la base du budget, convertie au taux du jour à l'enregistrement.
ALTER TABLE projet_articles ADD COLUMN devise_prix VARCHAR(3) NOT NULL DEFAULT 'USD' CHECK (devise_prix IN ('USD', 'CDF'));
ALTER TABLE projet_articles ADD COLUMN prix_saisi NUMERIC(15,2);
