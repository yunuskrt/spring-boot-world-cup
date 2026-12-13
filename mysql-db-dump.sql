CREATE TABLE IF NOT EXISTS users (
    id       BIGINT      NOT NULL AUTO_INCREMENT,
    username VARCHAR(20) NOT NULL,
    level    INT         NOT NULL,
    coins    BIGINT      NOT NULL,
    country  VARCHAR(20) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username (username),
    CONSTRAINT chk_users_level CHECK (level >= 1),
    CONSTRAINT chk_users_coins CHECK (coins >= 0),
    CONSTRAINT chk_users_country CHECK (country IN ('TURKEY', 'UNITED_STATES', 'UNITED_KINGDOM', 'FRANCE', 'GERMANY'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS tournaments (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    tournament_date DATE        NOT NULL,
    starts_at       DATETIME(6) NOT NULL,
    ends_at         DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tournaments_date (tournament_date),
    CONSTRAINT chk_tournaments_window CHECK (starts_at < ends_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS tournament_groups (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    tournament_id BIGINT      NOT NULL,
    member_count  INT         NOT NULL,
    started_at    DATETIME(6) NULL,
    lane          INT         NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_tournament_groups_open (tournament_id, started_at, id),
    KEY idx_tournament_groups_lane (tournament_id, lane, started_at, id),
    CONSTRAINT fk_tournament_groups_tournament FOREIGN KEY (tournament_id) REFERENCES tournaments (id),
    CONSTRAINT chk_tournament_groups_members CHECK (member_count BETWEEN 0 AND 5),
    CONSTRAINT chk_tournament_groups_lane CHECK (lane >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS participations (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    tournament_id BIGINT      NOT NULL,
    group_id      BIGINT      NOT NULL,
    user_id       BIGINT      NOT NULL,
    country       VARCHAR(20) NOT NULL,
    score         INT         NOT NULL DEFAULT 0,
    last_scored_at DATETIME(6) NULL,
    refunded_at   DATETIME(6) NULL,
    reward_claimed_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_participations_tournament_user (tournament_id, user_id),
    UNIQUE KEY uk_participations_group_country (group_id, country),
    KEY idx_participations_user (user_id),
    CONSTRAINT fk_participations_tournament FOREIGN KEY (tournament_id) REFERENCES tournaments (id),
    CONSTRAINT fk_participations_group FOREIGN KEY (group_id) REFERENCES tournament_groups (id),
    CONSTRAINT fk_participations_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_participations_score CHECK (score >= 0),
    CONSTRAINT chk_participations_country CHECK (country IN ('TURKEY', 'UNITED_STATES', 'UNITED_KINGDOM', 'FRANCE', 'GERMANY'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS country_scores (
    tournament_id BIGINT      NOT NULL,
    country       VARCHAR(20) NOT NULL,
    shard         INT         NOT NULL,
    score         BIGINT      NOT NULL,
    PRIMARY KEY (tournament_id, country, shard),
    CONSTRAINT fk_country_scores_tournament FOREIGN KEY (tournament_id) REFERENCES tournaments (id),
    CONSTRAINT chk_country_scores_score CHECK (score >= 0),
    CONSTRAINT chk_country_scores_country CHECK (country IN ('TURKEY', 'UNITED_STATES', 'UNITED_KINGDOM', 'FRANCE', 'GERMANY'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- one row per country (and NEW_GROUP) per matchmaking lane; lanes 0 to 7
CREATE TABLE IF NOT EXISTS matchmaking_locks (
    name VARCHAR(20) NOT NULL,
    lane INT         NOT NULL,
    PRIMARY KEY (name, lane)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT INTO matchmaking_locks (name, lane)
WITH RECURSIVE lanes (lane) AS (SELECT 0 UNION ALL SELECT lane + 1 FROM lanes WHERE lane < 7)
SELECT seed.name, seed.lane
FROM (SELECT n.name, lanes.lane
      FROM (SELECT 'TURKEY' AS name UNION ALL SELECT 'UNITED_STATES' UNION ALL SELECT 'UNITED_KINGDOM'
            UNION ALL SELECT 'FRANCE' UNION ALL SELECT 'GERMANY' UNION ALL SELECT 'NEW_GROUP') n
      CROSS JOIN lanes) AS seed
ON DUPLICATE KEY UPDATE lane = seed.lane;
