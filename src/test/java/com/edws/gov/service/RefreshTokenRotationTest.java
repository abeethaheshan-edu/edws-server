package com.edws.gov.service;

import com.edws.gov.config.FrontendProperties;
import com.edws.gov.dto.auth.LoginRequest;
import com.edws.gov.entity.RefreshToken;
import com.edws.gov.entity.User;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.notification.NotificationService;
import com.edws.gov.repo.InvitationTokenRepository;
import com.edws.gov.repo.PasswordResetTokenRepository;
import com.edws.gov.repo.RefreshTokenRepository;
import com.edws.gov.repo.TeamSlotRepository;
import com.edws.gov.repo.UserRepository;
import com.edws.gov.security.JwtService;
import com.edws.gov.security.JwtProperties;
import com.edws.gov.security.SessionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RefreshTokenRotationTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordResetTokenRepository resetTokenRepository;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private NotificationService notificationService;
    @Mock private SessionContext session;
    @Mock private InvitationTokenRepository invitationRepository;
    @Mock private TeamSlotRepository teamSlotRepository;

    private AuthService authService;
    private final Map<String, RefreshToken> store = new HashMap<>();
    private User user;

    @BeforeEach
    void setUp() {
        PasswordEncoder encoder = new BCryptPasswordEncoder(4);
        JwtService jwtService = new JwtService(new JwtProperties(
                "a-test-signing-secret-that-is-long-enough-123456", 3600000, 604800000, "edws-test"));
        FrontendProperties frontend = new FrontendProperties("http://localhost:4200", null, null, 30, null, 72);
        authService = new AuthService(userRepository, resetTokenRepository, refreshTokenRepository, encoder,
                jwtService, notificationService, frontend, session, invitationRepository, teamSlotRepository);

        user = new User();
        user.setId("user-1");
        user.setEmail("officer@gov.lk");
        user.setRole(Role.APPROVER);
        user.setStatus(UserStatus.ACTIVE);
        user.setPassword(encoder.encode("Str0ngPass!"));
        when(userRepository.findByEmail("officer@gov.lk")).thenReturn(Optional.of(user));
        when(userRepository.findById("user-1")).thenReturn(Optional.of(user));

        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> {
            RefreshToken token = invocation.getArgument(0);
            store.put(token.getTokenId(), token);
            return token;
        });
        when(refreshTokenRepository.findByTokenId(anyString()))
                .thenAnswer(invocation -> Optional.ofNullable(store.get(invocation.<String>getArgument(0))));
    }

    @Test
    @DisplayName("each refresh issues a new refresh token and retires the old one")
    void refreshRotatesTheToken() {
        String firstRefresh = authService.login(new LoginRequest("officer@gov.lk", "Str0ngPass!")).refreshToken();

        var refreshed = authService.refresh(firstRefresh);

        assertNotEquals(firstRefresh, refreshed.refreshToken());
        assertTrue(store.values().stream().anyMatch(RefreshToken::isUsed));
    }

    @Test
    @DisplayName("a refresh token that was already used is rejected and every token for the user is revoked")
    void replayedRefreshTokenRevokesEverything() {
        String firstRefresh = authService.login(new LoginRequest("officer@gov.lk", "Str0ngPass!")).refreshToken();
        authService.refresh(firstRefresh);

        ApiException thrown = assertThrows(ApiException.class, () -> authService.refresh(firstRefresh));

        assertEquals(ErrorCode.TOKEN_INVALID, thrown.getErrorCode());
        verify(refreshTokenRepository).deleteByUserId("user-1");
    }

    @Test
    @DisplayName("an unknown refresh token id is rejected")
    void unknownRefreshTokenRejected() {
        String refresh = authService.login(new LoginRequest("officer@gov.lk", "Str0ngPass!")).refreshToken();
        store.clear();

        assertEquals(ErrorCode.TOKEN_INVALID,
                assertThrows(ApiException.class, () -> authService.refresh(refresh)).getErrorCode());
    }

    @Test
    @DisplayName("logging out deletes the refresh token so it cannot refresh again")
    void logoutRevokesTheToken() {
        String refresh = authService.login(new LoginRequest("officer@gov.lk", "Str0ngPass!")).refreshToken();
        when(refreshTokenRepository.findByTokenId(anyString()))
                .thenAnswer(invocation -> Optional.ofNullable(store.remove(invocation.<String>getArgument(0))));

        authService.logout(refresh);

        verify(refreshTokenRepository).delete(any(RefreshToken.class));
    }
}
