package com.tastyhouse.webapi.config.security;

final class PublicPaths {

    private PublicPaths() {}

    static final String[] AUTHENTICATED_OVERRIDES = {
        "/api/members/v1/me/**"
    };

    static final String[] PATTERNS = {
        "/api/auth/**",
        "/api/mail-verifications/**",
        "/api/sms-verifications/**",
        "/api/partnership-requests/**"
    };

    static final String[] GET_PATTERNS = {
        "/api/banners/**",
        "/api/event/**",
        "/api/faqs/**",
        "/api/grades/**",
        "/api/menu-reviews/v1/products/*",
        "/api/members/v1/phone/availability", "/api/members/v1/nickname/availability", "/api/members/v1/*/profile", "/api/members/v1/*/stats",
        "/api/notices/**",
        "/api/shops/v1/map/markers", "/api/shops/v1/best", "/api/shops/v1/editor-choice", "/api/shops/v1/latest", "/api/shops/v1/stations", "/api/shops/v1/food-types", "/api/shops/v1/amenities", "/api/shops/v1/*", "/api/shops/v1/*/info", "/api/shops/v1/*/notice", "/api/shops/v1/*/order-notice", "/api/shops/v1/*/origin", "/api/shops/v1/*/price-badges", "/api/shops/v1/*/banners", "/api/shops/v1/*/menu-collection-images", "/api/shops/v1/*/products", "/api/shops/v1/*/popular-products", "/api/shops/v1/*/photos", "/api/shops/v1/*/reviews", "/api/shops/v1/*/reviews/statistics", "/api/shops/v1/*/bookmark", "/api/shops/v1/*/order-methods", "/api/shops/v1/*/delivery-tip", "/api/shops/v1/*/scheduled-order-slots",
        "/api/policies/**",
        "/api/products/**",
        "/api/follows/v1/*/following/public", "/api/follows/v1/*/followers/public",
        "/api/ranks/v1/duration", "/api/ranks/v1/prizes", "/api/ranks/v1/members",
        "/api/reviews/v1/best", "/api/reviews/v1/latest", "/api/reviews/v1/*", "/api/reviews/v1/*/product", "/api/reviews/v1/*/comments", "/api/reviews/v1/*/like", "/api/reviews/v1/members/*",
        "/api/search/v1/popular-keywords", "/api/search/v1/recommended-keywords", "/api/search/v1/menus", "/api/search/v1/reviews", "/api/search/v1/shops/public"
    };

    static final String[] POST_PATTERNS = {
        "/api/products/v1/batch"
    };

    static final String[] SWAGGER_PATTERNS = {
        "/swagger-ui/**",
        "/swagger-ui.html",
        "/swagger-resources/**",
        "/v3/api-docs/**"
    };
}
