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
