package com.b1zt.secureapi.service;

import com.b1zt.secureapi.config.JwtProperties;
import com.b1zt.secureapi.domain.RefreshToken;
import com.b1zt.secureapi.domain.Role;
import com.b1zt.secureapi.domain.UserAccount;
import com.b1zt.secureapi.dto.AuthDtos.LoginRequest;
import com.b1zt.secureapi.dto.AuthDtos.RegisterRequest;
import com.b1zt.secureapi.dto.AuthDtos.TokenResponse;
import com.b1zt.secureapi.dto.AuthDtos.UserResponse;
import com.b1zt.secureapi.exception.ApiExceptions.ConflictException;
import com.b1zt.secureapi.exception.ApiExceptions.InvalidCredentialsException;
import com.b1zt.secureapi.exception.ApiExceptions.NotFoundException;
import com.b1zt.secureapi.repository.RefreshTokenRepository;
import com.b1zt.secureapi.repository.UserAccountRepository;
import com.b1zt.secureapi.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private final UserAccountRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(UserAccountRepository users,
                       RefreshTokenRepository refreshTokens,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       JwtProperties jwtProperties) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
    }

    @Transactional
    public TokenResponse register(RegisterRequest request) {
        if (users.existsByEmailIgnoreCase(request.email())) {
            throw new ConflictException("An account with that email already exists");
        }
        UserAccount user = new UserAccount(
                request.email().toLowerCase(),
                request.displayName(),
                passwordEncoder.encode(request.password()),
                EnumSet.of(Role.USER));
        users.save(user);
        return issueTokens(user);
    }

    @Transactional
    public TokenResponse login(LoginRequest request) {
        UserAccount user = users.findByEmailIgnoreCase(request.email())
                // Same error for unknown user and wrong password, so the response cannot be used to
                // enumerate which emails are registered.
                .orElseThrow(() -> new InvalidCredentialsException("Invalid email or password"));

        if (!user.isEnabled() || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new InvalidCredentialsException("Invalid email or password");
        }
        return issueTokens(user);
    }

    /**
     * Exchanges a refresh token for a new token pair. The presented token is revoked in the same
     * transaction, so a stolen token stops working as soon as either party uses it once.
     */
    @Transactional
    public TokenResponse refresh(String presentedToken) {
        RefreshToken stored = refreshTokens.findByTokenHash(sha256(presentedToken))
                .filter(RefreshToken::isUsable)
                .orElseThrow(() -> new InvalidCredentialsException("Refresh token is invalid or expired"));

        stored.revoke();

        UserAccount user = users.findByEmailIgnoreCase(stored.getUserEmail())
                .orElseThrow(() -> new InvalidCredentialsException("Refresh token is invalid or expired"));

        return issueTokens(user);
    }

    @Transactional
    public void logout(String email) {
        refreshTokens.revokeAllForUser(email);
    }

    @Transactional(readOnly = true)
    public UserResponse currentUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .map(AuthService::toUserResponse)
                .orElseThrow(() -> new NotFoundException("User not found"));
    }

    private TokenResponse issueTokens(UserAccount user) {
        String accessToken = jwtService.createAccessToken(user);
        String refreshToken = randomToken();
        refreshTokens.save(new RefreshToken(
                sha256(refreshToken),
                user.getEmail(),
                Instant.now().plus(jwtProperties.refreshTokenTtl())));

        return new TokenResponse(accessToken, refreshToken, "Bearer",
                jwtService.accessTokenTtlSeconds(), toUserResponse(user));
    }

    public static UserResponse toUserResponse(UserAccount user) {
        Set<String> roles = user.getRoles().stream().map(Role::name).collect(Collectors.toSet());
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), roles);
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required but not available", e);
        }
    }
}
