-- Messagerie interne (30/11/2026) : groupes de discussion créés par le DFIN ou le DA (nom, objectif, membres choisis)
-- et mentions « @agent » dans les messages du fil général et des groupes.

CREATE TABLE messagerie_groupes (
    id                      BIGSERIAL PRIMARY KEY,
    nom                     VARCHAR(120) NOT NULL,
    objectif                VARCHAR(1000) NOT NULL,
    createur_id             BIGINT REFERENCES users(id) ON DELETE SET NULL,
    date_dernier_message    TIMESTAMPTZ,
    cree_le                 TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Membre d'un groupe, avec le dernier message qu'il a lu (pour compter ses non-lus).
CREATE TABLE messagerie_groupe_membres (
    id                BIGSERIAL PRIMARY KEY,
    groupe_id         BIGINT NOT NULL REFERENCES messagerie_groupes(id) ON DELETE CASCADE,
    utilisateur_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    dernier_lu_id     BIGINT NOT NULL DEFAULT 0,
    ajoute_le         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_messagerie_groupe_membre UNIQUE (groupe_id, utilisateur_id)
);
CREATE INDEX idx_messagerie_groupe_membres_utilisateur ON messagerie_groupe_membres (utilisateur_id);

-- Message d'un groupe (ni fil général ni conversation privée).
ALTER TABLE messagerie_messages ADD COLUMN groupe_id BIGINT REFERENCES messagerie_groupes(id) ON DELETE CASCADE;
CREATE INDEX idx_messagerie_messages_groupe ON messagerie_messages (groupe_id, id);
DROP INDEX idx_messagerie_messages_fil;
CREATE INDEX idx_messagerie_messages_fil ON messagerie_messages (id) WHERE conversation_id IS NULL AND groupe_id IS NULL;

-- Agents mentionnés (« @Prénom Nom ») dans un message.
CREATE TABLE messagerie_mentions (
    message_id        BIGINT NOT NULL REFERENCES messagerie_messages(id) ON DELETE CASCADE,
    utilisateur_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    PRIMARY KEY (message_id, utilisateur_id)
);
CREATE INDEX idx_messagerie_mentions_utilisateur ON messagerie_mentions (utilisateur_id);
