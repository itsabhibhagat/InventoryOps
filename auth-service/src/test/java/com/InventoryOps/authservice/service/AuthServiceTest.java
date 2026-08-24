package com.InventoryOps.authservice.service;

import com.InventoryOps.authservice.dto.AuthDtos.*;
import com.InventoryOps.authservice.entity.AppUser;
import com.InventoryOps.authservice.entity.RefreshToken;
import com.InventoryOps.authservice.entity.Role;
import com.InventoryOps.authservice.enums.UserStatus;
import com.InventoryOps.authservice.event.OutboxWriter;
import com.InventoryOps.authservice.exception.ApiException;
import com.InventoryOps.authservice.repository.*;
import com.InventoryOps.authservice.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock private OrganizationRepository organizationRepository;
    @Mock private AppUserRepository appUserRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private OrganizationServiceConfigRepository serviceConfigRepository;
    @Mock private OutboxWriter outboxWriter;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    // Real instance — cheap, no external deps, and testing our own signing/verification is the point.
    private final JwtService jwtService = new JwtService(
            "test-only-secret-key-at-least-32-bytes-long!!", 15, 30);

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(organizationRepository, appUserRepository, roleRepository,
                refreshTokenRepository, serviceConfigRepository, passwordEncoder, jwtService, outboxWriter);
    }

    @Test
    void signup_createsOrgOwnerAndDefaultServiceConfig() {
        when(appUserRepository.existsByEmail("owner@acme.test")).thenReturn(false);
        Role ownerRole = new Role();
        ownerRole.setId(UUID.randomUUID());
        ownerRole.setName("Owner");
        when(roleRepository.findByOrganizationIdIsNullAndName("Owner")).thenReturn(Optional.of(ownerRole));

        SignupResponse response = authService.signup(
                new SignupRequest("Acme Inc", "owner@acme.test", "supersecret123"));

        assertThat(response.email()).isEqualTo("owner@acme.test");
        verify(organizationRepository).save(any());
        verify(appUserRepository).save(any());
        // One OrganizationServiceConfig row per service in the catalog (Section 40 Flow A: all
        // enabled by default), plus the OrganizationCreated outbox event.
        verify(serviceConfigRepository, times(ServiceCatalog.INTERNAL_TO_FRIENDLY.size())).save(any());
        verify(outboxWriter).append(eq("Organization"), any(), eq("OrganizationCreated"), any(), any());
    }

    @Test
    void signup_duplicateEmail_conflicts() {
        when(appUserRepository.existsByEmail("owner@acme.test")).thenReturn(true);

        assertThatThrownBy(() -> authService.signup(
                new SignupRequest("Acme Inc", "owner@acme.test", "supersecret123")))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void login_wrongPassword_unauthorized() {
        AppUser user = activeUser("owner@acme.test", "correct-password");
        when(appUserRepository.findByEmail("owner@acme.test")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest("owner@acme.test", "wrong-password")))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void login_success_issuesTokenPairAndStoresHashedRefreshToken() {
        AppUser user = activeUser("owner@acme.test", "correct-password");
        when(appUserRepository.findByEmail("owner@acme.test")).thenReturn(Optional.of(user));

        TokenResponse tokens = authService.login(new LoginRequest("owner@acme.test", "correct-password"));

        assertThat(tokens.accessToken()).isNotBlank();
        assertThat(tokens.refreshToken()).isNotBlank();
        // Signature/claims round-trip against the real JwtService.
        var claims = jwtService.parseAndValidate(tokens.accessToken());
        assertThat(claims.getSubject()).isEqualTo(user.getId().toString());
        assertThat(claims.get("org_id")).isEqualTo(user.getOrganizationId().toString());

        verify(refreshTokenRepository).save(argThat(rt ->
                rt.getTokenHash().equals(jwtService.hashRefreshToken(tokens.refreshToken()))
                        && rt.getUserId().equals(user.getId())));
    }

    @Test
    void refresh_rotatesToken_andRevokesOld() {
        AppUser user = activeUser("owner@acme.test", "pw");
        RefreshToken stored = new RefreshToken();
        stored.setId(UUID.randomUUID());
        stored.setUserId(user.getId());
        stored.setTokenHash(jwtService.hashRefreshToken("raw-refresh-token"));
        stored.setExpiresAt(Instant.now().plusSeconds(3600));

        when(refreshTokenRepository.findByTokenHash(jwtService.hashRefreshToken("raw-refresh-token")))
                .thenReturn(Optional.of(stored));
        when(appUserRepository.findById(user.getId())).thenReturn(Optional.of(user));

        TokenResponse tokens = authService.refresh(new RefreshRequest("raw-refresh-token"));

        assertThat(tokens.accessToken()).isNotBlank();
        assertThat(stored.getRevokedAt()).isNotNull(); // old one revoked — single-use rotation
        verify(refreshTokenRepository, times(2)).save(any()); // revoke old + save new
    }

    @Test
    void refresh_expiredToken_rejected() {
        AppUser user = activeUser("owner@acme.test", "pw");
        RefreshToken expired = new RefreshToken();
        expired.setId(UUID.randomUUID());
        expired.setUserId(user.getId());
        expired.setTokenHash(jwtService.hashRefreshToken("raw"));
        expired.setExpiresAt(Instant.now().minusSeconds(1));

        when(refreshTokenRepository.findByTokenHash(jwtService.hashRefreshToken("raw")))
                .thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> authService.refresh(new RefreshRequest("raw")))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void logout_revokesRefreshToken() {
        RefreshToken stored = new RefreshToken();
        stored.setId(UUID.randomUUID());
        stored.setTokenHash(jwtService.hashRefreshToken("raw"));
        when(refreshTokenRepository.findByTokenHash(jwtService.hashRefreshToken("raw")))
                .thenReturn(Optional.of(stored));

        authService.logout(new LogoutRequest("raw"));

        assertThat(stored.getRevokedAt()).isNotNull();
        verify(refreshTokenRepository).save(stored);
    }

    private AppUser activeUser(String email, String rawPassword) {
        AppUser user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setOrganizationId(UUID.randomUUID());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setStatus(UserStatus.ACTIVE);
        user.setTokenVersion(0);
        Role role = new Role();
        role.setId(UUID.randomUUID());
        role.setName("Owner");
        user.setRoles(Set.of(role));
        return user;
    }
}
