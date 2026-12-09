package com.gucardev.excelcsvimport;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ExcelCsvImportApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExcelCsvImportApplication.class, args);
    }
}
