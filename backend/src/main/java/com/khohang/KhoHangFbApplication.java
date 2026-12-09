package com.khohang;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.khohang.config.AppProperties;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class KhoHangFbApplication {

    public static void main(String[] args) {
        SpringApplication.run(KhoHangFbApplication.class, args);
    }
}
