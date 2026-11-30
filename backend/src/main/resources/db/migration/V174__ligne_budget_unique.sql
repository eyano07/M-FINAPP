-- Ligne de budget « unique » (30/11/2026) : acquisition ou charge prise une seule fois pour tout le budget, dans le mois
-- choisi, au lieu d'être répartie sur les mois de la période. Les lignes existantes restent réparties.
alter table lignes_budget add column montant_unique boolean not null default false;
