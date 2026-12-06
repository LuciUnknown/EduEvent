package pl.io.backend.catalog.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import pl.io.backend.catalog.integration.required.ReservationReader;
import pl.io.backend.catalog.integration.required.ReservationType;

import java.util.UUID;

// awaryjne moduły katalogu
@AutoConfiguration
public class CatalogConfiguration {

    private static final Logger log = LoggerFactory.getLogger(CatalogConfiguration.class);

    // Bez modulu zapisow katalog pokazuje wszystkie miejsca jako wolne
    @Bean
    @ConditionalOnMissingBean(ReservationReader.class)
    ReservationReader fallbackReservationReader() {
        return (UUID eventId, ReservationType type) -> {
            log.warn("Brak integracji z modulem zapisow - dostepnosc dla {} liczy sie z zerem osob", eventId);
            return 0;
        };
    }
}
