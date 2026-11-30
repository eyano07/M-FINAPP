-- Simulation d'un budget envoyé au DA (30/11/2026) : brouillon de travail du comptable ou du DFIN, rattaché au budget
-- soumis qu'il simule. Il ne suit pas le circuit ; une fois au point, il met à jour le budget soumis (lignes remplacées)
-- puis disparaît. Une seule simulation par budget.
alter table budgets add column simulation_de_id bigint references budgets(id) on delete cascade;
create unique index ux_budgets_simulation_de on budgets(simulation_de_id) where simulation_de_id is not null;
