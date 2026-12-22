package com.circleup.user_service.security;

import java.util.Collection;
import java.util.List;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Converts a validated {@link Jwt} into a Spring Security
 * {@link JwtAuthenticationToken} whose principal name is the verified
 * {@code sub} UUID and whose authorities come from the validated roles claim.
 */
public class JwtRoleConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final String rolesClaim;

    public JwtRoleConverter(String rolesClaim) {
        this.rolesClaim = rolesClaim;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Object rawRoles = jwt.getClaim(rolesClaim);
        Collection<GrantedAuthority> authorities = List.of();
        if (rawRoles instanceof List<?> roleList) {
            authorities = roleList.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .filter(JwtClaimsValidator.ALLOWED_ROLES::contains)
                    .<GrantedAuthority>map(SimpleGrantedAuthority::new)
                    .toList();
        }
        String principalName = JwtClaimsValidator.isValidUuid(jwt.getSubject())
                ? JwtClaimsValidator.canonicalUuid(jwt.getSubject())
                : jwt.getSubject();
        return new JwtAuthenticationToken(jwt, authorities, principalName);
    }
}
