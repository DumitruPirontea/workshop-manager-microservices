package com.workshopmanager.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

import static org.springframework.security.config.Customizer.withDefaults;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {
    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/customers/**", "/api/vehicles/**").hasAnyAuthority("SCOPE_ADMIN", "SCOPE_MECHANIC")
                        .requestMatchers("/api/customers/**", "/api/vehicles/**").hasAuthority("SCOPE_ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/internal/vehicles/*/history").hasAnyAuthority("SCOPE_ADMIN", "SCOPE_MECHANIC")
                        .requestMatchers(HttpMethod.GET, "/internal/summary").hasAnyAuthority("SCOPE_ADMIN", "SCOPE_MECHANIC")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(resource -> resource.jwt(withDefaults()))
                .build();
    }
}
