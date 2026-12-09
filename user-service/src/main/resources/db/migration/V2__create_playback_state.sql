CREATE TABLE IF NOT EXISTS playback_state (
    user_id     bigint PRIMARY KEY,
    track_id    bigint,
    position_ms bigint      NOT NULL DEFAULT 0,
    queue       text,
    queue_index int,
    repeat_mode varchar(10),
    shuffle     boolean     NOT NULL DEFAULT false,
    updated_at  timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_playback_state_user
        FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
