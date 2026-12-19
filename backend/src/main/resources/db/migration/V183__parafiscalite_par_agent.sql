-- 19/12/2026 : agent assujetti (conforme) ou non à la parafiscalité. La case « conforme » de la fiche employé devient
-- « Agent conforme à la parafiscalité ». Chaque bulletin fige la situation de l'agent : pour un agent non assujetti,
-- IPR, CNSS, INPP et ONEM restent calculés sur son bulletin à titre informatif (et ses retenues salariales
-- s'appliquent), mais rien n'est comptabilisé en charge ni en dette envers l'État, ni affiché au tableau de bord.
ALTER TABLE drh_bulletins_paie ADD COLUMN IF NOT EXISTS assujetti_parafiscalite BOOLEAN NOT NULL DEFAULT TRUE;
UPDATE drh_bulletins_paie b SET assujetti_parafiscalite = e.conforme FROM drh_employes e WHERE e.id = b.employe_id;
