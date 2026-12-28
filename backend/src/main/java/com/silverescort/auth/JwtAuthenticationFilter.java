package com.silverescort.auth;

import com.silverescort.common.ErrorCode;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.mapper.UserMapper;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;
import com.silverescort.domain.enums.ResourceTicketType;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String AUTH_ERROR_CODE_ATTR = "AUTH_ERROR_CODE";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenProvider jwtTokenProvider;
    private static final Pattern ORDER = Pattern.compile("^/api/v1/orders/([0-9]+)/(stream|evidence-report[.]pdf)$");
    private static final Pattern FILE = Pattern.compile("^/api/v1/files/([^/]+)$");
    private final ResourceTicketService tickets;
    private final UserMapper userMapper;

    public JwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider, UserMapper userMapper, ResourceTicketService tickets) {
        this.tickets = tickets;
        this.jwtTokenProvider = jwtTokenProvider;
        this.userMapper = userMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String token = resolveToken(request);
        if (token != null && !token.isBlank()) {
            authenticateToken(request, token);
        } else if ("GET".equals(request.getMethod()) && request.getParameter("ticket") != null) {
            authenticateTicket(request);
        }
        filterChain.doFilter(request, response);
    }

    private void authenticateToken(HttpServletRequest request, String token) {
        try {
            JwtTokenProvider.JwtClaims claims = jwtTokenProvider.parseToken(token);
            authenticateUser(request, claims.userId());
        } catch (JwtException | IllegalArgumentException ex) {
            SecurityContextHolder.clearContext();
            request.setAttribute(AUTH_ERROR_CODE_ATTR, ErrorCode.UNAUTHORIZED);
        }
    }

    private void authenticateTicket(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        var order = ORDER.matcher(path);
        var file = FILE.matcher(path);
        String ticket = request.getParameter("ticket");
        Long userId = null;
        if (order.matches()) userId = tickets.redeem("stream".equals(order.group(2)) ? ResourceTicketType.ORDER_STREAM : ResourceTicketType.EVIDENCE_PDF, order.group(1), ticket);
        else if (file.matches()) userId = tickets.redeem(ResourceTicketType.FILE, file.group(1), ticket);
        else return;
        if (userId == null) request.setAttribute(AUTH_ERROR_CODE_ATTR, ErrorCode.RESOURCE_TICKET_INVALID);
        else authenticateUser(request, userId);
    }

    private void authenticateUser(HttpServletRequest request, Long userId) {
        UserEntity user = userMapper.selectById(userId);
        if (user == null) {
            SecurityContextHolder.clearContext();
            request.setAttribute(AUTH_ERROR_CODE_ATTR, ErrorCode.UNAUTHORIZED);
            return;
        }
        if (!Boolean.TRUE.equals(user.getEnabled())) {
            SecurityContextHolder.clearContext();
            request.setAttribute(AUTH_ERROR_CODE_ATTR, ErrorCode.ACCOUNT_DISABLED);
            return;
        }
        AuthUser authUser = new AuthUser(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getRole(),
                true
        );
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                authUser,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        );
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private String resolveToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String candidate = header.substring(BEARER_PREFIX.length()).trim();
            if (!candidate.isEmpty()) {
                return candidate;
            }
        }
        return null;
    }
}
