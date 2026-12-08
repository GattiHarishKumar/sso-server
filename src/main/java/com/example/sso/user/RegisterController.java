package com.example.sso.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
public class RegisterController {
    public record RegisterRequest(@NotBlank String username, @NotBlank @Size(min = 8) String password) {}

    private final AppUserRepository repo;
    private final PasswordEncoder encoder;
    public RegisterController(AppUserRepository repo, PasswordEncoder encoder) {
        this.repo = repo; this.encoder = encoder;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest req) {
        if (repo.existsByUsername(req.username()))
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "username taken"));
        AppUser u = new AppUser();
        u.setUsername(req.username());
        u.setPassword(encoder.encode(req.password()));
        repo.save(u);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("status", "registered"));
    }
}
