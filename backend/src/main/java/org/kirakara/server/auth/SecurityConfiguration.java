package org.kirakara.server.auth;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;

@Configuration
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfiguration {

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    CookieCsrfTokenRepository csrfTokenRepository(SecurityProperties properties) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookiePath("/");
        repository.setCookieCustomizer(builder -> builder
                .secure(properties.isCookieSecure())
                .sameSite(properties.getCookieSameSite()));
        return repository;
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SessionAuthenticationFilter sessionAuthenticationFilter,
            SecurityErrorWriter errorWriter,
            CookieCsrfTokenRepository csrfTokenRepository) throws Exception {
        http
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.requireExplicitSave(false))
                .requestCache(cache -> cache.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .csrf(csrf -> {
                    csrf.csrfTokenRepository(csrfTokenRepository);
                    csrf.spa();
                })
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> errorWriter.write(
                                request,
                                response,
                                HttpServletResponse.SC_UNAUTHORIZED,
                                "authentication_required",
                                "需要登录"))
                        .accessDeniedHandler((request, response, exception) -> errorWriter.write(
                                request,
                                response,
                                HttpServletResponse.SC_FORBIDDEN,
                                exception instanceof CsrfException
                                        ? "csrf_invalid"
                                        : "access_denied",
                                exception instanceof CsrfException
                                        ? "CSRF 校验失败"
                                        : "没有执行此操作的权限")))
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(
                                "/error",
                                "/actuator/health",
                                "/api/manage/openapi",
                                "/api/manage/system/status",
                                "/api/manage/auth/csrf",
                                "/api/manage/auth/login")
                                .permitAll()
                        .requestMatchers(
                                "/api/manage/auth/me",
                                "/api/manage/auth/logout")
                                .authenticated()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/manage/media/**")
                                .hasRole("REVIEWER")
                        .requestMatchers(
                                HttpMethod.HEAD,
                                "/api/manage/media/**")
                                .hasRole("REVIEWER")
                        .requestMatchers("/api/manage/users/**").hasRole("ADMIN")
                        .requestMatchers("/api/manage/publication/**").hasRole("ADMIN")
                        .requestMatchers("/api/manage/storage/settings").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/manage/storage/status")
                                .hasRole("SUBMITTER")
                        .requestMatchers(
                                "/api/manage/uploads/**",
                                "/api/manage/assets/register-external")
                                .hasRole("SUBMITTER")
                        .requestMatchers(
                                "/api/manage/submissions",
                                "/api/manage/submissions/**")
                                .hasRole("SUBMITTER")
                        .requestMatchers(HttpMethod.POST, "/api/manage/artists/pending")
                                .hasRole("SUBMITTER")
                        .requestMatchers("/api/manage/reviews/**").hasRole("REVIEWER")
                        .requestMatchers("/api/manage/artist-reviews/**").hasRole("REVIEWER")
                        .requestMatchers(HttpMethod.GET, "/api/manage/songs/*/revisions")
                                .hasRole("REVIEWER")
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/manage/songs/*/hide",
                                "/api/manage/songs/*/restore",
                                "/api/manage/songs/*/deletion",
                                "/api/manage/songs/*/revisions/*/activate")
                                .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/manage/songs/*/deletion")
                                .hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/manage/audit-logs/**",
                                "/api/manage/artists/*/delete-preview",
                                "/api/manage/artists/*/song-references",
                                "/api/manage/categories/*/delete-preview",
                                "/api/manage/categories/*/merge-preview",
                                "/api/manage/tags/*/merge-preview",
                                "/api/manage/tags/*/delete-preview")
                                .hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/manage/artists/**",
                                "/api/manage/categories/**",
                                "/api/manage/tags/**",
                                "/api/manage/songs/**")
                                .hasRole("SUBMITTER")
                        .requestMatchers(HttpMethod.POST, "/api/manage/tags")
                                .hasRole("SUBMITTER")
                        .requestMatchers(
                                "/api/manage/artists",
                                "/api/manage/artists/**",
                                "/api/manage/categories",
                                "/api/manage/categories/**",
                                "/api/manage/tags",
                                "/api/manage/tags/**")
                                .hasRole("ADMIN")
                        .requestMatchers("/api/manage/**").denyAll()
                        .anyRequest().denyAll())
                .addFilterBefore(sessionAuthenticationFilter, AnonymousAuthenticationFilter.class);
        return http.build();
    }
}
