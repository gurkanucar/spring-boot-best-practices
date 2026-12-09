package com.gucardev.requestretryingjobrunr;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class RequestRetryingJobrunrApplication {

    public static void main(String[] args) {
        SpringApplication.run(RequestRetryingJobrunrApplication.class, args);
    }

}
