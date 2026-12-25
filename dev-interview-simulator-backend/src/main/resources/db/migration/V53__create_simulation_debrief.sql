CREATE TABLE simulation_debrief (
    simulation_id BIGINT PRIMARY KEY REFERENCES simulations(id) ON DELETE CASCADE,
    content TEXT NOT NULL,
    provider VARCHAR(80),
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
