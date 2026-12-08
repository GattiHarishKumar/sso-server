package com.example.sso.config;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;

import java.time.Duration;
import java.util.UUID;

/** Registers two demo "apps" that share this one login (that's the SSO). */
@Configuration
public class ClientSeeder {

    @Bean
    CommandLineRunner seed(RegisteredClientRepository repo, PasswordEncoder enc) {
        return args -> {
            TokenSettings tokens = TokenSettings.builder()
                .accessTokenTimeToLive(Duration.ofMinutes(15))
                .refreshTokenTimeToLive(Duration.ofDays(7))
                .reuseRefreshTokens(false)
                .build();

            if (repo.findByClientId("app-one") == null) {
                repo.save(RegisteredClient.withId(UUID.randomUUID().toString())
                    .clientId("app-one")
                    .clientSecret(enc.encode("secret-one"))
                    .clientName("App One")
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                    .redirectUri("http://127.0.0.1:8081/login/oauth2/code/app-one")
                    .redirectUri("https://oauth.pstmn.io/v1/callback")
                    .scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE).scope("api.read")
                    .clientSettings(ClientSettings.builder().requireAuthorizationConsent(true).build())
                    .tokenSettings(tokens).build());
            }

            // Public client (e.g. a SPA): no secret, PKCE mandatory
            RegisteredClient appTwo = repo.findByClientId("app-two");
            if (appTwo == null) {
                repo.save(RegisteredClient.withId(UUID.randomUUID().toString())
                    .clientId("app-two")
                    .clientName("App Two (SPA)")
                    .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                    .redirectUri("http://127.0.0.1:8082/login/oauth2/code/app-two")
                    .redirectUri("https://oauth.pstmn.io/v1/callback")
                    .scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE).scope("api.read")
                    .clientSettings(ClientSettings.builder().requireProofKey(true).requireAuthorizationConsent(false).build())
                    .tokenSettings(tokens).build());
            } else if (!appTwo.getRedirectUris().contains(
                    "http://127.0.0.1:8082/login/oauth2/code/app-two")) {
                repo.save(RegisteredClient.from(appTwo)
                    .redirectUri("http://127.0.0.1:8082/login/oauth2/code/app-two")
                    .build());
            }
        };
    }
}
