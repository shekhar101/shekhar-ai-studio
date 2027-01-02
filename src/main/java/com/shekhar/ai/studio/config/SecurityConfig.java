package com.shekhar.ai.studio.config;

import com.shekhar.ai.studio.entity.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;

import jakarta.servlet.DispatcherType;

@Configuration
@RequiredArgsConstructor
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    private final JwtAuthenticationFilter authenticationFilter;
    private final GuestAuthenticationFilter guestAuthenticationFilter;

    @Value("${app.auth.enabled:false}")
    private boolean authEnabled;

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity httpSecurity
    ) {


        //customization

        httpSecurity.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll();
                    if (authEnabled) {
                        auth.requestMatchers("/api/v1/auth/**").permitAll();
                    } else {
                        auth.requestMatchers("/api/v1/auth/**").denyAll();
                    }
                    auth.requestMatchers(
                            "/v3/api-docs/**",
                            "/swagger-ui/**",
                            "/swagger-ui.html"
                    ).permitAll();
                    auth.requestMatchers("/api/v1/health").permitAll();
                    auth.requestMatchers("/api/v1/admin/**").hasRole(Role.ADMIN.toString());
                    if (authEnabled) {
                        auth.requestMatchers("/api/v1/**")
                                .hasAnyRole(Role.USER.toString(), Role.ADMIN.toString());
                    } else {
                        auth.requestMatchers("/api/v1/**").permitAll();
                    }
                    auth.anyRequest().authenticated();
                })
                .addFilterAfter(authenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(guestAuthenticationFilter, JwtAuthenticationFilter.class)
                .exceptionHandling(exception ->
                        exception
                                .authenticationEntryPoint((request, response, authException) -> {
                                    if (response.isCommitted()) {
                                        return;
                                    }
                                    response.resetBuffer();
                                    response.setStatus(HttpStatus.UNAUTHORIZED.value());
                                    response.setContentType("application/json");
                                    response.setCharacterEncoding("UTF-8");
                                    response.getWriter().write(
                                            "{\"success\":false,\"message\":\"Unauthorized\",\"data\":null}"
                                    );
                                })
                                .accessDeniedHandler((request, response, accessDeniedException) -> {
                                    if (response.isCommitted()) {
                                        return;
                                    }
                                    response.resetBuffer();
                                    response.setStatus(HttpStatus.FORBIDDEN.value());
                                    response.setContentType("application/json");
                                    response.setCharacterEncoding("UTF-8");
                                    response.getWriter().write(
                                            "{\"success\":false,\"message\":\"Forbidden\",\"data\":null}"
                                    );
                                }))
        ;

        return httpSecurity.build();
    }


    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();

    }


    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration configuration
    ) {
        return configuration.getAuthenticationManager();
    }

}
