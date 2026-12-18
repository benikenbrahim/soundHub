package com.soundhub.catalog.infrastructure.config;

import com.soundhub.catalog.application.port.out.TrackRepository;
import com.soundhub.catalog.application.service.TrackService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class TrackConfiguration {

    @Bean
    public TrackService trackService(TrackRepository repository) {
        return new TrackService(repository);
    }
}
