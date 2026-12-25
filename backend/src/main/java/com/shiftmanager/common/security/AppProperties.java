package com.shiftmanager.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, String frontendUrl, int invitationTtlDays) {
    public record Jwt(String secret, long ttlMinutes, int rememberDays, String issuer) {}
    public record Cors(List<String> allowedOrigins) {}
}
