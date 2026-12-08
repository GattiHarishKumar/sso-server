package com.example.sso.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configuration.OAuth2AuthorizationServerConfiguration;
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configurers.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** Chain 1: the OAuth2 / OIDC endpoints (/oauth2/authorize, /oauth2/token, /.well-known/..., /userinfo). */
    @Bean @Order(1)
    SecurityFilterChain authServerChain(HttpSecurity http) throws Exception {
        OAuth2AuthorizationServerConfiguration.applyDefaultSecurity(http);
        http.getConfigurer(OAuth2AuthorizationServerConfigurer.class)
            .oidc(Customizer.withDefaults());
        http.exceptionHandling(e -> e.defaultAuthenticationEntryPointFor(
                new LoginUrlAuthenticationEntryPoint("/login"),
                new MediaTypeRequestMatcher(MediaType.TEXT_HTML)))
            .oauth2ResourceServer(rs -> rs.jwt(Customizer.withDefaults()));
        return http.build();
    }

    /** Chain 2: the login form (this session is what makes SSO work) + our own APIs. */
    @Bean @Order(2)
    SecurityFilterChain defaultChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(a -> a
                .requestMatchers("/register", "/error").permitAll()
                .anyRequest().authenticated())
            .csrf(c -> c.ignoringRequestMatchers("/register"))
            .formLogin(Customizer.withDefaults())
            .oauth2ResourceServer(rs -> rs.jwt(Customizer.withDefaults()));
        return http.build();
    }

    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean AuthorizationServerSettings settings() {
        return AuthorizationServerSettings.builder().issuer("http://localhost:9000").build();
    }

    // --- Persist clients, issued tokens and consent in PostgreSQL ---
    @Bean RegisteredClientRepository clients(JdbcTemplate jdbc) { return new JdbcRegisteredClientRepository(jdbc); }

    @Bean OAuth2AuthorizationService authorizations(JdbcTemplate jdbc, RegisteredClientRepository c) {
        return new JdbcOAuth2AuthorizationService(jdbc, c);
    }

    @Bean OAuth2AuthorizationConsentService consents(JdbcTemplate jdbc, RegisteredClientRepository c) {
        return new JdbcOAuth2AuthorizationConsentService(jdbc, c);
    }

    // --- Persisted JWT signing key (RSA) ---
    @Bean JWKSource<SecurityContext> jwkSource() throws Exception {
        Path publicKeyPath = Path.of("keys/public.der");
        Path privateKeyPath = Path.of("keys/private.der");
        boolean publicKeyExists = Files.exists(publicKeyPath);
        boolean privateKeyExists = Files.exists(privateKeyPath);
        if (publicKeyExists != privateKeyExists) {
            throw new IllegalStateException("Both keys/public.der and keys/private.der must exist together");
        }

        KeyPair kp;
        if (publicKeyExists) {
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            kp = new KeyPair(
                keyFactory.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(publicKeyPath))),
                keyFactory.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(privateKeyPath))));
        } else {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            kp = gen.generateKeyPair();
            Files.createDirectories(publicKeyPath.getParent());
            Files.write(publicKeyPath, kp.getPublic().getEncoded());
            Files.write(privateKeyPath, kp.getPrivate().getEncoded());
            if (Files.getFileStore(privateKeyPath).supportsFileAttributeView("posix")) {
                Files.setPosixFilePermissions(privateKeyPath, Set.of(
                    java.nio.file.attribute.PosixFilePermission.OWNER_READ,
                    java.nio.file.attribute.PosixFilePermission.OWNER_WRITE));
            }
        }
        RSAKey rsa = new RSAKey.Builder((RSAPublicKey) kp.getPublic())
            .privateKey((RSAPrivateKey) kp.getPrivate())
            .keyID("sso-key-1").build();
        return new ImmutableJWKSet<>(new JWKSet(rsa));
    }

    @Bean JwtDecoder jwtDecoder(JWKSource<SecurityContext> src) {
        return OAuth2AuthorizationServerConfiguration.jwtDecoder(src);
    }

    /** Add the user's roles to the access token as a custom claim. */
    @Bean OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer() {
        return ctx -> {
            if (OAuth2TokenType.ACCESS_TOKEN.equals(ctx.getTokenType())) {
                Set<String> roles = ctx.getPrincipal().getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
                ctx.getClaims().claim("roles", roles);
            }
        };
    }
}
