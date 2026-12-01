package com.devpulse;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point for the DevPulse Developer Productivity & Code Quality Platform backend.
 */
@SpringBootApplication
@EnableJpaAuditing
@EnableScheduling
public class DevPulseApplication {

    public static void main(String[] args) {
        SpringApplication.run(DevPulseApplication.class, args);
    }
}
