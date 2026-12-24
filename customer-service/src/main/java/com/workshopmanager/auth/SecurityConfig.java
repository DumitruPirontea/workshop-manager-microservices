package com.workshopmanager.auth;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.introspection.OAuth2IntrospectionException;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {
    record Identity(String username, String role) {}

    // Only the issuer has the signing key. Never accept role headers from the gateway.
    @Bean
    RestClient monolith(@Value("${monolith.base-url}") String baseUrl) {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @Bean
    OpaqueTokenIntrospector introspector(RestClient auth) {
        return token -> {
            try {
                var user = auth.get().uri("/api/auth/me")
                        .headers(headers -> headers.setBearerAuth(token))
                        .retrieve().body(Identity.class);
                if (user == null || user.username() == null || user.role() == null) {
                    throw new OAuth2IntrospectionException("Incomplete identity");
                }
                return new DefaultOAuth2AuthenticatedPrincipal(user.username(),
                        Map.of("role", user.role()), List.of(new SimpleGrantedAuthority("ROLE_" + user.role())));
            } catch (HttpClientErrorException.Unauthorized ex) {
                throw new BadOpaqueTokenException("Invalid access token");
            } catch (RestClientException ex) {
                throw new OAuth2IntrospectionException("Identity service unavailable", ex);
            }
        };
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, OpaqueTokenIntrospector introspector) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/customers/**").hasAnyRole("ADMIN", "MECHANIC")
                        .requestMatchers("/api/customers/**").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(resource -> resource.opaqueToken(opaque -> opaque.introspector(introspector)))
                .build();
    }
}
