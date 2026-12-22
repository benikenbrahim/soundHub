package com.soundhub.catalog.infrastructure.config;

import com.soundhub.catalog.application.port.in.QueryTracksUseCase;
import com.soundhub.catalog.application.port.out.*;
import com.soundhub.catalog.application.service.MediaService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class MediaConfiguration {

    @Bean
    public MediaService mediaService(QueryTracksUseCase tracks, MediaRepository files, MediaStorage storage,
                                     LicenseAccess licenses, AudioPreview previews) {
        return new MediaService(tracks, files, storage, licenses, previews);
    }
}
