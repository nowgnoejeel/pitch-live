package com.pitchlive.consoleapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ConsoleApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ConsoleApiApplication.class, args);
    }
}
