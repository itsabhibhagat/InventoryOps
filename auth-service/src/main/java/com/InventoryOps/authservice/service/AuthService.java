package com.InventoryOps.authservice.service;

import com.InventoryOps.authservice.dto.AuthDtos.*;
import com.InventoryOps.authservice.entity.*;
import com.InventoryOps.authservice.enums.ServiceStatus;
import com.InventoryOps.authservice.enums.UserStatus;
import com.InventoryOps.authservice.event.OutboxWriter;
import com.InventoryOps.authservice.exception.Exceptions;
import com.InventoryOps.authservice.repository.*;
import com.InventoryOps.authservice.security.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Org onboarding, login, and token lifecycle (architecture doc Section 8, Flow A in Section 40).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private final OrganizationRepository organizationRepository;
    private final AppUserRepository appUserRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final OrganizationServiceConfigRepository serviceConfigRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final OutboxWriter outboxWriter;

    @Transactional
    public SignupResponse signup(SignupRequest request) {
        if (appUserRepository.existsByEmail(request.ownerEmail())) {
            throw Exceptions.conflict("EMAIL_ALREADY_REGISTERED", "An account with this email already exists");
        }

        Organization org = new Organization();
        org.setId(UUID.randomUUID());
        org.setName(request.organizationName());
        org.setCreatedAt(Instant.now());
        organizationRepository.save(org);

        Role ownerRole = roleRepository.findByOrganizationIdIsNullAndName("Owner")
                .orElseThrow(() -> new IllegalStateException("Seed data missing: system role 'Owner'"));

        AppUser owner = new AppUser();
        owner.setId(UUID.randomUUID());
        owner.setOrganizationId(org.getId());
        owner.setEmail(request.ownerEmail());
        owner.setPasswordHash(passwordEncoder.encode(request.ownerPassword()));
        owner.setStatus(UserStatus.ACTIVE);
        owner.setTokenVersion(0);
        owner.setCreatedAt(Instant.now());
        owner.setUpdatedAt(Instant.now());
        owner.setRoles(Set.of(ownerRole));
        appUserRepository.save(owner);

        // All core services ENABLED by default (Section 40 Flow A).
        Instant now = Instant.now();
        for (String serviceName : ServiceCatalog.INTERNAL_TO_FRIENDLY.keySet()) {
            OrganizationServiceConfig config = new OrganizationServiceConfig(
                    org.getId(), serviceName, ServiceStatus.ENABLED, now, 1);
            serviceConfigRepository.save(config);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("organization_id", org.getId());
        payload.put("name", org.getName());
        outboxWriter.append("Organization", org.getId(), "OrganizationCreated", org.getId(), payload);

        log.info("Organization {} created with owner {}", org.getId(), owner.getEmail());
        return new SignupResponse(org.getId(), owner.getId(), owner.getEmail());
    }

    @Transactional
    public TokenResponse login(LoginRequest request) {
        AppUser user = appUserRepository.findByEmail(request.email())
                .orElseThrow(() -> Exceptions.unauthorized("Invalid email or password"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw Exceptions.unauthorized("Invalid email or password");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw Exceptions.unauthorized("Account is not active");
        }

        return issueTokenPair(user);
    }

    @Transactional
    public TokenResponse refresh(RefreshRequest request) {
        String hash = jwtService.hashRefreshToken(request.refreshToken());
        RefreshToken existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> Exceptions.unauthorized("Invalid refresh token"));

        if (existing.getRevokedAt() != null || existing.getExpiresAt().isBefore(Instant.now())) {
            throw Exceptions.unauthorized("Refresh token expired or revoked");
        }

        AppUser user = appUserRepository.findById(existing.getUserId())
                .orElseThrow(() -> Exceptions.unauthorized("Invalid refresh token"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw Exceptions.unauthorized("Account is not active");
        }

        // Rotation: the old refresh token is single-use — revoke it and issue a fresh pair, so a
        // replayed/stolen-then-reused old token is detectable (an attacker's replay would fail
        // here since it's already revoked by the legitimate client's own refresh).
        existing.setRevokedAt(Instant.now());
        refreshTokenRepository.save(existing);

        return issueTokenPair(user);
    }

    @Transactional
    public void logout(LogoutRequest request) {
        String hash = jwtService.hashRefreshToken(request.refreshToken());
        refreshTokenRepository.findByTokenHash(hash).ifPresent(rt -> {
            rt.setRevokedAt(Instant.now());
            refreshTokenRepository.save(rt);
        });
    }

    private TokenResponse issueTokenPair(AppUser user) {
        List<String> roleNames = user.getRoles().stream().map(Role::getName).collect(Collectors.toList());
        String accessToken = jwtService.issueAccessToken(
                user.getId(), user.getOrganizationId(), roleNames, user.getTokenVersion());

        String rawRefreshToken = jwtService.issueOpaqueRefreshToken();
        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setId(UUID.randomUUID());
        refreshToken.setUserId(user.getId());
        refreshToken.setTokenHash(jwtService.hashRefreshToken(rawRefreshToken));
        refreshToken.setExpiresAt(jwtService.refreshTokenExpiry());
        refreshToken.setCreatedAt(Instant.now());
        refreshTokenRepository.save(refreshToken);

        return new TokenResponse(accessToken, rawRefreshToken);
    }
}
