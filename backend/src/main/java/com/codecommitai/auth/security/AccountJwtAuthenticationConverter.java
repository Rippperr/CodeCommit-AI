package com.codecommitai.auth.security;

import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.enums.Role;
import com.codecommitai.auth.repository.UserRepository;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import java.util.List;
import java.util.UUID;

public class AccountJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final UserRepository users;

    public AccountJwtAuthenticationConverter(UserRepository users) {
        this.users = users;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        if (jwt.getClaims().containsKey("cnf")) {
            throw new InvalidBearerTokenException("Invalid access token");
        }
        UUID id = UUID.fromString(jwt.getSubject());
        try {
            var user = users.findById(id)
                    .filter(account -> id.equals(account.getId()) && account.isEnabled()
                            && account.getRole() == Role.USER
                            && account.getRole().name().equals(jwt.getClaims().get("role")))
                    .orElseThrow(() -> new InvalidBearerTokenException("Invalid access token"));
            return UsernamePasswordAuthenticationToken.authenticated(
                    new BearerAccount(UserResponse.from(user)), null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        } catch (InvalidBearerTokenException rejected) {
            throw rejected;
        } catch (RuntimeException failure) {
            throw new AuthenticationServiceException("Account lookup failed", failure);
        }
    }
}
