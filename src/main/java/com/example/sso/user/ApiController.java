package com.example.sso.user;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

/** Sample protected resource: proves a JWT issued by this server is accepted. */
@RestController
public class ApiController {
    @GetMapping("/api/me")
    public Map<String, Object> me(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("sub", jwt.getSubject(), "roles", jwt.getClaimAsStringList("roles"),
                      "scope", jwt.getClaimAsString("scope"));
    }
}
