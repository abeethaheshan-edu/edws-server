package com.edws.gov.service;

import com.edws.gov.config.FrontendProperties;
import com.edws.gov.dto.auth.AcceptInvitationRequest;
import com.edws.gov.entity.InvitationToken;
import com.edws.gov.entity.TeamSlot;
import com.edws.gov.entity.User;
import com.edws.gov.entity.UserProfile;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.SlotStatus;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.notification.NotificationRequest;
import com.edws.gov.notification.NotificationService;
import com.edws.gov.repo.InvitationTokenRepository;
import com.edws.gov.repo.PasswordResetTokenRepository;
import com.edws.gov.repo.TeamSlotRepository;
import com.edws.gov.repo.UserRepository;
import com.edws.gov.security.JwtService;
import com.edws.gov.security.SessionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JoinRequestTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordResetTokenRepository resetTokenRepository;
    @Mock private com.edws.gov.repo.RefreshTokenRepository refreshTokenRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private JwtService jwtService;
    @Mock private NotificationService notificationService;
    @Mock private SessionContext session;
    @Mock private InvitationTokenRepository invitationRepository;
    @Mock private TeamSlotRepository teamSlotRepository;

    private AuthService authService;
    private User invited;

    @BeforeEach
    void setUp() {
        FrontendProperties frontend = new FrontendProperties("http://localhost:4200", null, null, 30, null, 72);
        authService = new AuthService(userRepository, resetTokenRepository, refreshTokenRepository, passwordEncoder, jwtService,
                notificationService, frontend, session, invitationRepository, teamSlotRepository);

        invited = new User();
        invited.setId("user-1");
        invited.setEmail("drawer@gov.lk");
        invited.setRole(Role.DRAWER);
        invited.setStatus(UserStatus.PENDING);
        invited.setProfile(new UserProfile());

        when(userRepository.findById("user-1")).thenReturn(Optional.of(invited));
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
    }

    @Test
    @DisplayName("the join email carries a link, and the stored token is only a hash")
    void joinRequestStoresHashOnly() {
        authService.sendJoinRequest(invited, null);

        ArgumentCaptor<InvitationToken> token = ArgumentCaptor.forClass(InvitationToken.class);
        ArgumentCaptor<NotificationRequest> mail = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(invitationRepository).deleteByUserId("user-1");
        verify(invitationRepository).save(token.capture());
        verify(notificationService).send(mail.capture());

        String link = ((com.edws.gov.dto.auth.JoinRequestContent) mail.getValue().getContent()).joinLink();
        String raw = link.substring(link.indexOf("token=") + 6);
        assertTrue(link.startsWith("http://localhost:4200/auth/join?token="));
        assertFalse(token.getValue().getTokenHash().equals(raw));
        assertFalse(mail.getValue().getContent().toString().contains(raw));
        assertTrue(token.getValue().getExpiresAt().isAfter(Instant.now().plusSeconds(71 * 3600)));
    }

    @Test
    @DisplayName("accepting sets the person's own password and activates the account")
    void acceptActivates() {
        InvitationToken token = validToken();
        TeamSlot slot = new TeamSlot();
        slot.setStatus(SlotStatus.INVITED);
        when(invitationRepository.findByTokenHash(anyString())).thenReturn(Optional.of(token));
        when(teamSlotRepository.findByUserId("user-1")).thenReturn(Optional.of(slot));

        authService.acceptInvitation("raw-token",
                new AcceptInvitationRequest("Nimal Perera", "0771234567", "Str0ngPass!", "Str0ngPass!"));

        assertEquals(UserStatus.ACTIVE, invited.getStatus());
        assertEquals("hashed", invited.getPassword());
        assertEquals("Nimal Perera", invited.getProfile().getFullName());
        assertFalse(invited.isTempPassword());
        assertNotNull(token.getUsedAt());
        assertEquals(SlotStatus.FILLED, slot.getStatus());
    }

    @Test
    @DisplayName("an expired join link is refused")
    void expiredIsRefused() {
        InvitationToken token = validToken();
        token.setExpiresAt(Instant.now().minusSeconds(60));
        when(invitationRepository.findByTokenHash(anyString())).thenReturn(Optional.of(token));

        ApiException thrown = assertThrows(ApiException.class, () -> authService.acceptInvitation("raw-token",
                new AcceptInvitationRequest("Nimal", null, "Str0ngPass!", "Str0ngPass!")));

        assertEquals(ErrorCode.INVITATION_EXPIRED, thrown.getErrorCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("a join link cannot be used twice")
    void usedIsRefused() {
        InvitationToken token = validToken();
        token.setUsedAt(Instant.now());
        when(invitationRepository.findByTokenHash(anyString())).thenReturn(Optional.of(token));

        ApiException thrown = assertThrows(ApiException.class, () -> authService.previewInvitation("raw-token"));

        assertEquals(ErrorCode.INVITATION_INVALID, thrown.getErrorCode());
    }

    @Test
    @DisplayName("a join link for an account that is no longer pending is refused")
    void deactivatedAccountCannotJoin() {
        invited.setStatus(UserStatus.INACTIVE);
        when(invitationRepository.findByTokenHash(anyString())).thenReturn(Optional.of(validToken()));

        ApiException thrown = assertThrows(ApiException.class, () -> authService.acceptInvitation("raw-token",
                new AcceptInvitationRequest("Nimal", null, "Str0ngPass!", "Str0ngPass!")));

        assertEquals(ErrorCode.INVITATION_INVALID, thrown.getErrorCode());
    }

    @Test
    @DisplayName("the password and its confirmation must match")
    void confirmationMustMatch() {
        ApiException thrown = assertThrows(ApiException.class, () -> authService.acceptInvitation("raw-token",
                new AcceptInvitationRequest("Nimal", null, "Str0ngPass!", "different")));

        assertEquals(ErrorCode.PASSWORD_CONFIRMATION_MISMATCH, thrown.getErrorCode());
    }

    private InvitationToken validToken() {
        return InvitationToken.builder()
                .userId("user-1")
                .tokenHash("hash")
                .expiresAt(Instant.now().plusSeconds(3600))
                .createdAt(Instant.now())
                .build();
    }
}
