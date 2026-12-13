package com.manzilflow.security.filter;

import java.io.IOException;

import com.manzilflow.platform.service.PlatformAccess;
import com.manzilflow.security.revocation.service.TokenRevocationService;
import com.manzilflow.security.service.JwtService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.jsonwebtoken.JwtException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final TokenRevocationService tokenRevocationService;
    private final UserDetailsService userDetailsService;
    private final PlatformAccess platformAccess;

    public JwtAuthenticationFilter(JwtService jwtService,
                                   TokenRevocationService tokenRevocationService,
                                   UserDetailsService userDetailsService,
                                   PlatformAccess platformAccess) {
        this.jwtService = jwtService;
        this.tokenRevocationService = tokenRevocationService;
        this.userDetailsService = userDetailsService;
        this.platformAccess = platformAccess;
    }

    private boolean operatorStillAllowed(UserDetails userDetails, String token) {
        boolean operator = userDetails.getAuthorities().stream()
                .anyMatch(authority -> PlatformAccess.OPERATOR_AUTHORITY
                        .equals(authority.getAuthority()));
        return !operator || platformAccess.isAllowed(
                jwtService.extractClaim(token, PlatformAccess.OPERATOR_CLAIM));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            String token = authorization.substring(7);
            try {
                if (!tokenRevocationService.isRevoked(token)) {
                    String email = jwtService.extractEmail(token);
                    if (email != null
                            && SecurityContextHolder.getContext().getAuthentication() == null) {
                        UserDetails userDetails = userDetailsService.loadUserByUsername(email);
                        // A disabled account must lose access even with an unexpired token.
                        if (userDetails.isEnabled() && jwtService.isValid(token, email)
                                && operatorStillAllowed(userDetails, token)) {
                            UsernamePasswordAuthenticationToken authentication =
                                    new UsernamePasswordAuthenticationToken(
                                            userDetails, null, userDetails.getAuthorities());
                            authentication.setDetails(
                                    new WebAuthenticationDetailsSource().buildDetails(request));
                            SecurityContextHolder.getContext().setAuthentication(authentication);
                        }
                    }
                }
            } catch (JwtException | UsernameNotFoundException exception) {
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }
}
