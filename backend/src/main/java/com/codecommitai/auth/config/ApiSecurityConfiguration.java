package com.codecommitai.auth.config;

import com.codecommitai.auth.repository.UserRepository;
import com.codecommitai.auth.security.AccountJwtAuthenticationConverter;
import com.codecommitai.auth.security.SecurityErrorHandler;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.net.URI;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class ApiSecurityConfiguration {

    @Bean
    AccountJwtAuthenticationConverter accountJwtAuthenticationConverter(UserRepository users) {
        return new AccountJwtAuthenticationConverter(users);
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, JwtDecoder decoder,
                                    AccountJwtAuthenticationConverter accounts, SecurityErrorHandler errors,
                                    CorsConfigurationSource apiCorsConfiguration) {
        // The 7.0.7 resource-server DSL also installs metadata and DPoP filters.
        // Register the framework's bearer filter directly for this bearer-only API.
        var contextRepository = new NullSecurityContextRepository();
        var jwtProvider = new JwtAuthenticationProvider(decoder);
        jwtProvider.setJwtAuthenticationConverter(accounts);
        var bearerFilter = new BearerTokenAuthenticationFilter(new ProviderManager(jwtProvider));
        bearerFilter.setAuthenticationEntryPoint(errors);
        bearerFilter.setAuthenticationFailureHandler(errors::commence);
        bearerFilter.setSecurityContextRepository(contextRepository);

        return http
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(contextRepository))
                .cors(cors -> cors.configurationSource(apiCorsConfiguration))
                // Bearer credentials are explicit headers. This API uses no cookie or HTTP Basic authentication.
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .rememberMe(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(errors).accessDeniedHandler(errors))
                .addFilter(bearerFilter)
                .authorizeHttpRequests(access -> access
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).denyAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/repositories",
                                "/api/v1/repositories/{id}",
                                "/api/v1/repositories/{id}/dependencies",
                                "/api/v1/github/repositories/{owner}/{repositoryName}",
                                "/api/v1/github/repositories/{owner}/{repositoryName}/contents",
                                "/api/v1/github/repositories/{owner}/{repositoryName}/contents/{*path}",
                                "/api/v1/github/repositories/{owner}/{repositoryName}/tree",
                                "/api/v1/indexing/repositories/{repositoryId}/jobs",
                                "/api/v1/indexing/jobs/{jobId}").authenticated()
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/repositories",
                                "/api/v1/github/repositories/import",
                                "/api/v1/repositories/{id}/impact-analysis",
                                "/api/v1/repositories/{repositoryId}/files/discover",
                                "/api/v1/repositories/{repositoryId}/chunks",
                                "/api/v1/repositories/{repositoryId}/java-upgrade",
                                "/api/v1/files/{repositoryFileId}/chunks",
                                "/api/v1/indexing/repositories/{repositoryId}",
                                "/api/v1/indexing/jobs/{jobId}/execute",
                                "/api/v1/repositories/{repositoryId}/embeddings",
                                "/api/v1/chunks/{chunkId}/embedding",
                                "/api/v1/repositories/{repositoryId}/search",
                                "/api/v1/repositories/{repositoryId}/chat").authenticated()
                        .anyRequest().denyAll())
                .build();
    }

    @Bean
    WebSecurityCustomizer rejectedRequests(SecurityErrorHandler errors) {
        return web -> web.requestRejectedHandler(errors);
    }

    @Bean
    CorsConfigurationSource apiCorsConfiguration(
            @Value("${codecommit.auth.cors.allowed-origins:http://localhost:5173}") List<String> origins) {
        if (!origins.stream().allMatch(ApiSecurityConfiguration::isHttpOrigin)) {
            throw new IllegalStateException("CORS origins must be explicit HTTP or HTTPS origins");
        }
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST"));
        cors.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE));
        cors.setAllowCredentials(false);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }

    private static boolean isHttpOrigin(String value) {
        try {
            URI origin = URI.create(value);
            return ("http".equals(origin.getScheme()) || "https".equals(origin.getScheme()))
                    && origin.getHost() != null && origin.getUserInfo() == null && origin.getRawPath().isEmpty()
                    && origin.getQuery() == null && origin.getFragment() == null;
        } catch (IllegalArgumentException invalidOrigin) {
            return false;
        }
    }
}
