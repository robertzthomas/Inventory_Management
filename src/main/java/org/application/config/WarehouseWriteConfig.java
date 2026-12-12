package org.application.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.application.security.PermissionService;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Set;

@Configuration
public class WarehouseWriteConfig implements WebMvcConfigurer {

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    private final PermissionService permissions;

    public WarehouseWriteConfig(PermissionService permissions) {
        this.permissions = permissions;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (WRITE_METHODS.contains(request.getMethod())) {
                    Long home = permissions.getHomeWarehouseId();
                    if (home == null || !home.toString().equals(request.getHeader("X-Warehouse-Scope"))) {
                        throw new AccessDeniedException("Select your home warehouse to make changes.");
                    }
                }
                return true;
            }
        }).addPathPatterns("/api/**");
    }
}
