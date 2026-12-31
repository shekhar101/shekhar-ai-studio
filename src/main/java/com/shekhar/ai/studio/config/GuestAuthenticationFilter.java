package com.shekhar.ai.studio.config;

import com.shekhar.ai.studio.entity.Role;
import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class GuestAuthenticationFilter extends OncePerRequestFilter {

    private final UserRepository userRepository;

    @Value("${app.auth.enabled:false}")
    private boolean authEnabled;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!authEnabled && SecurityContextHolder.getContext().getAuthentication() == null) {
            User guest = getOrCreateGuestUser();
            var authentication = new UsernamePasswordAuthenticationToken(
                    guest,
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_USER"))
            );
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        filterChain.doFilter(request, response);
    }

    private synchronized User getOrCreateGuestUser() {
        return userRepository.findByUsername("local-guest").orElseGet(() ->
                userRepository.save(User.builder()
                        .username("local-guest")
                        .email("local-guest@local.invalid")
                        .role(Role.USER)
                        .build())
        );
    }
}
