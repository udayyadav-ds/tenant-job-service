package com.uday.jobs;

import com.uday.jobs.ratelimit.SlidingWindowRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class JobsApplication {

    public static void main(String[] args) {
        SpringApplication.run(JobsApplication.class, args);
    }

    @Bean
    SlidingWindowRateLimiter submitRateLimiter(@Value("${app.rate-limit.max:20}") int max,
                                               @Value("${app.rate-limit.window-ms:10000}") long windowMs) {
        return new SlidingWindowRateLimiter(max, windowMs);
    }
}
