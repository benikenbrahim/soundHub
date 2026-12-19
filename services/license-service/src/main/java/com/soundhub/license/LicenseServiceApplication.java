package com.soundhub.license;

import com.soundhub.license.application.port.in.IssueLicense;
import com.soundhub.license.application.port.out.LicenseStore;
import com.soundhub.license.application.service.LicenseService;
import com.soundhub.messaging.PurchaseMessaging;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import(PurchaseMessaging.class)
public class LicenseServiceApplication {

    @Bean
    IssueLicense issueLicense(LicenseStore licenses, @Value("${license.simulate-failure}") boolean simulateFailure) {
        return new LicenseService(licenses, simulateFailure);
    }

    public static void main(String[] args) {
        SpringApplication.run(LicenseServiceApplication.class, args);
    }
}
