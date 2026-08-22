package com.company.inventory_service.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.web.config.PageableHandlerMethodArgumentResolverCustomizer;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableJpaAuditing
public class AppConfig {

    /**
     * Caps {@code ?size=} on every paginated endpoint. Without this, {@code Pageable} binds
     * straight from query params with no upper bound — {@code ?size=999999} would happily try to
     * load that many rows in one response.
     */
    @Bean
    public PageableHandlerMethodArgumentResolverCustomizer pageableCustomizer(
            @Value("${app.pagination.max-page-size:200}") int maxPageSize) {
        return resolver -> resolver.setMaxPageSize(maxPageSize);
    }
}
