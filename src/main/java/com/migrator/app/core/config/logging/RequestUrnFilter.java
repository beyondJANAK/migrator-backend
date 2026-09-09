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
