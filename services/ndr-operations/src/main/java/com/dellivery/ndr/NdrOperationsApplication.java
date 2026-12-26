package com.dellivery.ndr;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class NdrOperationsApplication {

    public static void main(String[] args) {
        SpringApplication.run(
                NdrOperationsApplication.class,
                args
        );
    }
}