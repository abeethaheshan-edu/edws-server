package com.edws.gov.service;

import com.edws.gov.config.FrontendProperties;
import com.edws.gov.dto.auth.AuthenticatedUserResponse;
import com.edws.gov.dto.auth.AcceptInvitationRequest;
import com.edws.gov.dto.auth.ForgotPasswordRequest;
import com.edws.gov.dto.auth.InvitationPreviewResponse;
import com.edws.gov.dto.auth.JoinRequestContent;
import com.edws.gov.dto.auth.LoginRequest;
import com.edws.gov.dto.auth.OfficialInvitationContent;
import com.edws.gov.dto.auth.PasswordResetContent;
import com.edws.gov.dto.auth.ResetPasswordRequest;
import com.edws.gov.dto.auth.UpdatePasswordRequest;
import com.edws.gov.entity.InvitationToken;
import com.edws.gov.entity.PasswordResetToken;
import com.edws.gov.entity.User;
import com.edws.gov.enums.Role;
import com.edws.gov.enums.UserStatus;
import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import com.edws.gov.notification.NotificationChannel;
import com.edws.gov.notification.NotificationRecipient;
import com.edws.gov.notification.NotificationRequest;
import com.edws.gov.notification.NotificationService;
import com.edws.gov.repo.InvitationTokenRepository;
import com.edws.gov.entity.RefreshToken;
import com.edws.gov.repo.PasswordResetTokenRepository;
import com.edws.gov.repo.RefreshTokenRepository;
import com.edws.gov.repo.TeamSlotRepository;
import com.edws.gov.repo.UserRepository;
import com.edws.gov.security.AuthHeaders;
import com.edws.gov.security.JwtService;
import com.edws.gov.security.SessionContext;
import com.edws.gov.security.TemporaryPassword;
import com.edws.gov.security.TokenType;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String RESET_TEMPLATE = "password-reset";
    private static final String INVITATION_TEMPLATE = "official-invitation";
    private static final String JOIN_TEMPLATE = "official-join-request";
    private static final String ROLE_POLICY_LOCATION = "roles/";

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final NotificationService notificationService;
    private final FrontendProperties frontend;
    private final SessionContext session;
    private final InvitationTokenRepository invitationRepository;
    private final TeamSlotRepository teamSlotRepository;

    private final Map<Role, String> rolePolicies = new EnumMap<>(Role.class);

    public AuthService(UserRepository userRepository,
                       PasswordResetTokenRepository resetTokenRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       NotificationService notificationService,
                       FrontendProperties frontend,
                       SessionContext session,
                       InvitationTokenRepository invitationRepository,
                       TeamSlotRepository teamSlotRepository) {
        this.userRepository = userRepository;
        this.resetTokenRepository = resetTokenRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.notificationService = notificationService;
        this.frontend = frontend;
        this.session = session;
        this.invitationRepository = invitationRepository;
        this.teamSlotRepository = teamSlotRepository;
    }

    @PostConstruct
    void loadRolePolicies() {
        for (Role role : Role.values()) {
            String location = ROLE_POLICY_LOCATION + role.name() + ".json";
            ClassPathResource resource = new ClassPathResource(location);

            if (!resource.exists()) {
                throw new IllegalStateException(
                        "Missing role policy file classpath:" + location
                                + ". Every Role must have one, otherwise the front end receives an "
                                + "empty policy and silently hides every screen for that role.");
            }
            try (InputStream in = resource.getInputStream()) {
                rolePolicies.put(role, new String(in.readAllBytes(), StandardCharsets.UTF_8).trim());
            } catch (IOException ex) {
                throw new IllegalStateException("Could not read classpath:" + location, ex);
            }
        }
        log.info("Loaded {} role policy files", rolePolicies.size());
    }

    public AuthResult login(LoginRequest request) {
        String email = normalise(request.email());

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_CREDENTIALS));

        if (user.getPassword() == null
                || !passwordEncoder.matches(request.password(), user.getPassword())) {
            log.warn("Failed login attempt for {}", email);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }

        log.info("User {} signed in with role {}", user.getId(), user.getRole());
        return issueTokens(user);
    }

    public AuthResult refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new ApiException(ErrorCode.TOKEN_MISSING,
                    "Refresh token must be sent in the " + AuthHeaders.REFRESH_TOKEN + " header");
        }

        String tokenId = jwtService.extractTokenId(refreshToken.trim(), TokenType.REFRESH);
        String userId = jwtService.extractUserId(refreshToken.trim(), TokenType.REFRESH);

        RefreshToken stored = refreshTokenRepository.findByTokenId(tokenId).orElse(null);
        if (stored == null || !stored.getUserId().equals(userId)) {
            throw new ApiException(ErrorCode.TOKEN_INVALID);
        }
        if (stored.isUsed()) {
            log.warn("Refresh token for user {} was replayed; revoking every refresh token", userId);
            refreshTokenRepository.deleteByUserId(userId);
            throw new ApiException(ErrorCode.TOKEN_INVALID);
        }
        if (stored.isExpired()) {
            refreshTokenRepository.delete(stored);
            throw new ApiException(ErrorCode.TOKEN_EXPIRED);
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }

        stored.setUsedAt(Instant.now());
        refreshTokenRepository.save(stored);
        return issueTokens(user);
    }

    public String rolePolicyForCurrentUser() {
        User current = session.getCurrentUser();
        Role role = current.getRole();
        log.info("Access policy requested by userId={} email={} role={}",
                current.getId(), current.getEmail(), role);
        if (role == null) {
            throw new ApiException(ErrorCode.ROLE_DEFINITION_NOT_FOUND, "This account has no role");
        }
        String policy = rolePolicies.get(role);
        if (policy == null) {
            throw new ApiException(ErrorCode.ROLE_DEFINITION_NOT_FOUND,
                    "No access policy exists for role " + role);
        }
        return policy;
    }

    public String allRolePolicies() {
        StringJoiner joiner = new StringJoiner(",", "[", "]");
        rolePolicies.values().forEach(joiner::add);
        return joiner.toString();
    }

    public void requestPasswordReset(ForgotPasswordRequest request) {
        String email = normalise(request.email());
        Optional<User> optUser = userRepository.findByEmail(email);

        if (optUser.isEmpty() || optUser.get().getStatus() != UserStatus.ACTIVE) {
            log.info("Password reset requested for an unknown or inactive account");
            return;
        }

        User user = optUser.get();
        String rawToken = generateSecret(32);
        long expiryMinutes = frontend.resetTokenExpiryMinutes();

        resetTokenRepository.deleteByUserId(user.getId());
        resetTokenRepository.save(PasswordResetToken.builder()
                .userId(user.getId())
                .tokenHash(sha256(rawToken))
                .expiresAt(Instant.now().plusSeconds(expiryMinutes * 60))
                .createdAt(Instant.now())
                .build());

        notificationService.send(NotificationRequest.builder()
                .template(RESET_TEMPLATE)
                .channel(NotificationChannel.EMAIL)
                .subject("Reset your eDWS password")
                .recipient(NotificationRecipient.builder()
                        .userId(user.getId())
                        .name(fullName(user))
                        .email(user.getEmail())
                        .phone(phone(user))
                        .build())
                .content(new PasswordResetContent(
                        fullName(user),
                        frontend.resetPasswordLink(rawToken),
                        expiryMinutes))
                .build());

        log.info("Password reset link issued for user {}", user.getId());
    }

    public void sendOfficialInvitation(User user, String temporaryPassword) {
        notificationService.send(NotificationRequest.builder()
                .template(INVITATION_TEMPLATE)
                .channel(NotificationChannel.EMAIL)
                .subject("Your eDWS account has been created")
                .recipient(NotificationRecipient.builder()
                        .userId(user.getId())
                        .name(fullName(user))
                        .email(user.getEmail())
                        .phone(phone(user))
                        .build())
                .content(new OfficialInvitationContent(
                        fullName(user),
                        user.getEmail(),
                        user.getRole() == null ? "" : user.getRole().name(),
                        temporaryPassword,
                        frontend.loginLink()))
                .build());

        log.info("Invitation email queued for user {}", user.getId());
    }

    public void sendJoinRequest(User user, User inviter) {
        String rawToken = generateSecret(32);
        long expiryHours = frontend.invitationExpiryHours();

        invitationRepository.deleteByUserId(user.getId());
        invitationRepository.save(InvitationToken.builder()
                .userId(user.getId())
                .tokenHash(sha256(rawToken))
                .invitedById(inviter == null ? null : inviter.getId())
                .expiresAt(Instant.now().plusSeconds(expiryHours * 3600))
                .createdAt(Instant.now())
                .build());

        notificationService.send(NotificationRequest.builder()
                .template(JOIN_TEMPLATE)
                .channel(NotificationChannel.EMAIL)
                .subject("You are invited to join eDWS")
                .recipient(NotificationRecipient.builder()
                        .userId(user.getId())
                        .name(fullName(user))
                        .email(user.getEmail())
                        .phone(phone(user))
                        .build())
                .content(new JoinRequestContent(
                        fullName(user),
                        user.getEmail(),
                        user.getRole() == null ? "" : user.getRole().name(),
                        user.level() == null ? "" : user.level().name(),
                        areaLabel(user),
                        inviter == null ? null : fullName(inviter),
                        frontend.joinLink(rawToken),
                        expiryHours))
                .build());

        log.info("Join request issued for user {}", user.getId());
    }

    public void revokeInvitations(String userId) {
        invitationRepository.deleteByUserId(userId);
        refreshTokenRepository.deleteByUserId(userId);
    }

    public InvitationPreviewResponse previewInvitation(String rawToken) {
        InvitationToken token = loadInvitation(rawToken);
        User user = pendingUserOf(token);
        String invitedBy = token.getInvitedById() == null ? null
                : userRepository.findById(token.getInvitedById()).map(this::fullName).orElse(null);
        return new InvitationPreviewResponse(
                user.getEmail(),
                fullName(user),
                user.getRole(),
                user.level(),
                user.getProvince() == null ? null : user.getProvince().getName(),
                user.getDistrict() == null ? null : user.getDistrict().getName(),
                user.getDsDivision() == null ? null : user.getDsDivision().getName(),
                user.getGnDivision() == null ? null : user.getGnDivision().getName(),
                invitedBy,
                token.getExpiresAt());
    }

    public void acceptInvitation(String rawToken, AcceptInvitationRequest request) {
        assertConfirmationMatches(request.password(), request.confirmPassword());
        InvitationToken token = loadInvitation(rawToken);
        User user = pendingUserOf(token);

        com.edws.gov.entity.UserProfile profile = user.getProfile() == null
                ? new com.edws.gov.entity.UserProfile() : user.getProfile();
        if (request.fullName() != null && !request.fullName().isBlank()) {
            profile.setFullName(request.fullName().trim());
        }
        if (request.telephone() != null && !request.telephone().isBlank()) {
            profile.setPhone(request.telephone().trim());
        }
        if (profile.getFullName() == null || profile.getFullName().isBlank()) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "Full name is required to join");
        }
        user.setProfile(profile);
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setTempPassword(false);
        user.setStatus(UserStatus.ACTIVE);
        userRepository.save(user);

        token.setUsedAt(Instant.now());
        invitationRepository.save(token);

        teamSlotRepository.findByUserId(user.getId()).ifPresent(slot -> {
            slot.setStatus(com.edws.gov.enums.SlotStatus.FILLED);
            teamSlotRepository.save(slot);
        });

        log.info("User {} accepted the join request", user.getId());
    }

    private InvitationToken loadInvitation(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new ApiException(ErrorCode.INVITATION_INVALID);
        }
        InvitationToken token = invitationRepository.findByTokenHash(sha256(rawToken.trim()))
                .orElseThrow(() -> new ApiException(ErrorCode.INVITATION_INVALID));
        if (token.isUsed()) {
            throw new ApiException(ErrorCode.INVITATION_INVALID);
        }
        if (token.isExpired()) {
            throw new ApiException(ErrorCode.INVITATION_EXPIRED);
        }
        return token;
    }

    private User pendingUserOf(InvitationToken token) {
        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new ApiException(ErrorCode.INVITATION_INVALID));
        if (user.getStatus() != UserStatus.PENDING) {
            throw new ApiException(ErrorCode.INVITATION_INVALID);
        }
        return user;
    }

    private String areaLabel(User user) {
        if (user.getGnDivision() != null) {
            return user.getGnDivision().getName();
        }
        if (user.getDsDivision() != null) {
            return user.getDsDivision().getName();
        }
        if (user.getDistrict() != null) {
            return user.getDistrict().getName();
        }
        if (user.getProvince() != null) {
            return user.getProvince().getName();
        }
        return "Sri Lanka";
    }

    public String generateTemporaryPassword() {
        return TemporaryPassword.generate();
    }

    public void resetPassword(String rawToken, ResetPasswordRequest request) {
        assertConfirmationMatches(request.newPassword(), request.confirmPassword());

        if (rawToken == null || rawToken.isBlank()) {
            throw new ApiException(ErrorCode.RESET_TOKEN_INVALID);
        }

        PasswordResetToken token = resetTokenRepository.findByTokenHash(sha256(rawToken))
                .orElseThrow(() -> new ApiException(ErrorCode.RESET_TOKEN_INVALID));

        if (token.isUsed()) {
            log.warn("Reset token for user {} was replayed", token.getUserId());
            throw new ApiException(ErrorCode.RESET_TOKEN_INVALID);
        }
        if (token.isExpired()) {
            throw new ApiException(ErrorCode.RESET_TOKEN_EXPIRED);
        }

        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new ApiException(ErrorCode.RESET_TOKEN_INVALID));

        if (user.getPassword() != null
                && passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new ApiException(ErrorCode.PASSWORD_REUSED);
        }

        user.setPassword(passwordEncoder.encode(request.newPassword()));
        user.setTempPassword(false);
        userRepository.save(user);

        token.setUsedAt(Instant.now());
        resetTokenRepository.save(token);

        log.info("Password reset completed for user {}", user.getId());
    }

    public void updatePassword(UpdatePasswordRequest request) {
        assertConfirmationMatches(request.newPassword(), request.confirmPassword());

        User caller = session.getCurrentUser();

        User user = userRepository.findById(caller.getId())
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));

        if (user.getPassword() == null
                || !passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            log.warn("Failed password update attempt for user {}", user.getId());
            throw new ApiException(ErrorCode.CURRENT_PASSWORD_INCORRECT);
        }

        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new ApiException(ErrorCode.PASSWORD_REUSED);
        }

        user.setPassword(passwordEncoder.encode(request.newPassword()));
        user.setTempPassword(false);
        userRepository.save(user);

        resetTokenRepository.deleteByUserId(user.getId());

        log.info("Password updated for user {}", user.getId());
    }

    private AuthResult issueTokens(User user) {
        JwtService.IssuedToken refreshToken = jwtService.generateRefreshToken(user);
        refreshTokenRepository.save(RefreshToken.builder()
                .userId(user.getId())
                .tokenId(refreshToken.tokenId())
                .expiresAt(refreshToken.expiresAt())
                .createdAt(Instant.now())
                .build());
        return new AuthResult(
                user.toAuthenticatedResponse(),
                jwtService.generateAccessToken(user),
                refreshToken.token(),
                jwtService.accessTokenTtlSeconds(),
                jwtService.refreshTokenTtlSeconds()
        );
    }

    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        try {
            String tokenId = jwtService.extractTokenId(refreshToken.trim(), TokenType.REFRESH);
            refreshTokenRepository.findByTokenId(tokenId).ifPresent(refreshTokenRepository::delete);
        } catch (ApiException ignored) {
            log.debug("Logout called with a token that could not be parsed");
        }
    }

    private void assertConfirmationMatches(String newPassword, String confirmPassword) {
        if (newPassword == null || !newPassword.equals(confirmPassword)) {
            throw new ApiException(ErrorCode.PASSWORD_CONFIRMATION_MISMATCH);
        }
    }

    private String generateSecret(int bytes) {
        byte[] buffer = new byte[bytes];
        RANDOM.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private String fullName(User user) {
        return user.getProfile() == null ? null : user.getProfile().getFullName();
    }

    private String phone(User user) {
        return user.getProfile() == null ? null : user.getProfile().getPhone();
    }

    private String normalise(String email) {
        return email == null ? null : email.trim().toLowerCase();
    }

    public record AuthResult(
            AuthenticatedUserResponse user,
            String accessToken,
            String refreshToken,
            long accessTokenTtlSeconds,
            long refreshTokenTtlSeconds
    ) {

        public HttpHeaders toHeaders() {
            HttpHeaders headers = new HttpHeaders();
            headers.set(AuthHeaders.ACCESS_TOKEN, accessToken);
            headers.set(AuthHeaders.REFRESH_TOKEN, refreshToken);
            headers.set(AuthHeaders.TOKEN_TYPE, AuthHeaders.BEARER);
            headers.set(AuthHeaders.ACCESS_TOKEN_EXPIRES_IN, String.valueOf(accessTokenTtlSeconds));
            headers.set(AuthHeaders.REFRESH_TOKEN_EXPIRES_IN, String.valueOf(refreshTokenTtlSeconds));
            headers.setCacheControl("no-store");
            return headers;
        }
    }
}
