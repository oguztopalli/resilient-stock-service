package com.oguz.resilientstockservice.config;

import brave.sampler.Sampler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ObservationConfig {

    // Sample 100% of traces locally so every request is visible in Zipkin.
    // In production workloads, reduce sampling probability via configuration.
    @Bean
    public Sampler defaultSampler() {
        return Sampler.ALWAYS_SAMPLE;
    }
}
