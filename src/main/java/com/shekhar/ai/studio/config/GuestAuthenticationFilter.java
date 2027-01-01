package com.shekhar.ai.studio.config;

import com.shekhar.ai.studio.entity.Role;
import com.shekhar.ai.studio.entity.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class GuestAuthenticationFilter extends OncePerRequestFilter {
    private static final String GUEST_SESSION_HEADER = "X-Guest-Session";

    @Value("${app.auth.enabled:false}")
    private boolean authEnabled;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        boolean hasGuestSession = request.getHeader(GUEST_SESSION_HEADER) != null
                && !request.getHeader(GUEST_SESSION_HEADER).isBlank();
        if (SecurityContextHolder.getContext().getAuthentication() == null
                && (!authEnabled || hasGuestSession)) {
            User guest = createGuestUser();
            var authentication = new UsernamePasswordAuthenticationToken(
                    guest,
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_USER"))
            );
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        filterChain.doFilter(request, response);
    }

    private User createGuestUser() {
        return User.builder()
                .username("local-guest")
                .email("local-guest@local.invalid")
                .role(Role.USER)
                .guest(true)
                .build();
    }
}
