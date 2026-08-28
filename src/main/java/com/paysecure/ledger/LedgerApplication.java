package com.paysecure.ledger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Spring Boot entry point.
 *
 * <p>There is no web layer, no persistence and no database: the dependency list
 * is spring-boot-starter and nothing else. Spring is here for dependency
 * injection and typed configuration binding, so that every constant in the core
 * comes from one bound properties record instead of being scattered as literals.
 *
 * <p>The application runs {@link ReplayRunner} and exits.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class LedgerApplication {

    public static void main(String[] args) {
        SpringApplication.run(LedgerApplication.class, args);
    }
}
