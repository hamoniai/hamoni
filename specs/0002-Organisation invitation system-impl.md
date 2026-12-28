# Implementation approach — Organisation invitation system

| Field | Value |
| --- | --- |
| Feature | `0002` — Organisation invitation system |
| Spec | `specs/0002-Organisation invitation system-spec.md` |
| Approach | `specs/0002-Organisation invitation system-impl.md` |
| Baseline | `e2b7985` (2026-12-09) |
| Screens | none — backend only |
| State | Draft |
| Updated | 2026-12-09 12:17 |
| Author | Plan lead (acting technical planner) |

> Written by the plan lead in the technical-planner role: the plan-team subagents
> could not be spawned in this session (subagent depth limit). The spec is
> authoritative; this plan adds no requirement and removes none. Where the spec
> delegates a detail, the choice is recorded in §1. The spec is **In review**, so
> this approach is **Draft** and does not start the build.

## 1 · Approach summary

One new organisation-schema entity (`Invitation`), one new organisation setting
key, one new service (`InvitationService`) with a token bean (`InvitationCode`) and
a dedicated signing keyset, one new security seam
(`SecurityHelpers.acceptInvite`), one thin group A resource, the bootstrap wiring
that turns `ownerInvitees` into pending owner invitations, and one scheduled expiry
sweep.

The **row is the authority**; the code is a capability. Acceptance verifies the
code fully (no query), resolves the organisation from the verified `iss`, loads the
row by `jti` in that organisation's tenant, applies the live email-match setting,
and performs one conditional `PENDING → ACCEPTED` update in the same transaction as
the `UserProfile` creation/activation, the individual role grant and the
organisation `updated` advance, then adds the `AuthenticationProfile` organisation
pointer. The code never reaches the database, a log or a response.

**Phases**, each closed by a gate (§8):

1. **Data model, setting and repository** — `Invitation`, `InvitationState`, the
   setting key, the migration, the conditional transitions and the idempotent
   pointer insert. No behaviour yet.
2. **Code** — the signing config/keyset, `InvitationCode` sign/verify/peek, with
   unit tests that pin the claim set, algorithm, audience, type, version, expiry
   and key selection.
3. **Service lifecycle** — issue, revoke, resend/supersede, expire, accept, with
   repository and service integration tests.
4. **Security seam and resource** — `SecurityHelpers.acceptInvite`, the tenant
   context helper, `createOrganisation(organisation, ownerInvitees)` and the group
   A resource. This phase needs the explicit `Security.kt` approval (§8, Gate 0).
5. **Bootstrap wiring** — the initialiser passes `ownerInvitees`; the initialiser
   tests assert the invitations.
6. **Expiry job** — the scheduled trigger and its tenant enumeration.
7. **Audit and cache hooks** — gated on the audit framework and the authorisation
   cache existing (§2.9, §2.10).
8. **Governing documents** — the text in §11 applied with the build.

**Decisions this plan makes where the spec delegates.**

- **JOSE library: jose4j**, which is already on the runtime classpath through
  `quarkus-oidc`. It is declared directly (`implementation("org.bitbucket.b_c:jose4j")`,
  BOM-managed, no version literal) and this is subject to ADR-0002 leadership
  approval; no new artefact is added to the deployment. (§2.3, §2.12)
- **Algorithm: ES256 (P-256).** One active signing key and a map of verification
  public keys by `kid`; the active `kid` must be in the map.
- **Clock skew: 60 seconds** on the code's `exp`.
- **The generic invalid outcome is `400` problem-details** with one problem type
  and one message, raised through the existing `InvalidParameterException` mapping
  (field `code`). It is identical for every unacceptable cause.
- **Response type: the existing `OrganisationHeader`** (`id`, `name`), so one type
  represents the organisation header (ADR-0059).
- **Email claim source: the injected ID token** (`@IdToken`), the same source the
  claim sync uses. The identity UUID comes from the current security identity.
  Neither is a method argument. (§2.5)
- **Dev/test keys:** an ephemeral P-256 keypair generated in the JVM when no key is
  configured under the `dev`/`test` profiles, with a warning and no key material in
  the tree; a non-dev profile fails fast when the key is absent. Tests supply a
  generated key through the existing test `ConfigSource`. (§2.3, §2.11)
- **Bootstrap dedupes** normalised addresses within a list; a resend supersedes.
- **The expiry cron default is hourly** (`0 0 * * * ?`) as a provisional plan
  choice; ownership/schedule remains Q9.
- **The sweep enumerates organisation schemas from `INFORMATION_SCHEMA`**, as the
  existing schema-existence check and test resource do, and runs the sweep in each
  tenant. This is the only mechanism available (there is no organisation
  registry) and is provisional under Q9. (§2.7)

## 2 · Backend changes

All code is in `control-room/control-room` unless stated. No `common/` change and
no `extension/` change. The feature depends on feature 0001's `UserProfile`,
`OrganisationRole`, `RoleConverter`, the `Organisation` role queries and mutations,
`Organisation.touch` and `ClockProducer` (§8).

### 2.1 Data model — `data/Invitation.kt` (new)

**`Invitation`** — `@Entity`, `@Table(name = "invitation", comment = …,
indexes = [Index(name = "idx_invitation_state_expires", columnList = "state, expires_at"),
Index(name = "idx_invitation_email_state", columnList = "email, state")])`,
`@PermissionScope(Organisation::class)`, extends `KeyedEntity` (the identifier is
assigned before insert because it is the token `jti`; `created`/`updated`/
`record_version` come from it).

| Property | Column | Mapping |
| --- | --- | --- |
| `email: String` | `email` | not null, not updatable; already normalised |
| `role: Role` | `role` | not null, not updatable; `@Convert(RoleConverter::class)` (0001) |
| `state: InvitationState` | `state` | not null; `@Convert(InvitationStateConverter::class)` |
| `expiresAt: Instant` | `expires_at` | not null, not updatable |
| `issuedAt: Instant` | `issued_at` | not null, not updatable |
| `issuedBy: UUID?` | `issued_by` | nullable, not updatable; identity UUID, null for bootstrap; no FK |
| `acceptedBy: UUID?` | `accepted_by` | nullable; identity UUID by value |
| `acceptedAt: Instant?` | `accepted_at` | nullable |
| `revokedAt: Instant?` | `revoked_at` | nullable |

- **The entity is deliberately not `@Serializable`.** It never crosses the
  interface, has no projection and must never be exposed (F25). The deviation from
  "an entity is serialisable" is documented at the declaration with its reason
  (CODING-STANDARDS §5).
- `equals`/`hashCode` use the technical identifier (`id`).
- **`InvitationState`** — `@Serializable` enum with `@SerialName` codes `pending`,
  `accepted`, `revoked`, `expired`; `InvitationStateConverter`
  (`AttributeConverter<InvitationState, String>`) stores the code, and
  `InvitationStateCode` derives the code from the generated serialisation
  descriptor so it cannot drift (the 0001 `RoleCode` pattern).
- **Invitation repository** — `internal interface Repo :
  RecordRepository.Reactive.CustomId<Invitation, UUID>`:
  - `findById(id): Uni<Invitation?>` (through the repository's session);
  - `findPendingByEmail(email): Uni<List<Invitation>>` (resend/supersede);
  - `accept(id, acceptedBy, now): Uni<Int>` — executes the `Invitation.accept`
    named bulk update and returns the affected row count;
  - `revoke(id, now): Uni<Int>` — the `Invitation.revoke` update;
  - `expirePending(now): Uni<Int>` — the `Invitation.expire` update;
  - `insertOrganisationPointer(authenticationProfileId, organisationId): Uni<Int>`
    — the idempotent cross-schema native insert (§2.1.1);
  - `companion object { fun registerQueries(sessionFactory: Mutiny.SessionFactory): Uni<Unit> }`
    builds the pointer SQL once with the dialect's quoting (the
    `Organisation.Repo.registerQueries` pattern).
- **JPA `@NamedQuery`s** on the entity (registered at boot; no generated
  repository query with a custom type):

  ```
  Invitation.accept:
    UPDATE Invitation i
       SET i.state = :accepted, i.acceptedBy = :acceptedBy,
           i.acceptedAt = :now, i.updated = :now
     WHERE i.id = :id AND i.state = :pending AND i.expiresAt > :now
  Invitation.revoke:
    UPDATE Invitation i
       SET i.state = :revoked, i.revokedAt = :now, i.updated = :now
     WHERE i.id = :id AND i.state = :pending
  Invitation.expire:
    UPDATE Invitation i
       SET i.state = :expired, i.updated = :now
     WHERE i.state = :pending AND i.expiresAt <= :now
  Invitation.findPendingByEmail:
    SELECT i FROM Invitation i WHERE i.email = :email AND i.state = :state
  ```

  The conditional update is the **only** acceptance guard: no read-modify-write of
  `state`. A zero count is re-read to tell a same-identity retry from a loss.

#### 2.1.1 The organisation pointer insert

The `AuthenticationProfile.organisations` table (`authnprofile_organisations`) has
only `authnprofile_id` and `id`; there is no timestamp and no unique constraint.
Add one idempotent native insert, schema-qualified with the platform schema and
built once at startup:

```
INSERT INTO "platform"."authnprofile_organisations" ("authnprofile_id", "id")
SELECT :profileId, :organisationId
WHERE NOT EXISTS (
    SELECT 1 FROM "platform"."authnprofile_organisations"
    WHERE "authnprofile_id" = :profileId AND "id" = :organisationId
)
```

It runs in the acceptance transaction, in the same session as the organisation
writes. The persistence unit spans both schemas (ADR-0066) and platform tables are
addressed with an explicit qualifier, so this is the intended reach. **Before the
final shape is fixed, run the spike in Phase 1 of §8** to confirm that a
tenant-bound Hibernate Reactive transaction can execute this insert into the
platform schema. If it cannot, the pointer write moves to a second idempotent
transaction after the organisation transaction commits; the invitation row remains
the authoritative guard and the `UserProfile` remains the authority for access
(spec §12).

### 2.2 Setting key — `data/Organisation.kt`

- Add `data object EnforceInviteAndOidcEmailMatch :
  OrganisationSettingKey<Boolean>("enforceInviteAndOidcEmailMatch", true)` with
  `decode` = `toBooleanStrict()` and `encode` = `toString()`.
- Add it to `OrganisationSettingKey.fromCode`.
- Add `"enforceInviteAndOidcEmailMatch"` to the `@Schema(enumeration = […])` on
  `OrganisationSetting.key`.
- No migration: settings are rows and absence means the default.

### 2.3 Code — `Invitations.kt` (new, root) and `service/Invitations.kt` (new)

**Root `Invitations.kt`** — project-wide declarations:

- `INVITE_AUDIENCE = "hamoni:invite"`, `INVITE_TYPE = "hamoni-invite+jwt"`,
  `INVITE_VERSION = 1`, `INVITE_TTL = Duration.ofHours(24)`, claim name constants.
- `@ConfigMapping(prefix = "hamoni.invitations.signing") interface
  InvitationSigningConfig { fun activeKid(): Optional<String>; fun
  activePrivateKey(): Optional<String>; fun verificationKeys(): Map<String,
  String> }` — PEM/PKCS#8 private key (escaped newlines normalised) and PEM/X.509
  public keys by `kid`. The values are optional in configuration so that the
  dev/test fallback can supply an ephemeral key; a non-dev profile fails fast when
  they are absent or invalid. Runtime configuration, supplied by the secret store
  in deployment.

**`InviteKeyset`** (internal, built in the `InvitationCode` constructor):

- parses the active private key with `KeyFactory.getInstance("EC")`;
- parses every verification public key;
- requires a non-blank `activeKid`, at least one verification key, and the active
  `kid` present in the map; otherwise **fails fast** at startup. Under `dev`/`test`
  only, when the configuration is absent, generate an ephemeral P-256 keypair with
  `kid = "dev"` and log a warning (never the key); no other profile gets a default;
- exposes the private key and `kid` for signing, and `verificationKey(kid)` for
  verification (unknown `kid` → the generic invalid outcome).

**`InvitationCode`** (`@ApplicationScoped`, injects the config and the `Clock`):

```kotlin
fun sign(organisationId: UUID, invitationId: UUID, issuedAt: Instant, expiresAt: Instant): String
fun verify(code: String): VerifiedInvitationCode
fun peekOrganisationId(code: String): UUID?
```

`VerifiedInvitationCode(organisationId: UUID, invitationId: UUID, expiresAt: Instant)`.

- **Sign** with jose4j's `JsonWebSignature`: `alg = ES256`, `kid`, header
  `typ = hamoni-invite+jwt`; claims `iss` = organisation UUID,
  `jti` = invitation UUID, `aud = hamoni:invite`, `iat`, `exp`, `ver = 1`.
  **No email and no role.**
- **Verify** with `JwtConsumerBuilder`:
  - `setVerificationKeyResolver` selects the key by `kid`;
  - `setJwsAlgorithmConstraints` permits **only ES256**, so `alg:none` and any
    substitution fail;
  - `setExpectedAudience(true)` with `hamoni:invite`; `setRequireExpirationTime`;
    `setRequireIssuedAt`; `setAllowedClockSkewInSeconds(60)`;
  - after processing, check the JWS header `typ` equals `hamoni-invite+jwt`
    explicitly, and check `ver == 1`;
  - parse `iss` and `jti` as UUIDs;
  - any exception becomes the **one** generic invalid outcome
    (`InvalidParameterException("code", "the invitation code is not valid")`). The
    code is never put in the exception message.
- **Peek** (pre-authentication routing only): split the compact form, base64url
  decode the payload, read `iss`, parse a UUID or return null. It does **not**
  verify and is documented as untrusted; there is no endpoint for it in this
  feature.
- Verification is CPU work and performs no database access.

### 2.4 Service — `service/Invitations.kt` (new)

`InvitationService` (`@ApplicationScoped`, injected constructor `internal`), with
the 0001 `UserProfile.Repo`, the `Organisation.Repo` role queries/mutations,
`Organisation.touch`, `Clock`, the invitation repository, the organisation
repository, `InvitationCode`, and the audit framework (blocked, §2.9).

- `internal data class IssuedInvitation(val id: UUID, val email: String, val code:
  String, val expiresAt: Instant)`.
- `internal fun matchesInvitedEmail(invitedEmail: String, claimEmail: String?):
  Boolean` — the pure email-match policy (`trim().lowercase(Locale.ROOT)` on both,
  no `+`-tag or alias handling, a null/blank claim fails). Kept as one function so
  the policy has one test seam.
- **`issueOwnerInvitations(organisationId, emails: List<String>, now): Uni<List<IssuedInvitation>>`**
  — validate with `isValidEmail`, normalise (`trim().lowercase(Locale.ROOT)`),
  distinct, then issue each in one transaction. Bootstrap passes
  `ORG_ORGANISATION_OWNER`.
- **`issue(organisationId, email, role, issuedBy, now)`** — reject any role other
  than `ORG_ORGANISATION_OWNER` and every `PFM_*` (A2), assign the id, insert
  `PENDING` with the 24-hour expiry, sign and return the code **after** the row
  values are fixed, all inside the transaction. The code is not stored.
- **`accept(code, identityId, emailClaim, now): Uni<OrganisationHeader>`** — see
  §2.4.1.
- **`revoke(organisationId, invitationId, now): Uni<Unit>`** — the conditional
  `revoke`; zero rows is an idempotent no-op; audit.
- **`resend(organisationId, invitationId, now): Uni<IssuedInvitation>`** — one
  transaction: load the row, require `PENDING`, revoke it, insert a new row with
  the same email/role and a new id/expiry, sign the new code; audit.
- **`expirePending(now): Uni<Int>`** — the bulk `Invitation.expire`.
- The service is **internal**: no resource exposes issue, revoke, resend or list.
  `revoke` and `resend` have no HTTP caller in this feature (like 0001's owner
  management); they are internal operations exercised by tests and available to a
  later management surface. **Reusing 0001's role-row query and native insert
  extends their caller set**: the feature 0001 rewrite must record that the
  role-row mutation is also called by invitation acceptance. Acceptance validates
  the role before it writes, so no `PFM_*` role and no `TEAM` holder can be
  created here. The class KDoc records that accept is a bounded privileged
  operation reached only through `SecurityHelpers.acceptInvite` and that it
  deliberately does not call `PlatformAuthoriser` (CODING-STANDARDS §5).

#### 2.4.1 `accept` in order

All in one `SessionOperations.withStatelessTransaction`, in the organisation
tenant established by the seam:

1. Load the row by `code.invitationId`. Absent → generic invalid.
2. If `state == ACCEPTED && acceptedBy == identityId` → return
   `OrganisationHeader(organisationId, organisationName)`; **no writes** (the
   idempotent retry).
3. Require `state == PENDING` and `expiresAt > now`; otherwise generic invalid.
4. Read `enforceInviteAndOidcEmailMatch` **live and ungated** through the
   organisation repository's `getSetting` (recover the absent value to the key
   default). If on: require `matchesInvitedEmail(row.email, claim)`, otherwise
   generic invalid. If off: proceed and audit the divergence when the claim differs
   (including absent).
5. Run `invitationRepository.accept(id, identityId, now)`; on `0`, re-read: if
   `ACCEPTED` by this identity return the idempotent success; otherwise generic
   invalid (the transaction rolls back).
6. `UserProfile`: load by identity; absent → insert `enabled = true`; present and
   enabled → no write; present and disabled → generic invalid (A1).
7. Role grant: read the holder's individual roles with the 0001
   `Organisation.findRolesByHolder`; if the role is absent, insert one individual
   row with the 0001 native `insertOrganisationRoleSql` helper (it is idempotent by
   the pre-check; a duplicate would otherwise be rejected by the unique
   constraint). Always `Organisation.touch(now)` so the organisation's cache key
   advances (0001 §6.2.2).
8. Pointer: `insertOrganisationPointer(identityId, organisationId)` (idempotent;
   the authentication-profile identifier is the identity UUID).
9. Load the `Organisation` row for its name (absent → generic invalid); audit the
   acceptance (and any email divergence); return `OrganisationHeader(id, name)`.

No step writes anything outside the accepting identity's own profile/role, the
invitation row, its own pointer and the organisation's `updated`.

### 2.5 Security seam — `Security.kt` (edit; explicit approval required)

- Inject `InvitationService`, `InvitationCode` and `Clock`.
- **`internal fun acceptInvite(jws: String): Uni<OrganisationHeader>`**
  1. `Uni.createFrom().item { invitationCode.verify(jws) }` — the full verification
     completes **before** any query and before the identity is resolved.
  2. `currentIdentityAssociation.deferredIdentity` → `ID_ATTRIBUTE_ID` as the
     identity UUID (absent → generic invalid) and the email claim read from the
     injected ID token, wrapped so a missing ID token yields a null claim rather
     than a server error (`runCatching { idToken.claim<String>(Claims.email) }
     .getOrNull()`). The null claim is then handled by the email policy.
  3. `executeForOrganisation(verified.organisationId.toString()) {
     invitationService.accept(verified, identityId, emailClaim, Instant.now(clock)) }`.
- **`private fun <T> executeForOrganisation(organisationId: String, supplier:
  Supplier<Uni<T>>): Uni<T>`** — mirrors
  `executePrivilegedRequestForOrganisation`'s context handling (activate a request
  context, set `organisationTenantResolverProducer.tenantFallback`, terminate and
  restore in `eventually`) but **does not** mint a system identity and does not set
  the identity: the invitation service reads no `SecurityIdentity` and calls no
  authoriser.
- **`createOrganisation(organisation, ownerInvitees: List<String>? = null)`** — in
  the existing privileged provisioning request, after `organisationService.create`,
  call `invitationService.issueOwnerInvitations(organisation.id!!, ownerInvitees.orEmpty(), now)`
  and discard the returned codes (no delivery).
- **`databaseWarmup()`** — also call `Invitation.Repo.registerQueries(sessionFactory)`.
- **`internal fun sweepExpiredInvitations(now: Instant): Uni<Unit>`** — in a
  platform-tenant context, select the organisation identifiers from
  `INFORMATION_SCHEMA` (the query the test resource already uses), then for each
  identifier run `executeForOrganisation(id) { invitationService.expirePending(now) }`
  sequentially, recovering per organisation with a WARN and continuing.
- No other behaviour changes. `Security.kt` edits need explicit approval at
  implementation time (spec §13).

### 2.6 Resource — `resource/Invitations.kt` (new)

```kotlin
@Authenticated
@Extension(name = "x-smallrye-profile-pfm", value = "")
@Path("/auth/invitations")
class InvitationResource @Inject internal constructor(private val securityHelpers: SecurityHelpers) {
    @POST
    @Path("/accept")
    @Consumes(APPLICATION_JSON_UTF8)
    @Produces(APPLICATION_JSON_UTF8)
    fun acceptInvitation(@Valid request: InvitationAcceptRequest): Uni<RestResponse<OrganisationHeader>> =
        securityHelpers.acceptInvite(request.code).onItem().transform { RestResponse.ok(it) }
}
```

- `InvitationAcceptRequest` (`@Serializable`) in `data/Invitation.kt`:
  `@field:NotBlank @field:Size(max = 4096) val code: String`, with `@Schema`.
- No organisation header is read; if one is sent it is ignored (the tenant resolver
  puts `/api/auth/*` on the platform schema before the seam switches tenant).
- The resource is thin: validate, delegate, respond.

### 2.7 Expiry job — `service/Invitations.kt`

```kotlin
@ApplicationScoped
internal class InvitationExpiryJob @Inject constructor(
    private val securityHelpers: SecurityHelpers,
    private val clock: Clock,
) {
    @Scheduled(cron = "{hamoni.invitations.expiry.cron}")
    fun sweep(): Uni<Unit> = securityHelpers.sweepExpiredInvitations(Instant.now(clock))
}
```

- `application.properties`: `hamoni.invitations.expiry.cron=0 0 * * * ?` (provisional,
  Q9) and `%test.quarkus.scheduler.enabled=false` so tests drive the sweep
  explicitly.
- The job never runs on a request path; `expirePending` is idempotent.
- `quarkus-scheduler` is already a dependency.

### 2.8 Bootstrap wiring — `initialisers/Organisation.kt`

- `securityHelpers.createOrganisation(it.organisation, it.ownerInvitees)`.
- No schema change: `ownerInvitees` is already exported and already used by the
  dev/test documents.
- The initialiser test's `resetData` must also delete the new `invitation` table.

### 2.9 Audit (blocked)

`issue`, `accept` and `revoke` must record, through the Hamoni audit framework:
actor identity (null for bootstrap), action (`INVITATION_ISSUED`,
`INVITATION_ACCEPTED`, `INVITATION_REVOKED`), organisation, invitation identifier,
and — for acceptance — the invited and accepted emails when they diverge. **Do not
add a custom audit handler and do not log these by hand.** The framework does not
exist in this codebase; wire these calls when it does (§8 gate). If the user
accepts skipping audit for now, that is a new accepted exception and must be
recorded; it is not taken here.

### 2.10 Authorisation cache (nothing yet)

No cache exists. When the 0001 cache lands, acceptance must invalidate the
accepting identity's entry and the pointer change must be reflected; issue/revoke
invalidate when the identity is already known. No speculative hook is added now.

### 2.11 Test support

- `Base.kt`: keep 0001's `TestSecurityRoles(id = …)`; add a small helper that
  installs a mock `@IdToken JsonWebToken` (`QuarkusMock.installMockForType(mock,
  JsonWebToken::class.java, IdToken.Literal.INSTANCE)`) whose `claim<String>(
  Claims.email)` returns the test email. No production change is needed for the
  email.
- `DefaultOrganisationConfigSource` gains a generated P-256 keypair (created once
  in the JVM) under `hamoni.invitations.signing.*` with `kid = "test"`; no key is
  committed.
- `resetData()` deletes the `organisation` schema's `invitation`,
  `organisation_role` and `user_profile` rows as 0001 adds those tables.
- A fixed `Clock` replaces the producer where a timestamp is asserted.

### 2.12 Dependency

- `control-room/control-room/build.gradle.kts`: `implementation("org.bitbucket.b_c:jose4j")`
  (BOM-managed; no version literal).
- ADR-0002 leadership approval is required for the new direct dependency; the
  artefact is already present transitively.

## 3 · Screens

None. The spec records **none — backend only** and no screen design was required
or produced.

| Screen | File | What to implement |
| --- | --- | --- |
| none | — | — |

## 4 · Frontend changes

**None.** No component, service, route or state change. The Angular invitation
landing screen, URL capture/replace, the "enter invite code" field, the neutral
error surface and the advanced-mode setting control are a **dependent future
feature**: it needs this acceptance operation and its own screen designs, neither
of which exists. It is not designed, planned or touched here.

## 5 · Data model and migrations

One new table, in the **organisation schema** (tenant-qualified; no explicit
schema). No global-schema change and no change to `organisation_setting` (settings
are rows).

### 5.1 `invitation` (new)

| Column | Type | Notes |
| --- | --- | --- |
| `id` | UUID, primary key | assigned before insert; the token `jti`; not updatable |
| `email` | string, not null | normalised; not updatable |
| `role` | string, not null | the 0001 `Role` stable code; not updatable |
| `state` | string, not null | `pending`, `accepted`, `revoked`, `expired` |
| `expires_at` | timestamp (UTC), not null | not updatable |
| `issued_at` | timestamp (UTC), not null | not updatable |
| `issued_by` | UUID, nullable | identity UUID by value; null for bootstrap; no FK |
| `accepted_by` | UUID, nullable | identity UUID by value; no FK |
| `accepted_at` | timestamp (UTC), nullable | |
| `revoked_at` | timestamp (UTC), nullable | |
| `created`, `updated` | timestamp (UTC), not null | from `KeyedEntity` |
| `record_version` | bigint, not null | from `KeyedEntity` |

Indexes: `idx_invitation_state_expires (state, expires_at)` for the sweep;
`idx_invitation_email_state (email, state)` for supersede. No unique constraint on
`email` (history and supersede); no foreign key (ADR-0052, ADR-0066).

### 5.2 Migration rules

- Generated from the JPA model by `./gradlew :control-room:control-room:sqlSchemaExport`
  for **both** variants; inspect `build/generated/schema/{h2,mariadb}/organisation`.
  There is no global migration (ADR-0067).
- Forward-only and additive (ADR-0035, ADR-0058): one table and two indexes; no
  destructive change; an applied migration is never edited. The application version
  moves forward so the generated migration is distinguishable.
- The release pipeline copies the generated SQL into
  `src/main/resources/db/migration/organisation/`.

## 6 · API changes

One new operation:

| Method | Path | Body | Success | Failure |
| --- | --- | --- | --- | --- |
| `POST` | `/api/auth/invitations/accept` | `{"code":"<compact JWS>"}` | `200` `OrganisationHeader` `{id,name}` | `400` problem-details, one generic invalid outcome |

- Group A, authenticated, no `X-Organisation-Id`; a supplied header is ignored.
- Blank code → boundary validation problem (a field error); unacceptable code →
  the same `400` generic problem for expired/revoked/unknown/unverifiable/
  mismatched/wrong-organisation.
- The code is never echoed and never appears in a problem body or log.
- `Referrer-Policy: no-referrer` is part of the proposed API text (§11) and remains
  under Q7.
- No other resource, path, method, payload or error type is added. No issue,
  revoke, resend, list, get or decline operation.

## 7 · Tests to implement

Conventions: `CODING-STANDARDS.md` §16 — `@QuarkusTest` with `@RunOnVertxContext`/
`UniAsserter` and AssertJ; plain JUnit where no Quarkus runtime is needed;
`@TestSecurity` always and `@TestSecurityRoles` for a Hamoni identity;
`@DisplayName("<method>/<state or condition>: <objective>")`; Given/When/Then with
blank lines; RestAssured only for the endpoint; an injected fixed clock; no sleeps.
Test keys are ephemeral (§2.11). Test files are named after their source file
(§16.2): `data/InvitationTest.kt`, `service/InvitationsTest.kt`,
`resource/InvitationsTest.kt`, and the existing initialiser tests; each holds one
test class per class under test.

### 7.1 Unit (plain JUnit)

| Class | Covers |
| --- | --- |
| `InvitationCodeTest` | header `typ`, `alg` pinned to ES256, `kid`; the exact claim set and that **no email or role** is present; `iss`/`jti` are the organisation/invitation UUIDs; `iat`/`exp` from the injected clock and a 24-hour TTL; `ver`; verify succeeds; `alg:none`, wrong `aud`, wrong `typ`, unknown `kid`, unsupported `ver`, tampered signature, malformed token, expired `exp` and skew failure all yield the one generic outcome; `peekOrganisationId` decodes an unverified `iss` and returns null on malformed input |
| `InvitationTest` | state codes/converter/serializer round-trip; equality by identifier |
| `OrganisationSettingKeyTest` | the new key's code, default, `fromCode`, encode/decode |
| `InvitationEmailPolicyTest` | trim and case-fold match; `+` is not stripped; missing claim; setting on/off (policy as a pure function) |

### 7.2 Repository / integration (`@QuarkusTest` + `WithDatabaseProfile`)

| Class | Covers |
| --- | --- |
| `InvitationRepositoryTest` | insert and load by id; conditional `accept` updates only a pending, unexpired row and returns 1, then 0; `revoke` idempotence; `expirePending` idempotence and the expiry boundary; `findPendingByEmail`; tenant isolation (a row in organisation A is invisible from B); the idempotent pointer insert (one row after two calls) |
| `InvitationServiceTest` | issue: one `PENDING` owner row, `issued_by` null, 24-hour expiry, normalised/deduped addresses, code verifies, no profile/role; role rejection (`PFM_*`, non-owner); accept happy path (row, profile, role, `updated`, pointer, response); idempotent same-identity retry (no second write, timestamps unchanged); email mismatch/missing claim with the setting on; setting off with divergence; expired/revoked/unknown codes; disabled profile and disabled organisation (A1); concurrent accepts (one success, one generic invalid, one row); revoke and resend/supersede; resend leaves the old code dead |
| `InvitationBootstrapTest` (or extend `OrganisationInitialiserTest`) | a bootstrap document with `ownerInvitees` creates the pending owner invitations; no invitees creates none; an invalid address is rejected by the document validation |
| `InvitationExpirySweepTest` | the sweep marks stale rows across two organisation tenants, leaves fresh rows, and is idempotent |

### 7.3 Endpoint (RestAssured)

| Class | Covers |
| --- | --- |
| `InvitationResourceTest` | authenticated accept returns `200` with `id` and `name`; unauthenticated returns `401`; no organisation header needed and a supplied header is ignored; blank code is a validation problem; every invalid cause returns the same `400` problem type/message/body; the response and problem bodies never contain the code or the invitation id |

### 7.4 Mapping to the spec's negative cases

Every §11.2 bullet maps to `InvitationCodeTest` (token failures),
`InvitationServiceTest` (state, policy, concurrency, assumption A1),
`InvitationRepositoryTest` (isolation, pointer, transitions),
`InvitationResourceTest` (auth, header, neutral outcome) and
`InvitationBootstrapTest` (bootstrap). No test asserts a log line's absence by
reading logs; the code is never passed to a logger, which is a review check.

## 8 · Sequencing

**Gate 0 — prerequisites (blocking).**

1. Feature 0001 is built: `UserProfile`, `OrganisationRole`, the role
   converter, the `Organisation` role queries and mutations, `Organisation.touch`,
   `ClockProducer`, and the authoriser facts.
2. The audit framework exists (ADR-0026), or the user records an accepted
   exception to defer auditing.
3. The invite keyset can be supplied by configuration/secret store.
4. ADR-0002 approval for the direct `jose4j` dependency.
5. Explicit approval to edit `Security.kt`.

**Phase 1 — data model.** The first phase of §1; run the cross-schema pointer spike
against both H2 and MariaDB before fixing §2.1.1, and record the outcome.

**Phase 2 — code.** §2.3 with `InvitationCodeTest`.

**Phase 3 — service.** §2.4 with the repository and service integration tests.

**Phase 4 — seam and resource.** §2.5–§2.6 with `InvitationResourceTest`; this is
the phase that changes `Security.kt`.

**Phase 5 — bootstrap.** §2.8 with the initialiser tests.

**Phase 6 — expiry job.** §2.7 with the sweep test; Q9 may defer the trigger while
keeping the sweep service.

**Phase 7 — audit/cache.** §2.9–§2.10 wired when their prerequisites exist.

**Phase 8 — documents.** §11 applied with the build, and the `API-AND-DATABASE`
proposals applied by the build lead.

**Then** the dependent frontend feature gets its own spec and screens.

## 9 · Risks and uncertainties

- **Cross-schema pointer write (highest).** Confirm by spike in Phase 1; the
  fallback is a second idempotent transaction, which does not weaken the
  single-use guard.
- **Feature 0001 absence (highest).** Nothing in Phase 3–5 compiles or runs to the
  spec without it. The plan assumes 0001's intended APIs named here.
- **Audit framework absence (highest).** The spec's F19 cannot be met; the build is
  gated.
- **Keyset provisioning.** The config mechanism is planned; where the keys come
  from is Q2. Production fails fast without a key.
- **Expiry job tenancy.** The `INFORMATION_SCHEMA` enumeration is provisional and
  Q9 governs it; an alternative is to defer the trigger and keep the sweep
  operation.
- **Partial bootstrap.** A failure after the organisation is created leaves it
  `ACTIVE` without invitations and is not retried; Q5 covers the repair/break-glass
  path.
- **Pointer duplicates.** Benign; no unique constraint is added (F26).
- **The generic outcome's status.** `400` is a plan choice; it must stay identical
  for every cause.
- **`@Scheduled` returning `Uni`.** Confirm on the pinned Quarkus version; if
  unsupported, adapt without changing behaviour.
- **jose4j API detail.** The `typ` header is checked explicitly after processing,
  not relied on from a builder option; confirm `IdToken.Literal` for the test mock
  on the pinned Quarkus version.
- **A bearer caller without an ID token.** The email claim read is wrapped so a
  missing ID token is a null claim (the generic invalid outcome when enforcement is
  on; a divergence when off), not a server error. The acceptance operation is
  intended for a signed-in person; machine callers have no reason to accept.

## 10 · Open questions

All spec §12.1 questions (Q1–Q11) remain open. Gate 0 and Phase 2 or later must not
start until Q2 (keys) and the audit decision are settled; Phase 6 must not start
until Q9 (sweep tenancy/schedule) is settled. Q1, Q3–Q8, Q10 and Q11 do not block
the backend phases but shape the deployment and the dependent UI feature. Q4
determines whether assumption A1 stands.

## 11 · Governing-document changes to apply with the build

The design never edits these documents; the build applies the text below with the
feature. House ADR format is used.

### 11.1 `ARCHITECTURE-DECISIONS.md` — new records

#### ADR-0069 — An invitation is an organisation-scoped pending record; its code is a bearer capability

**Status:** Proposed (becomes Accepted when feature 0002 is approved).

**Decision.** An invitation is a row in the inviting **organisation's schema**:
identifier, email, the role to grant, state (`PENDING`, `ACCEPTED`, `REVOKED`,
`EXPIRED`), expiry, issued/revoked/accepted times and the issuing and accepting
identity identifiers held **by value** (null for bootstrap issue). There is no
global invitation table and no cross-schema foreign key (ADR-0052, ADR-0066). The
row is authoritative for lifecycle and role; the code is not.

An invitation **MUST NOT** create an `AuthenticationProfile`, a `UserProfile` or a
role row at issue time. Acceptance is one atomic conditional
`PENDING → ACCEPTED` transition guarded by the identifier, the state and the
expiry, in the same transaction as the `UserProfile` creation/activation and the
role grant. A concurrent second redemption fails safely; a retry by the same
accepted identity is an idempotent no-op success. Resend creates a new
invitation and revokes the previous pending one; revoke sets `REVOKED`; expiry is
enforced from the row at acceptance and swept by a job, never on a request path.
Issue, accept and revoke are audited through the audit framework (ADR-0026); the
row is state, not audit.

Platform `PFM_*` roles are never grantable. The organisation setting
`enforceInviteAndOidcEmailMatch` (default on) requires the authenticated principal's
email claim to equal the invitation email after trimming and case-folding — no
`+`-tag or alias normalisation — and a mismatch or missing claim is the generic
invalid outcome; with the setting off the code is a pure bearer capability and the
divergence is audited.

This record **supersedes the mechanism of ADR-0043** (a profile created at invite
time) and **preserves its rule**: access requires an enabled provider and a
profile, and revocation is organisational. It refines ADR-0046 (the invitation is
against an organisation and is two-way) and ADR-0054 (acceptance invalidates the
identity's authorisation entry and adds the organisation pointer).

**Reason.** The placeholder profile cannot be implemented: there is no identity
before the person signs in, and a fake identity would be a principal that must be
protected and cleaned up. A pending record gives revocation before the account
exists without a fake identity, and adds single-use, resend, revoke, expiry and
audit. Keeping the role in the row keeps authorisation state out of a copyable
token (ADR-0047, ADR-0051, ADR-0064) and lets a grant be revoked or changed without
reissuing a code. The row being authoritative is what makes a dedicated code
keyset safe (ADR-0070).

**Consequences.** Issuance is bootstrap-only in this feature; there is no general
invite-and-grant API. The row is never exposed to a client. Acceptance is a
bounded privileged write (ADR-0071). The email is a matching policy, not proof of
identity. An organisation that loses its last usable owner has no repair path in
this feature (break-glass is open).

#### ADR-0070 — The invitation code is a minimal-claim token signed with a dedicated platform keyset

**Status:** Proposed (becomes Accepted when feature 0002 is approved).

**Decision.** The invitation code is a compact JWS whose header carries
`typ = hamoni-invite+jwt` and whose claims are exactly `iss` (organisation UUID),
`jti` (invitation identifier), `aud = hamoni:invite`, `iat`, `exp` (24 hours) and
`ver`. It carries **no role and no email**. It is signed with a **dedicated
platform invite keyset**: asymmetric, `kid`-addressed, with verification public
keys overlapping the active key for at least the code's lifetime. It never uses the
OIDC provider keys (ADR-0055) or the session-encryption key (ADR-0047); rotating it
must not invalidate sessions and rotating the session key must not invalidate live
invitations. The private key comes from configuration or a secret store and is
identical across instances (CODING-STANDARDS §4).

Verification pins the algorithm and rejects `alg: none`, requires the exact `aud`
and `typ`, a supported `ver`, a resolvable `kid`, an unexpired `exp` with a bounded
clock skew, and an `iss` that addresses the invitation row's organisation. Before
authentication the code may be **decoded only** to choose the organisation's login
page (the ADR-0055 "read the issuer without trusting it" pattern); the organisation
is never named pre-authentication (ADR-0045), and full verification happens on
redemption after authentication (ADR-0046). Every unacceptable code — expired,
revoked, unknown, unverifiable, or mismatched — yields one generic invalid outcome.

The code is a **bearer capability, never a credential**: it is never accepted by
the OIDC or session layer, never identifies a principal, is never placed in a
credential, is stored on no row, and is never logged or carried in a URL after
capture.

This record refines ADR-0047 and ADR-0055.

**Reason.** Minimal claims keep the email and the role out of a value that is
copyable, pasted into a URL and written to logs. A dedicated asymmetric keyset lets
verifiers hold only public keys and decouples code rotation from sessions and from
OIDC provider key rotation. Strict validation prevents algorithm confusion,
cross-audience reuse and key substitution, and the row being authoritative means a
leaked code exposes no authorisation state.

**Consequences.** Key provisioning, the rotation runbook and whether a `kid`
registry endpoint is needed are open. The keyset must be identical across
instances and rotation must overlap for at least the TTL. The only transport is a
URL parameter or a manual entry field, never a cookie or an authorisation header.

#### ADR-0071 — Invitation acceptance is a group A operation resolved to its organisation by the invitation

**Status:** Proposed (becomes Accepted when feature 0002 is approved).

**Decision.** Acceptance is `POST /api/auth/invitations/accept`, an authenticated
**group A** operation with no `X-Organisation-Id`, whose body is the code. The
organisation is resolved **only** from the verified `iss` and the invitation row,
never from a header or the body. `SecurityHelpers.acceptInvite(jws)` is the only
entry point; its only input is the code, the authenticated identity is read from
the injected authentication context, and the JWS is verified fully before any
query.

The operation is a **bounded privileged, tenant-scoped write**: because the caller
has no `UserProfile` yet, the ordinary B/C access check cannot authorise it. It
writes only the accepting identity's own `UserProfile` and individual role row, the
invitation row, its own `AuthenticationProfile` organisation pointer and the audit
record. It writes no other identity, no other organisation, no platform role and
no organisation setting. Acceptance returns the organisation identifier and name
once (ADR-0046) and is audited.

This is a narrow, documented exception to "every B/C operation is access-checked".
It refines ADR-0049 and ADR-0064.

**Reason.** The caller is authenticated but not yet a member, so the access check
has nothing to authorise against; the capability plus the row is the correct
authority. Resolving the organisation from the header or body would let a caller
choose the tenant.

**Consequences.** The seam must remain the only entry point, and editing
`Security.kt` needs explicit approval. The endpoint must not grow into a general
organisation lookup or a general invitation API. ADR-0049's group A description
gains the acceptance operation.

### 11.2 `ARCHITECTURE-DECISIONS.md` — refinements

- **ADR-0043** — add a **Refined by ADR-0069** note: an invitation is a pending
  record, not a placeholder profile; the access rule (enabled provider plus a
  profile) and the revocation intent are unchanged.
- **ADR-0054** — wording fix: a change to a user profile — disabling a user,
  **issuing, accepting or revoking an invitation** — invalidates the affected
  identity's entry; **acceptance adds the organisation pointer**. Issuance
  invalidates only when the identity is already known (by email it is not).

### 11.3 `API-AND-DATABASE.md` — additions

- §3.1, group A purpose: add "invitation acceptance".
- §3.2: acceptance is a group A call with no `X-Organisation-Id`; a supplied header
  is ignored.
- §3.3 and §3.4: the invitation code is a **capability**, not a credential; it
  identifies an invitation, not a principal; it is never accepted by the OIDC or
  session layer and never placed in a credential; no organisation is carried in
  any session credential.
- New **§3.13 Invitations**:

  > An invitation is organisation-scoped and authoritative. Issuance is
  > bootstrap-only in this feature. The code is presented as a URL parameter or
  > typed into an "enter invite code" field; it is a compact JWS carrying only
  > `iss` (organisation), `jti` (invitation), `aud = hamoni:invite`, `iat`, `exp`
  > (24 hours) and `ver`, with the `hamoni-invite+jwt` type — never the email or
  > the role. It is redeemed **after** authentication:
  >
  > `POST /api/auth/invitations/accept`, authenticated, no `X-Organisation-Id`,
  > body `{ "code": "…" }`, returning the organisation identifier and name **once**.
  >
  > Every unacceptable code — expired, revoked, unknown, unverifiable,
  > wrong-organisation or an email mismatch — returns one generic invalid outcome
  > that does not name the organisation. There is no decline; doing nothing is the
  > decline. The operation is not reachable unauthenticated. The client captures
  > the code from the URL, replaces the URL without it, and never logs or forwards
  > it; the response sets `Referrer-Policy: no-referrer` (the exact policy remains
  > the open question Q7).

- §4.1 and §4.2: the organisation-schema `invitation` table with the fields of
  §6.2; its identifier is unique within the schema; acceptance is the atomic
  transition described in ADR-0069; there is no cross-schema foreign key; the
  global schema is unchanged; acceptance adds the accepting identity's organisation
  pointer; issue/accept/revoke are audited; the expiry sweep is a job, not a
  request path.
- §4.4: the new table is an additive migration; §4.7 records the constrained-string
  state.
- §5: the frontend captures and replaces the URL, offers manual entry and renders
  the neutral error; no organisation is named before authentication.
- §6: the spec §12.1 open questions (Q1–Q11), as the API/database open questions.

### 11.4 `CODING-STANDARDS.md` — additions

- §4: a **capability code** (an invitation code, a signed link) is not a
  credential: it is never logged, is stripped from the URL after capture, carries
  the minimum claims, and is never accepted by the OIDC or session layer.
- §14: never log a capability code, at any level.
- §16: test key material is generated in-process and ephemeral; no real key is
  committed in a fixture.
