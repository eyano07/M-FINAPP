-- Messagerie interne (29/11/2026) : un fil général commun à tous les agents actifs et des conversations privées entre
-- deux agents. Messages en texte seul.

-- Conversation privée entre deux agents, rangés dans l'ordre de leurs identifiants (une seule conversation par paire).
-- Chacun garde le dernier message qu'il a lu, pour compter ses non-lus.
CREATE TABLE messagerie_conversations (
    id                      BIGSERIAL PRIMARY KEY,
    utilisateur_a_id        BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    utilisateur_b_id        BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    dernier_lu_a_id         BIGINT NOT NULL DEFAULT 0,
    dernier_lu_b_id         BIGINT NOT NULL DEFAULT 0,
    date_dernier_message    TIMESTAMPTZ,
    cree_le                 TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_messagerie_conversation_ordre CHECK (utilisateur_a_id < utilisateur_b_id),
    CONSTRAINT uq_messagerie_conversation_paire UNIQUE (utilisateur_a_id, utilisateur_b_id)
);
CREATE INDEX idx_messagerie_conversations_b ON messagerie_conversations (utilisateur_b_id);

-- Message du fil général (conversation_id nul) ou d'une conversation privée.
CREATE TABLE messagerie_messages (
    id                BIGSERIAL PRIMARY KEY,
    conversation_id   BIGINT REFERENCES messagerie_conversations(id) ON DELETE CASCADE,
    auteur_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    contenu           VARCHAR(4000) NOT NULL,
    envoye_le         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_messagerie_messages_fil ON messagerie_messages (id) WHERE conversation_id IS NULL;
CREATE INDEX idx_messagerie_messages_conversation ON messagerie_messages (conversation_id, id);

-- Dernier message du fil général lu par chaque agent.
CREATE TABLE messagerie_lectures_fil (
    utilisateur_id    BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    dernier_lu_id     BIGINT NOT NULL DEFAULT 0,
    lu_le             TIMESTAMPTZ NOT NULL DEFAULT now()
);
