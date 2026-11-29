package com.codecommitai.auth.security;

import com.codecommitai.auth.entity.User;
import com.codecommitai.auth.enums.Role;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.List;
import java.util.UUID;

public final class UserPrincipal implements UserDetails, CredentialsContainer {

    private final UUID id;
    private final String email;
    private final Role role;
    private final boolean enabled;
    private final List<SimpleGrantedAuthority> authorities;
    private String passwordHash;

    public UserPrincipal(User user) {
        id = user.getId();
        email = user.getEmail();
        role = user.getRole();
        enabled = user.isEnabled();
        passwordHash = user.getPasswordHash();
        authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    public UUID getId() {
        return id;
    }

    public Role getRole() {
        return role;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    @JsonIgnore
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public List<SimpleGrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }

    @Override
    public String toString() {
        return "UserPrincipal[id=" + id + "]";
    }
}
