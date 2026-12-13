package com.dreamgames.backendengineeringcasestudy;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.MountableFile;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    private static final String MYSQL_IMAGE = "mysql:8.0.28-oracle";
    private static final String DUMP_FILE = "mysql-db-dump.sql";

    @Bean
    @ServiceConnection
    MySQLContainer mysqlContainer() {
        return new MySQLContainer(MYSQL_IMAGE)
                .withCopyFileToContainer(
                        MountableFile.forHostPath(DUMP_FILE), "/docker-entrypoint-initdb.d/" + DUMP_FILE);
    }
}
