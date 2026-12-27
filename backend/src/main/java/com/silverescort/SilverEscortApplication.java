package com.silverescort;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(exclude = {UserDetailsServiceAutoConfiguration.class})
@EnableScheduling
@ConfigurationPropertiesScan
@MapperScan({
        "com.silverescort.domain.mapper",
        "com.silverescort.order.mapper",
        "com.silverescort.custody.mapper",
        "com.silverescort.charge.mapper",
        "com.silverescort.profile.mapper",
        "com.silverescort.ops.mapper"
})
public class SilverEscortApplication {

    public static void main(String[] args) {
        SpringApplication.run(SilverEscortApplication.class, args);
    }
}
