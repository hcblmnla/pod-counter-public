CREATE TABLE pod_heartbeat (
    pod_id       VARCHAR(6) COLLATE "C" PRIMARY KEY,
    owner_id     UUID NOT NULL,
    last_seen_at TIMESTAMPTZ NOT NULL,
    started_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_pod_heartbeat_last_seen ON pod_heartbeat (last_seen_at);
