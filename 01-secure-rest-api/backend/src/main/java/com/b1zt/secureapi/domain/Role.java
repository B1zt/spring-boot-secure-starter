package com.b1zt.secureapi.domain;

/**
 * Application roles. Spring Security authorities are these names prefixed with {@code ROLE_}.
 */
public enum Role {
    USER,
    MANAGER,
    ADMIN;

    public String authority() {
        return "ROLE_" + name();
    }
}
