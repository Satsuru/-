package by.bsuir.platform.identity;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** Закрывает чтение пользователей и списка сотрудников от вызова в обход шлюза. */
@Component
class InternalApiGuard extends OncePerRequestFilter {

    private final String token;

    InternalApiGuard(@Value("${platform.internal.token}") String token) {
        this.token = token;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !(path.startsWith("/auth/users") || path.equals("/auth/staff"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (token == null || token.isBlank() || !token.equals(request.getHeader("X-Internal-Token"))) {
            response.setStatus(401);
            response.setContentType("application/json");
            response.getWriter().write("{\"message\":\"Нет внутреннего допуска\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }
}
