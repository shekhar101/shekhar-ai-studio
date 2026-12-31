package com.shekhar.ai.studio.config;

import com.shekhar.ai.studio.repository.UserRepository;
import com.shekhar.ai.studio.service.CustomUserDetail;
import com.shekhar.ai.studio.service.CustomUserDetailService;
import com.shekhar.ai.studio.service.JwtService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtService jwtService;

    private final CustomUserDetailService userDetailService;

    private final UserRepository userRepository;

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }


    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            try {
                String username = jwtService.extractUsername(token);
                if (username != null && jwtService.isTokenValid(token, userDetailService.loadUserByUsername(username))) {
                    var user = userRepository.findByUsername(username).orElseThrow(() -> new UsernameNotFoundException(username));
                    var authentication = new UsernamePasswordAuthenticationToken(
                            user,
                            null,
                            new CustomUserDetail(user).getAuthorities()
                    );
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            } catch (JwtException | UsernameNotFoundException | IllegalArgumentException e) {
                SecurityContextHolder.clearContext();
                log.debug("Ignoring invalid bearer token", e);
            }
        }

        filterChain.doFilter(request, response);
    }
}
