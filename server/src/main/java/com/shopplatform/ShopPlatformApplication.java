package com.shopplatform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ShopPlatformApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopPlatformApplication.class, args);
    }
}
