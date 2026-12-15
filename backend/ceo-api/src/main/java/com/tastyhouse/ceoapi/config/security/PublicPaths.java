package com.tastyhouse.ceoapi.config.security;

final class PublicPaths {

    private PublicPaths() {}

    static final String[] PATTERNS = {
        "/api/auth/v1/**"
    };

    static final String[] SWAGGER_PATTERNS = {
        "/swagger-ui/**",
        "/swagger-ui.html",
        "/v3/api-docs/**"
    };
}
