package com.company.inventory_service.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.config.http.SessionCreationPolicy;

/**
 * This service sits behind the API Gateway, which already terminated TLS and verified the caller's
 * JWT (architecture doc Section 10). Inventory Service does NOT re-authenticate end users — it
 * trusts the gateway-injected headers ({@link com.company.inventory_service.tenant.TenantFilter})
 * and enforces its OWN authorization (permission + location scope + service-enabled status) via
 * {@link com.company.inventory_service.security.PermissionAspect} (Section 9/43 principle #3).
 *
 * <p>Spring Security here is kept minimal: no session, no CSRF (stateless JSON API), no default
 * login form/basic auth — those would be wrong for a service-to-service-fronted backend. Security
 * headers (Section 24) are left enabled via defaults.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }
}
