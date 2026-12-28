package devPilot.backend.security;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Mitigates cross-site request forgery on cookie-authenticated mutating API requests by
 * validating the request {@code Origin} (or {@code Referer} origin) against the configured
 * {@code app.cors.allowed-origins} allowlist.
 */
public class OriginValidationFilter extends OncePerRequestFilter {

    private static final Set<String> MUTATING_METHODS = Set.of(
            HttpMethod.POST.name(),
            HttpMethod.PUT.name(),
            HttpMethod.PATCH.name(),
            HttpMethod.DELETE.name());

    private final Set<String> allowedOrigins;

    public OriginValidationFilter(String allowedOriginsCsv) {
        if (allowedOriginsCsv == null || allowedOriginsCsv.isBlank()) {
            this.allowedOrigins = Set.of();
        } else {
            this.allowedOrigins = Arrays.stream(allowedOriginsCsv.split(","))
                    .map(OriginValidationFilter::normalizeOrigin)
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.toUnmodifiableSet());
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        if (method == null || !MUTATING_METHODS.contains(method)) {
            return true;
        }
        return path == null || !path.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String originHeader = request.getHeader("Origin");
        String refererHeader = request.getHeader("Referer");

        if (originHeader != null && !originHeader.isBlank()) {
            String normalized = normalizeOrigin(originHeader);
            if (!allowedOrigins.contains(normalized)) {
                reject(response);
                return;
            }
        } else if (refererHeader != null && !refererHeader.isBlank()) {
            String refererOrigin = extractOriginFromReferer(refererHeader);
            if (refererOrigin == null || !allowedOrigins.contains(refererOrigin)) {
                reject(response);
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    static String normalizeOrigin(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    static String extractOriginFromReferer(String referer) {
        try {
            URI uri = URI.create(referer.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) {
                return null;
            }
            int port = uri.getPort();
            String origin = port > 0
                    ? scheme + "://" + host + ":" + port
                    : scheme + "://" + host;
            return normalizeOrigin(origin);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static void reject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("""
                {"status":403,"error":"Forbidden","message":"Request origin is not allowed","timestamp":"%s"}"""
                .formatted(Instant.now().toString()));
    }
}
