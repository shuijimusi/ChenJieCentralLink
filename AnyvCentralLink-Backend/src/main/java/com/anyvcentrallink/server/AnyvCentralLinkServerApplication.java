package com.anyvcentrallink.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class,
        scanBasePackages = { "com.anyvcentrallink.server", "com.ruoyi" })
public class AnyvCentralLinkServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(AnyvCentralLinkServerApplication.class, args);
    }
}
