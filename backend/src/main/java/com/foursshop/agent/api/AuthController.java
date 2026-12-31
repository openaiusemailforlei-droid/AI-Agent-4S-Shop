package com.foursshop.agent.api;

import com.foursshop.agent.application.AuthenticationService;
import com.foursshop.agent.application.dto.LoginRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication HTTP endpoints.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthenticationService authenticationService;

    /**
     * Creates the authentication controller.
     *
     * @param authenticationService login use case
     * @implNote Called by Spring dependency injection at application startup.
     */
    public AuthController(AuthenticationService authenticationService) {
        this.authenticationService = authenticationService;
    }

    /**
     * Authenticates a user and returns a signed JWT.
     *
     * @param request validated username and password
     * @return signed token and safe user profile
     * @implNote Called by Spring MVC for POST /api/v1/auth/login.
     */
    @PostMapping("/login")
    public AuthenticationService.LoginResult login(@Valid @RequestBody LoginRequest request) {
        return authenticationService.login(
                request.tenantCode(), request.username(), request.password());
    }
}
