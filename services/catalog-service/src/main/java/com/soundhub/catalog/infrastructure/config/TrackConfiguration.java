package com.soundhub.catalog.infrastructure.config;

import com.soundhub.catalog.application.port.in.CreateTrackUseCase;
import com.soundhub.catalog.application.port.out.TrackRepository;
import com.soundhub.catalog.application.service.CreateTrackService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class TrackConfiguration {

    @Bean
    public CreateTrackUseCase createTrackUseCase(TrackRepository trackRepository) {
        return new CreateTrackService(trackRepository);
    }
}
