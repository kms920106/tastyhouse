package com.tastyhouse.apicommon.identifier;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.util.NumberUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

class PositiveIdInterceptor implements HandlerInterceptor {

    private final ParameterNameDiscoverer parameterNameDiscoverer = new DefaultParameterNameDiscoverer();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod handlerMethod) {
            for (MethodParameter parameter : handlerMethod.getMethodParameters()) {
                if (parameter.getParameterType() == Long.class) {
                    rejectNonPositiveId(request, parameter);
                }
            }
        }
        return true;
    }

    private void rejectNonPositiveId(HttpServletRequest request, MethodParameter parameter) {
        PathVariable pathVariable = parameter.getParameterAnnotation(PathVariable.class);
        if (pathVariable != null) {
            String name = resolveName(parameter, pathVariable.name());
            rejectIfNotPositive(pathVariableValue(request, name), name, parameter);
            return;
        }
        RequestParam requestParam = parameter.getParameterAnnotation(RequestParam.class);
        if (requestParam != null) {
            String name = resolveName(parameter, requestParam.name());
            if (isIdName(name)) {
                rejectIfNotPositive(request.getParameter(name), name, parameter);
            }
        }
    }

    private String resolveName(MethodParameter parameter, String declaredName) {
        if (StringUtils.hasText(declaredName)) {
            return declaredName;
        }
        parameter.initParameterNameDiscovery(parameterNameDiscoverer);
        String discoveredName = parameter.getParameterName();
        if (discoveredName == null) {
            throw new IllegalStateException("파라미터 이름을 알 수 없어 ID를 검사할 수 없습니다: " + parameter);
        }
        return discoveredName;
    }

    private static boolean isIdName(String name) {
        return name.equals("id") || name.endsWith("Id");
    }

    private static String pathVariableValue(HttpServletRequest request, String name) {
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        return variables instanceof Map<?, ?> values && values.get(name) instanceof String value ? value : null;
    }

    private static void rejectIfNotPositive(String value, String name, MethodParameter parameter) {
        Long id = parseId(value);
        if (id != null && id <= 0) {
            throw new MethodArgumentTypeMismatchException(
                value,
                Long.class,
                name,
                parameter,
                new IllegalArgumentException("ID는 1 이상이어야 합니다")
            );
        }
    }

    private static Long parseId(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return NumberUtils.parseNumber(value, Long.class);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
