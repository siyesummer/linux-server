package com.siyesummer.linuxserver;

import com.siyesummer.linuxserver.config.LogQueryProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(LogQueryProperties.class)
public class LinuxServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(LinuxServerApplication.class, args);
    }
}
