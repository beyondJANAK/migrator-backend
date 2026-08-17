package com.migrator.app.core.config.logging;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.context.RequestUrn;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Reads the URN header once per request and puts it where everything else can find it.
 *
 * <p>Ordered first so that anything logged during authentication is already correlated, and run as
 * a filter rather than as part of {@code AuthInterceptor} so that the whitelisted endpoints - which
 * the interceptor deliberately skips - are correlated too. Whether the header is <em>required</em>
 * is a separate question, and stays with the interceptor that enforces the rest of the request
 * contract.</p>
 *
 * <p>The value is cleared in a {@code finally}: servlet threads are pooled, and a stale trace id
 * leaking into the next request's log lines is worse than having none.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestUrnFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        String urn = request.getHeader(GlobalAppConstants.HEADER_NAME_URN);
        RequestUrn.set(urn == null || urn.isBlank() ? RequestUrn.generate() : urn);
        try {
            filterChain.doFilter(request, response);
        } finally {
            RequestUrn.clear();
        }
    }
}
