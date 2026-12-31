package com.foursshop.agent.application;

import com.foursshop.agent.infrastructure.persistence.mapper.AuthMapper;
import com.foursshop.agent.infrastructure.persistence.record.UserAccountRow;
import com.foursshop.agent.security.AuthenticatedUser;
import com.foursshop.agent.security.JwtTokenService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

/**
 * Login use case that validates IAM credentials and issues JWT access tokens.
 */
@Service
public class AuthenticationService {

    private final AuthMapper authMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokenService;

    /**
     * Creates the authentication service.
     *
     * @param authMapper IAM user and role lookup mapper
     * @param passwordEncoder BCrypt password verifier
     * @param tokenService JWT issuer
     * @implNote Called by Spring dependency injection at application startup.
     */
    public AuthenticationService(
            AuthMapper authMapper,
            PasswordEncoder passwordEncoder,
            JwtTokenService tokenService
    ) {
        this.authMapper = authMapper;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    /**
     * Authenticates a username/password pair and returns an access token.
     *
     * @param tenantCode tenant business code
     * @param username login name
     * @param password raw password supplied over HTTPS
     * @return token, expiration and non-sensitive user profile
     * @throws BadCredentialsException when the account or password is invalid
     * @implNote Called by AuthController.login. The password hash is never returned.
     */
    public LoginResult login(String tenantCode, String username, String password) {
        UserAccountRow account = authMapper.findByUsername(tenantCode, username);
        if (account == null || !passwordEncoder.matches(password, account.passwordHash())) {
            throw new BadCredentialsException("Invalid username or password.");
        }

        List<String> roles = Arrays.stream(account.roleCodes().split(","))
                .map(String::trim)
                .filter(role -> !role.isEmpty())
                .toList();

        AuthenticatedUser user = new AuthenticatedUser(
                account.userId(),
                account.tenantId(),
                account.username(),
                account.displayName(),
                roles
        );

        return new LoginResult(
                tokenService.issueToken(user),
                "Bearer",
                tokenService.getExpirationSeconds(),
                new UserProfile(user.userId().toString(), user.username(),
                        user.displayName(), user.roles())
        );
    }

    /**
     * Login response returned to the browser.
     *
     * @param accessToken signed JWT
     * @param tokenType token scheme
     * @param expiresIn token lifetime in seconds
     * @param user authenticated user profile
     */
    public record LoginResult(
            String accessToken,
            String tokenType,
            long expiresIn,
            UserProfile user
    ) {
    }

    /**
     * Safe user profile with no password or tenant secrets.
     *
     * @param userId user UUID
     * @param username login name
     * @param displayName display name
     * @param roles assigned roles
     */
    public record UserProfile(
            String userId,
            String username,
            String displayName,
            List<String> roles
    ) {
    }
}
