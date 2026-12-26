package com.dellivery.tms;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class TmsIntegrationApplication {

    public static void main(String[] args) {
        SpringApplication.run(
                TmsIntegrationApplication.class, args
        );
    }
}