# OAuth2 Login and SSO Demo

A Spring Boot 3.3 authorization server with OpenID Connect, JWT access tokens,
PostgreSQL persistence, and two Spring Security demo clients.

## Requirements

- JDK 17
- Maven
- Docker Desktop with Docker Compose

## Start the authorization server

From this directory:

```bash
docker compose up -d
mvn spring-boot:run
```

PostgreSQL maps host port `5433` to container port `5432` to avoid conflicts
with a local PostgreSQL service. The server is configured to connect to port
`5433`.

The server listens on `http://localhost:9000`. Verify discovery at
<http://localhost:9000/.well-known/openid-configuration>.

Register a demo user:

```bash
curl -X POST http://localhost:9000/register \
  -H 'Content-Type: application/json' \
  -d '{"username":"alice","password":"password123"}'
```

## Try the authorization-code flow

Open the following URL in a browser, sign in as `alice`, and approve consent:

```text
http://localhost:9000/oauth2/authorize?response_type=code&client_id=app-one&scope=openid%20profile%20api.read&redirect_uri=https://oauth.pstmn.io/v1/callback
```

Copy the `code` query parameter from the redirect URL, then exchange it (the
authorization code is short-lived and can only be used once):

```bash
curl -u app-one:secret-one \
  -d grant_type=authorization_code \
  -d code=PASTE_CODE \
  -d redirect_uri=https://oauth.pstmn.io/v1/callback \
  http://localhost:9000/oauth2/token
```

Use the returned access token with the protected API:

```bash
curl -H "Authorization: Bearer PASTE_ACCESS_TOKEN" \
  http://localhost:9000/api/me
```

The token response also includes a refresh token and, for OpenID Connect, an
ID token. The access token includes the user's `roles` claim. The public
signing key is published at <http://localhost:9000/oauth2/jwks>.

## Demo SSO with two client apps

Start each client in a separate terminal while the authorization server is
running:

```bash
cd demo-client
mvn spring-boot:run
```

```bash
cd demo-client-2
mvn spring-boot:run
```

Open <http://127.0.0.1:8081> and sign in as `alice`. Then open
<http://127.0.0.1:8082> in the same browser. The second app should use the
authorization server's existing login session and not ask for the password
again.

Use `127.0.0.1` for the apps and `localhost` for the authorization server:
the clients' redirect URIs are registered with `127.0.0.1`.

The first app is a confidential client (`app-one`) using a client secret. The
second is a public client (`app-two`) with PKCE required by the server and no
client secret. The server seeder adds the current callback URI to an existing
`app-two` registration when it starts; there is no need to delete the database
volume to apply this change.

## Signing key persistence

On first startup, the server creates an RSA key pair in `keys/`. It reuses that
key on later starts so tokens remain verifiable across restarts. The root
`.gitignore` excludes the directory; never commit `keys/private.der`. Back up
the keys securely if preserving tokens across machine or deployment changes.
If only one of the two key files exists, startup fails instead of silently
generating a mismatched key pair.

## Test

With PostgreSQL running, run:

```bash
mvn test
```

The registration test makes a unique username and checks that registration
returns HTTP 201.

## Flow

```text
Browser → Client App → Authorization Server → Login / Consent
Browser ← Client App ← Authorization Code ← Authorization Server
Client App → Authorization Server: exchange code for tokens (PKCE for app-two)
Client App → Protected API: Bearer access token
```

## Demo notes

- **Why PKCE?** It binds an authorization code to the client instance that
  initiated the flow, which is important for public clients that cannot keep a
  client secret confidential.
- **Why short-lived access tokens?** A stolen token has a limited useful
  lifetime; refresh tokens can obtain replacements without repeating login.
- **How does the API validate JWTs?** It verifies the signature using the
  authorization server's published public key from `/oauth2/jwks`.
- **Where is the SSO session?** The browser holds the authorization server's
  login session cookie. When the second client redirects to the same server,
  the existing session lets it authorize the user without another password
  prompt.

## Before production

Move demo client credentials and database credentials out of source
configuration, use HTTPS, add login rate limiting, and define an operational
key-rotation and backup process. The credentials in these demo projects are
for local development only.

## Publish this project to GitHub

Install and authenticate the GitHub CLI (`gh`) first. From the project root:

```bash
git init -b main
git add .gitignore README.md docker-compose.yml pom.xml src demo-client demo-client-2
git status --short
git diff --cached --name-only
git commit -m "Initial SSO demo"
gh repo create sso-server --private --source=. --remote=origin --push
```

Review the staged file list before committing. `keys/` and Maven `target/`
directories are excluded by `.gitignore`. The repository command creates a
private repository; use `--public` instead of `--private` only if you intend
to publish the demo code and its clearly non-production sample credentials.
