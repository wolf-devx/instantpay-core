package com.instantpay.core.infrastructure.security;

import com.instantpay.core.application.port.out.RateLimitPort;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Limitador de requisições (rate limiting) por origem, aplicado no limite da
 * camada web.
 *
 * <p>Protege os endpoints sensíveis contra força bruta, enumeração de contas e
 * abuso de volume:
 *
 * <ul>
 *   <li>{@code POST /api/v1/auth/login} e {@code /api/v1/auth/refresh} — por
 *       IP (o limite por documento é aplicado na camada de apresentação, onde
 *       o corpo da requisição já está desserializado);</li>
 *   <li>{@code POST /api/v1/users} — por IP (evita criação em massa de contas);</li>
 *   <li>{@code POST /api/v1/transfers} — por usuário autenticado (limita o
 *       volume de operações e o custo de chamadas ao antifraude).</li>
 * </ul>
 *
 * @author InstantPay Team
 * @since 1.0.0
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RateLimitInterceptor implements HandlerInterceptor {

    private static final String RULE_LOGIN = "login";
    private static final String RULE_REGISTRATION = "registration";
    private static final String RULE_TRANSFER = "transfer";

    private final RateLimitPort rateLimitPort;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String rule = resolveRule(request);
        if (rule == null) {
            return true;
        }

        String identity = resolveIdentity(request, rule);
        if (rateLimitPort.tryAcquire(rule, identity)) {
            return true;
        }

        long retryAfter = rateLimitPort.retryAfterSeconds(rule, identity);
        log.warn("Rate limit excedido - regra: {}, identidade: {}", rule, identity);
        writeTooManyRequests(response, rule, retryAfter);
        return false;
    }

    /**
     * Resolve a regra aplicável a partir do método e do caminho da requisição.
     */
    private String resolveRule(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return null;
        }

        String path = request.getRequestURI();
        if (path.endsWith("/api/v1/auth/login") || path.endsWith("/api/v1/auth/refresh")) {
            return RULE_LOGIN;
        }
        if (path.endsWith("/api/v1/users")) {
            return RULE_REGISTRATION;
        }
        if (path.endsWith("/api/v1/transfers")) {
            return RULE_TRANSFER;
        }
        return null;
    }

    /**
     * Identidade usada para contabilizar a requisição.
     */
    private String resolveIdentity(HttpServletRequest request, String rule) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean authenticated = authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);

        if (RULE_TRANSFER.equals(rule) && authenticated) {
            return "user:" + authentication.getName();
        }
        return "ip:" + clientIp(request);
    }

    /**
     * IP do cliente, considerando proxies reversos configurados.
     */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            String first = comma > 0 ? forwarded.substring(0, comma) : forwarded;
            return first.trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    private void writeTooManyRequests(HttpServletResponse response, String rule, long retryAfter) {
        response.setStatus(429);
        response.setContentType("application/json");
        response.setHeader("Retry-After", String.valueOf(retryAfter));
        try {
            response.getWriter().write("""
                    {"type":"https://instantpay.core/errors/rate-limit-exceeded","title":"Too Many Requests","status":429,"detail":"Limite de requisições excedido. Tente novamente em %d segundos."}"""
                    .formatted(retryAfter));
        } catch (java.io.IOException e) {
            log.warn("Failed to write rate limit response: {}", e.getMessage());
        }
    }
}
