# Build spec — Organisation invitation system

| Field | Value |
| --- | --- |
| Feature | `0002` — Organisation invitation system |
| Spec | `specs/0002-Organisation invitation system-spec.md` |

**Status log.** One row per status change; the last row is the current state. The
statuses are `Draft`, `Ready for review`, `Architect review complete` and
`Approved`. A re-open adds a further `Draft` row. The reason for a change is in
the git history, not here.

| Date/time | Status | Who |
| --- | --- | --- |
| 2026-12-09 12:17 | Draft | Plan lead |
| 2026-12-11 12:38 | Ready for review | Plan lead |
| 2026-12-14 12:53 | Architect review complete | Solution Architect |

Approval is **not recorded**: the architect review is complete, the spec remains at
`Architect review complete`, and the user approves. The `Approved` row is absent.
The authorisation model this feature builds on is present in the implemented
codebase.

> **Review log, 2026-12-09 to 2026-12-28.**
>
> - The plan lead drafted this spec on 2026-12-09; the plan team's
>   business-analyst, architect and planner passes followed. A business-analyst
>   rewrite of this file was **discarded** at the user's instruction and the
>   original draft **restored**; this document is that draft plus the decisions
>   below.
> - The user settled the open questions on 2026-12-09, and the design
>   conversation of 2026-12-09 to 2026-12-14 settled the rest: the token form and
>   claim set, the email-match acceptance policy, the `PlatformSPI` shape, and the
>   provider packaging. The decisions are recorded in Appendix B, their consequences
>   in §12, and the scope they change in §2 and §13.
> - This coherence pass (2026-12-11) reconciled the whole text with those
>   decisions. It takes no new decision and removes no requirement; the packaging
>   decision, which had been recorded only in prose, now has a numbered requirement
>   (F27a).
> - The final questions were settled on **2026-12-14**: a public sign-in method may
>   accept, taking its policy from the default organisation's provider record; the
>   claim order is required explicitly; the JWS dependency is
>   `quarkus-smallrye-jwt-build`; and the login
>   sync reads `@IdToken` while acceptance reads the principal. The detailed
>   provider API shape, the enums and constants, and the exact column and enum
>   documentation are preserved in **Appendix A** for the implementation.
> - **The spec is at `Architect review complete`, not approved.** The user's
>   approval is not yet recorded. The authorisation model this feature builds on is
>   implemented in the codebase (`PlatformAuthoriser`, `PermissibleEntity`,
>   `PermissibleRepo`, `Relationship`/`Permission`, `UserProfile`,
>   `OrganisationRole`, `AuthenticationProfile`), so the specification references the
>   implemented code and carries no feature-number dependency.
> - This pass (2026-12-24) applied the user's settled scope and packaging decisions
>   (revoke and resend deferred to the invite-management feature; retention moved
>   to the periodic cleanup; `ORG_INVITEE` and the invitation matrix belong to
>   this feature; the `platform-*` extension names and direct `extension/` layout;
>   the dedicated development-logger TRACE diagnostic), resolved
>   the outstanding technical and coherence items, restructured §12 to the current
>   template, and checked the implemented codebase so the spec references the code
>   rather than feature numbers. The status remains `Architect review complete`.
>   On 2026-12-28 the spec was further corrected: `EXPIRED` remains a state of the
>   record with a time-based transition applied by the repository on retrieval;
>   the permission-map extension is stated at the specification level; the SPI
>   interface lives in Appendix A and is supplied as a Quarkus bean; the claim order
>   is required with no default; the `UserProfile` rules are settled; the endpoint
>   is `/api/auth/acceptInvite`; a spent code is rejected on retry; the issuance
>   diagnostic is a dev-only TRACE message through the dedicated development logger; the session key is restart-only with at
>   least weekly restarts; and the capability terminology is used without "bearer".
> - The implementation approach (`specs/0002-Organisation invitation system-impl.md`)
>   is a **Draft written before these decisions** and is stale — it still describes
>   an `iss`/`aud` asymmetric code, a settings key, revoke/resend and an expiry
>   job. It is not updated here and is rewritten from the approved spec after
>   approval. No code is written until then.

## 1 · Feature summary

An organisation can invite a person to join it by email. The invitation is a
**pending record in the inviting organisation's own schema**, carrying the email,
the role to grant, an expiry and a lifecycle state. The invitation code is a
**minimal-claim token authenticated with a symmetric MAC (HS256)** — a capability
— that carries only the organisation, the invitation identifier and the
times — never the email and never the role. The invited person signs in first,
then redeems the code; redemption is one atomic `PENDING → ACCEPTED` transition in
the same transaction that creates the person's organisation membership
(`UserProfile`) when absent (an existing enabled row is a no-op; a disabled row
rejects without consuming the invitation), grants the role and projects the
clarified email.
The record, not the token, is the source of truth.

The feature exists because an organisation needs a way to invite people to become
members (ADR-0043, ADR-0046): when an organisation is created it has no
`UserProfile` rows, and whoever creates it does not have the identity or the
information to create them — the people are not yet known to Hamoni and may not
have signed in. A pending invitation record carries the email, role and expiry
until the person signs in and accepts, and keeps the invitation revocable in the
later invite-management feature. The only issuance path in this feature is the
bootstrap initialisation document's `ownerInvitees`, which invites the first
organisation owners, and the only role it grants is `organisation_owner`; there is
no general "invite and grant any role" API.

## 2 · Scope

**In scope**

- the organisation-schema `invitation` record, its state model, its persistence
  and its migration;
- the invitation code: claim set, strict validation, and the HS256
  authentication (MAC) and verification path;
- the **`PlatformSPI`** itself — the non-reactive provider interface supplied as a
  Quarkus bean by the platform extension, with its SmallRye config source —
  packaged, with the `dev` provider, as the Quarkus extensions `platform-spi` and
  `platform-dev` under `extension/` (ADR-0068; ADR-0073, proposed in §14; §6.1).
  The defined provider interface is preserved in Appendix A. This feature uses the
  crypto provider's HMAC capability only. The provider performs the HMAC signing over
  the invitation code's signing input; the invitation key is internal to the
  provider and is never readable or returned. The config source supplies the one
  platform session key to both `quarkus.http.auth.session.encryption.key` and
  `quarkus.oidc.token-state-manager.encryption-secret` (the same key for both
  browser-session encryption purposes), certificates and connections. The session
  key cannot be changed at runtime, only by a restart; the deployment must restart
  at least weekly to enforce key rotation because Quarkus requires the actual key
  value in memory. This is a structural change to the platform setup and a
  prerequisite of the code;
- bootstrap issuance from the initialisation document's `ownerInvitees` list as
  organisation owners;
- the bootstrap issue operation only — this feature adds no general issue,
  revoke or resend operation;
- the group A acceptance operation and its `SecurityHelpers.acceptInvite(jws)`
  seam, including the atomic transition, the `UserProfile` rules (F26), the role
  grant, the `AuthenticationProfile` email projection and organisation pointer, and
  cache invalidation when the cache exists;
- the **audit events** the feature must emit, specified here but not implemented
  until the framework exists (§13);
- a **dev-only TRACE-level diagnostic** emitted at issuance through a dedicated
  development logger, so the flow can be exercised without a delivery channel; the
  logging configuration attaches a **separate handler** to the top-level `dev`
  logger category with parent handlers disabled (not additive into the root
  logger), sets the base level for all `dev.*` loggers to **`OFF`** in every
  profile (production entirely muted), and enables the category at `TRACE` with
  its handler in the `dev` profile; no separate development bean or table-reading
  dumper exists;
- the three acceptance-policy fields on the existing identity-provider entity,
  `inviteEmailMatchEnforcement`, `emailClaimPreferenceOrder` and
  `inviteEmailPattern` (§6.2, F16);
- tests at the layers `CODING-STANDARDS.md` §16 requires.

**Out of scope**

- the Angular frontend (`control-room/control-room-ui`). It is a **dependent
  future feature** (number to be assigned): the invitation landing screen, URL
  capture and replace, the "enter invite code" field on the organisation selector,
  and the neutral error surface. Its prerequisites (this backend API and the screen
  designs) are not in place; it is not designed or touched here.
- email delivery and any content template. Issuance itself delivers nothing; a
  sender is a later spec and is not elicited here. Only in the dev profile, and only
  through the dedicated development logger, may issued codes appear as a
  TRACE-level diagnostic (§6.1);
- revoke, resend (supersede) and the invitation-management surface: deferred to
  the invite-management feature, whose interface shape is not settled here. The
  state vocabulary includes `REVOKED` for that feature; this feature adds no
  revoke or resend operation (§12.4);
- a general invite-and-grant API, invitation management endpoints, listing
  invitations, and owner/steward-initiated invitations;
- a provider-management surface (create or update identity providers beyond the
  bootstrap document). Providers are created from the initialisation document; this
  feature adds the policy fields to it and does not add an update surface or an
  advanced-mode control for the policy;
- the production implementations behind the platform SPI — the
  `platform-aws-eks`, `platform-aws-ec2` and `platform-docker` providers, the
  external KMS or secret store they delegate to, their key provisioning and their
  rotation runbook. This feature delivers the `platform-spi` extension and the
  `platform-dev` provider only. No `kid` registry endpoint is added;
- the **credential vault**, and the SPI's storage, encrypt/decrypt and signing
  operations. The vault is platform architecture context — common code over
  encrypted organisation-schema storage on the crypto provider — and is **not used
  by this feature**. This feature uses the HMAC operation only;
- the Hamoni audit framework itself (ADR-0026). This feature specifies the audit
  events it must emit but does not implement them; no custom audit handler is
  added (§13);
- the authorisation cache itself (ADR-0054); invalidation is required when it
  exists;
- SCIM and any directory-sync invite source;
- no scheduled expiry sweep. The time-based `PENDING → EXPIRED` transition is
  applied by the repository when the record is retrieved; marking rows by a
  periodic job is not used;
- invitation retention and erasure — part of that later periodic cleanup feature
  (§12.4);
- the general re-invite workflow and the full invite-grantable role set. This
  feature issues only `organisation_owner`; the wider set belongs to a later
  management feature (Appendix B Q4). The existing-enabled and disabled-profile
  cases are governed by F26;
- acceptance decline (there is none, ADR-0046).

## 3 · Relevant ADRs

ADR-0002 (libraries are declared in the version catalog), ADR-0003 (the project
and extension layout), ADR-0022 (OIDC identity), ADR-0026 (audit framework),
ADR-0028 (advanced mode), ADR-0032 and ADR-0033 (reactive runtime and
persistence), ADR-0034 (REST), ADR-0035 (Flyway), ADR-0041 (authentication versus
authorisation), ADR-0042 (the three login pages and the three flows), ADR-0043
(organisation access requires an enabled provider and a profile), ADR-0045 (the
anonymous login page), ADR-0046 (invitations are against an organisation and
two-way), ADR-0047 (stateless backend; the credential identifies the caller only),
ADR-0049 (the three API groups), ADR-0051 (principals), ADR-0052 (schema
isolation), ADR-0054 (the authorisation cache), ADR-0055 (issuer-first OIDC
validation), ADR-0056 (identity attributes are owned by the claims), ADR-0058
(forward-compatible rolling upgrades; **Proposed**), ADR-0059 (one type per
concept), ADR-0064 (the organisation header), ADR-0065 (the Control Room's OIDC
code flow and encrypted session cookie), ADR-0066 (one persistence unit across
both schemas), ADR-0067 (migrations generated from the model) and ADR-0068
(Quarkus extensions in a sibling `extension/` directory).

The authorisation baseline is the implemented codebase: `PlatformAuthoriser` in
`Security.kt` (the single authoriser with `checkObjectPermission` and the
`checkObject*` helpers), the `PermissibleEntity` / `PermissibleRepo` permission
contract and the `Relationship` / `Permission` vocabulary in
`common/common-core`, the `UserProfile` membership entity, the `Organisation`
role collection (`RoleEntity` / `RoleHolderEntity` / `OrganisationRole`) and the
`AuthenticationProfile`. This feature builds on that code and does not restate it.

New and changed decisions are proposed in §14 (ADR-0069 to ADR-0073 and the
refinement notes, including the ADR-0066 cross-schema write refinement and the
ADR-0043/0046/0054 wording changes). `ORG_INVITEE` and the invitation permission
matrix are introduced by this feature.

**ADR-0043's access rule is preserved.** Access to an organisation still requires
an enabled provider and a profile, and revocation is still organisational. An
invitation is a pending record, and acceptance creates the membership
(`UserProfile`) when absent; no profile is created before the person signs in.
ADR-0069 in §14 records the model.

## 4 · Functional description

An organisation invites a person to join it by email. In this feature the only
invitation source is the bootstrap document: each `ownerInvitees` address becomes
a pending owner invitation when the organisation is created. The invitation code
is delivered out of band (delivery is not built); the person presents it after
signing in, either as a link parameter or by entering it, and the acceptance
operation either joins them to the organisation as its owner or fails with one
neutral outcome.

Sending is **not** part of this feature. Issuance returns the code only to its
in-process caller; a delivery feature (email, template, retries, bounces) is a
later spec and its design is deliberately not elicited here. Only in the dev
profile, the issuance path may emit the code as a TRACE-level diagnostic through
the dedicated development logger (§6.1); there is no separate development bean.
In production nothing delivers the code, so no person can accept until the
delivery feature lands; that is recorded as an issue (§12.2, I3), not solved here.

**Personas this targets:** the three personas in [`personas.md`](../personas.md) —
the **team participant**, the **team manager** and the **process owner** — as the
people who may be invited into an organisation and take up membership. The
organisation owner is not a separate persona but the task of onboarding: the
person with the first account is the organisation owner and performs any initial
invites; in a larger organisation the owner may delegate onboarding to the
organisation's technology team (`personas.md`, "Organisation owner and onboarding —
an assumption"). There is deliberately no operator, administrator or auditor
persona; the invitation is internal state and is not read by an end user in this
feature.

**Screens:** none — backend only. The dependent frontend feature is recorded in
§2 and §7.

### 4.1 Definitions

- **Invitation** — the organisation-schema record of a pending or historical grant
  to an email address. It is the authority for lifecycle and role.
- **Invitation code** — the compact token whose MAC authenticates it and whose
  `jti` identifies the invitation. It is a capability, never a credential and never
  a principal.
- **Invitation status** — the lifecycle state of the invitation record. The state
  model describes the record and is independent of how it is persisted.
  - **Pending (`PENDING`)** — the invitation is issued and awaiting acceptance; its
    code is authenticated and may redeem until `expires_at`.
  - **Accepted (`ACCEPTED`)** — terminal. The invited person, authenticated, redeems
    the code; when no `UserProfile` exists it is created enabled (an existing enabled
    `UserProfile` is a no-op for membership, role and pointer; a disabled one
    rejects without consuming the invitation), and the invited role is granted when
    a new membership is created.
  - **Revoked (`REVOKED`)** — terminal; reserved for the later invite-management
    feature. This feature writes no `REVOKED` status.
  - **Expired (`EXPIRED`)** — terminal. The invitation's `expires_at` has passed.
    The transition is time-based: logically it happens on the clock, and
    physically it is applied by the repository when the record is retrieved, so a
    record returned by the repository is always in its correct state. An expired
    invitation does not redeem; there is no transition back to `PENDING` or to
    `ACCEPTED`.
- **Acceptance outcome** — either the success response (the organisation
  identifier and name) or the **Error** outcome. The Error outcome is a processing
  outcome, not an invitation status: it leaves the stored invitation row
  unchanged, does not distinguish expired, revoked, unknown, unverifiable,
  mismatched or otherwise unacceptable codes, and never names the organisation.
- **Acceptance policy** — the three fields on `OrganisationIdentityProvider` that
  decide how the identity's email claims are matched against the invitation
  (F16). It is set when the provider is created and read at acceptance.

## 5 · Start and end states

- **Start:** either (i) a signed-in user has no access to an organisation (no
  enabled membership in it) and holds an invitation code for it, or (ii) an
  organisation exists or is being created with no `UserProfile` rows and has
  `ownerInvitees` to invite. The organisation schema is migrated, and the platform
  SPI is available.
- **End:** either (i) the signed-in user has joined the organisation — the
  invitation is `ACCEPTED`, the `UserProfile` is created when absent and enabled,
  the invited role is granted, the `AuthenticationProfile` carries the accepted
  email and organisation pointer, and the organisation's `updated` is advanced —
  or (ii) the user has been rejected because of the invitation status (for example
  expired, revoked, unknown, unverifiable, mismatched, disabled, or policy
  failure), leaving no state change and the single Error outcome. For the second
  start state, pending invitations exist for the valid `ownerInvitees` addresses.

## 6 · Architectural changes

### 6.1 Software architecture

The feature is a small set of beans in `control-room/control-room`, plus the
platform extensions `platform-spi` and `platform-dev` under `extension/`:

- **`Invitation`** — the organisation-schema entity and its repository, including
  the conditional `PENDING → ACCEPTED` transition and the time-based
  `PENDING → EXPIRED` transition applied by the repository on retrieval;
  `REVOKED` is vocabulary for the later invite-management feature. The permission
  map enhancement/extension for the invitation is in scope, with the matrix in §10:
  an organisation owner resolves to STEWARD, a system identity holding `ORG_INVITEE`
  resolves to OWNER, and AFFILIATED/NONE have no permission.
- **`InvitationService`** — the tenant-scoped operations of this feature: bootstrap
  issue and accept. It is an **internal** service: it has no general resource, and
  its accept operation is reachable only through the security seam. Its writes are
  authorised by the authorisation model under the privileged request the seam
  establishes (§13). Revoke and resend are not operations of this feature (§12.4).
- **`InvitationCode`** — builds the header and claims content through
  `quarkus-smallrye-jwt-build` and assembles the compact JWS with the MAC computed
  by the crypto provider for the platform-wide invite-key usage. Verification
  computes HS256 itself over the received header and payload, compares the MAC in
  constant time, never consults or branches on the header `alg`, and parses the
  payload only after the MAC verifies. It never receives key material and exposes
  no decode or peek operation in this feature.
- **`PlatformSPI`** — the non-reactive provider interface, proposed as ADR-0072.
  It is supplied as a Quarkus bean constructed and initialised by the platform
  extension at start-up — not a typical Java factory, and its accessors do no work.
  The defined provider interface is preserved in Appendix A. This feature uses the
  crypto provider only. Every operation that does work is reactive and returns
  `Uni`; there is no general
  key retrieval and key creation is core-only in this feature. The provider's
  configuration is exposed as a **SmallRye config source**, so the one platform
  session key (supplied to Quarkus as both
  `quarkus.http.auth.session.encryption.key` and
  `quarkus.oidc.token-state-manager.encryption-secret`; both protect browser
  session/token state and receive the same key) and other platform-supplied
  properties appear as ordinary config at start-up. The session key cannot be
  changed at runtime — only a restart changes it — so the deployment must restart
  at least weekly to enforce rotation, because Quarkus requires the actual key
  value in memory. The
  credential vault is not a provider capability: it is common code over encrypted
  organisation-schema storage, using the crypto provider, and this feature does
  **not** use it. The contract is settled at the shape level (F27); the packaging
  is settled by ADR-0073 (proposed in §14) — the minimal SPI extension
  `platform-spi` plus provider extension pairs `platform-<name>` directly under
  `extension/`, each gated by its own `hamoni.platform.<name>` build property, with
  the SPI extension's build step refusing zero or more than one active provider
  (F27a). The `dev` provider is active in the development and test profiles so the
  exactly-one-provider build check passes in tests. This feature delivers the
  `dev` provider (`platform-dev`); the cloud and container providers are out of
  scope.
- **Issuance diagnostic** — the issuance path may emit an issued invitation code as
  a TRACE-level message through a **dedicated development logger** in the top-level
  `dev` category namespace (the current code uses `dev.ai.hamoni.control_room`).
  The logging configuration attaches a **separate handler** to the `dev` category
  with parent handlers disabled — `quarkus.log.category."dev".handlers=<dev-handler>`
  and `quarkus.log.category."dev".use-parent-handlers=false` — so its output is not
  additive into the root logger. The dedicated handler is a named handler in the
  Quarkus logging configuration (a console handler enabled in `dev` and disabled
  outside it). The base level for all `dev.*` loggers is
  `OFF` (`quarkus.log.category."dev".level=OFF`), so production is entirely muted.
  The `dev` profile sets the category to `TRACE`
  (`%dev.quarkus.log.category."dev".level=TRACE`) and enables the dedicated handler;
  the build-time minimum level for the `dev` category permits `TRACE`
  (`quarkus.log.category."dev".min-level=TRACE`), while the runtime level stays
  `OFF` outside `dev`. There is no separate development bean and no table-reading
  dumper: the code exists only in the issuance return (for the caller) and this
  diagnostic. `SecurityHelpers.createOrganisation` keeps its `Uni<Organisation>`
  return and no code is carried on the organisation. The diagnostic is an accepted
  deviation (§13).
- **`SecurityHelpers.acceptInvite(jws)`** — the single acceptance seam. Its only
  input is the code: it verifies the code fully and cryptographically before any
  query or transaction (MAC in constant time; `ver`, `exp`), reads the
  authenticated identity from the authentication context and its claims from the
  authenticated principal when it is a `JsonWebToken`, reads the organisation from
  the verified `sub`, establishes that organisation's tenant, loads the invitation
  record from the organisation schema, resolves the acceptance-policy provider
  (F29), and delegates to `InvitationService.accept`. The routing-context tenant is
  not used, and the authenticating provider is already known from the
  identity/session with the identity-provider index mapping it to the organisation;
  all of this is inside the helper. It is the only entry point to acceptance.
- **Provider policy resolution (in `SecurityHelpers`)** — resolves the authenticated
  identity's provider record for its OIDC issuer in the inviting organisation or,
  for an allowed public method, in the default organisation, sharing the provider
  merge used for the sign-in methods. No record in either is the Error outcome; the enforcement, claim order and pattern are read from that record. The
  default organisation's provider record therefore governs acceptance in any other
  organisation for that public method.
- **Login claim sync (existing code)** — `SecurityHelpers.getAndSyncAuthenticationProfile`
  in `Security.kt` changes only in claim handling: it uses the new extractor with
  the default order and keeps the existing name, family-name and given-name
  projection and login outcome (F16a, N6).
- **`InvitationResource`** — a thin group A resource for
  `POST /api/auth/acceptInvite`, carrying the group A documentation
  annotation like every other group A resource (API-AND-DATABASE §3.1).
- **Bootstrap wiring** — `OrganisationInitialiser` holds the bootstrap document and
  supplies the initialisation document's `ownerInvitees` list to the bootstrap
  issue path; the existing `SecurityHelpers.createOrganisation` remains the
  provisioning entry point with its `Uni<Organisation>` return, and the invitations
  are issued in the organisation's provisioning request. Issuance fixes the invitation identifier,
  `iat` and `exp` first and computes the provider HMAC before the database
  transaction that inserts the row opens; no remote provider call sits inside a
  transaction (CODING-STANDARDS §10). A failure is reported for that organisation
  and **MUST NOT** abort the startup of the others; because issuance follows
  organisation creation, a failed issue leaves an `ACTIVE` organisation without
  invitations, the initialiser does not retry it, and recovery is a database or
  operator action (§12.1); an organisation that is already `ACTIVE` is not retried.
- **`OrganisationIdentityProvider` policy fields** — `inviteEmailMatchEnforcement`
  (enum), `emailClaimPreferenceOrder` (required, non-empty) and `inviteEmailPattern`
  (default '^$'), set when the provider is created and read live at acceptance. No
  organisation setting is added.

The detailed classes and files are in the implementation approach.

### 6.2 Data models

- **`Invitation`** — organisation schema. One row per issued invitation. Fields:
  `id` (UUID primary key; also the token `jti`), `email` (normalised at issue),
  `role` (the role to grant; a `Role` value stored by its stable code), `state`
  (`PENDING`, `ACCEPTED`, `REVOKED`, `EXPIRED`), `expires_at`, `issued_at`,
  `issued_by` (identity UUID; null for bootstrap), `accepted_by`, `accepted_at`,
  `revoked_at` (reserved for the later invite-management feature; no writer in
  0002). It carries no code. The table has the primary key `id` and indexes on
  `(email, state)` and `(state, expires_at)`; there is no unique constraint on
  `email`. There is no global invitation table and no cross-schema foreign key; the
  accepting identity is held by value (ADR-0052, ADR-0066). The row is the authority
  for lifecycle and role. Its permission model is in §10.
- **`InvitationState`** — the closed state vocabulary above, stored as a
  constrained string by its stable codes, as every enumerated state is
  (API-AND-DATABASE §4.7). This feature writes `PENDING`, `ACCEPTED` and `EXPIRED`
  (`EXPIRED` via the repository's time-based transition on retrieval); `REVOKED`
  is in the vocabulary for the later invite-management feature.
- **`OrganisationIdentityProvider`** — existing entity, three new fields. The
  acceptance policy lives on the provider, not in organisation settings and not on
  a connector type: `invite_email_match_enforcement` (enum `EXACT`, `PATTERN`,
  `NONE`; not null, default `EXACT`), `email_claim_preference_order` (a required,
  non-empty ordered list of claim names, not null, no default) and
  `invite_email_pattern` (a full-string regular expression, not null, default
  empty, used only by `PATTERN`). The extractor reads the claims in order and keeps
  the valid emails; the mode decides the match and whether
  `AuthenticationProfile.email` is updated (F16). The impl fixes the persistence
  representation. All three fields are required when the provider is created from
  the initialisation document. `emailClaimPreferenceOrder` **MUST** be stated
  explicitly; an absent or blank value **MUST** be rejected by creation validation
  with an error, not defaulted. The login sync currently uses its own default order
  (`email`, `preferred_username`, `proxyAddresses`) and does not read this column.
  All determination of the email address are required to follow the same derivation logic.
  The enforcement defaults to `EXACT` and the pattern to empty. There is no update
  surface.
- **Other existing entities:** `UserProfile` (created enabled when absent; an
  existing enabled row is a no-op; a disabled row rejects without consuming the
  invitation and is not enabled), `OrganisationRole` (the invited role granted as an individual row),
  `Organisation` (its `updated` advanced by a targeted update that does not load
  the aggregate), and `AuthenticationProfile` /
  `AuthenticationProfileOrganisation` (its email projection and organisation
  pointer, written in the acceptance transaction as the bounded cross-schema write
  proposed for ADR-0066 in §14). The platform schema's structure is unchanged; only
  the accepting identity's own `AuthenticationProfile` data is written.

### 6.3 State flows

#### 6.3.1 Invitation state diagram

```mermaid
stateDiagram-v2
    [*] --> PENDING : bootstrap issuance
    PENDING --> ACCEPTED : acceptance succeeds
    ACCEPTED --> [*]
    PENDING --> REVOKED : revoke (later feature)
    PENDING --> EXPIRED : expires_at passed (repository on retrieval)
    REVOKED --> [*]
    EXPIRED --> [*]
```

These are states of the invitation record; the model does not prescribe storage.
The `PENDING → EXPIRED` transition is time-based: logically it moves on the clock;
physically it is applied by the repository when the record is retrieved, so a
record returned by the repository is always in its correct state. A rejected
acceptance is not a transition by acceptance: the repository may already have
transitioned an expired row to `EXPIRED`; the attempt returns the Error outcome
and acceptance writes no state. `PENDING → REVOKED` belongs to the later
invite-management feature. This feature writes `PENDING`, `ACCEPTED` and `EXPIRED`
(the last through the repository's time-based transition on retrieval). `ACCEPTED`,
`REVOKED` and `EXPIRED` are terminal: there is no transition back to `PENDING`; a
resend creates a new invitation (§6.3.7).

#### 6.3.2 Invitation states

| State | Meaning | In scope for this feature |
| --- | --- | --- |
| `PENDING` | Issued and awaiting acceptance; the code is authenticated and may redeem until `expires_at`. When `expires_at` passes it transitions to `EXPIRED` when the repository retrieves the record. | Yes — bootstrap issuance |
| `ACCEPTED` | Terminal. Redeemed by the invited person; a `UserProfile` is created enabled when absent (an existing enabled one is a no-op; a disabled one rejects without consuming the invitation), the invited role is granted for a new membership, and the acceptance projection is written. | Yes — acceptance |
| `REVOKED` | Terminal; reserved for the later invite-management feature. | No |
| `EXPIRED` | Terminal. `expires_at` has passed; the repository applies this state when it retrieves an expired `PENDING` record, so the returned record is always correct. | Yes — repository transition on retrieval |

The **Error** outcome is not a stored invitation status and not an invitation
status at all: it is the single processing outcome of a rejected acceptance
attempt and leaves the invitation status unchanged.

#### 6.3.3 Bootstrap issuance (entry: none → `PENDING`)

The entry transition is the bootstrap document's `ownerInvitees` list when an
organisation is created. Each distinct normalised address that satisfies
`isValidEmail` becomes one `PENDING` invitation with role `organisation_owner`,
`issued_by` null, issued now and expiring 24 hours later; duplicates collapse and
invalid addresses are excluded without failing the load or boot. The code is
authenticated with the HS256 MAC and returned to the in-process caller; it is not
stored. In the dev profile only, the issuance path may emit a TRACE-level
diagnostic through the dedicated development logger; all `dev.*` loggers are at
base level `OFF` outside dev and the dedicated handler is not additive to root; no
code is logged at any other level or through any other logger. No identity,
profile or role row is created by the transition.
Issuance for an email resolving to an identity with a disabled `UserProfile` fails
with a clear error and creates no invitation (F26).

An issuance failure is reported for that organisation and must not abort the
startup of the others; because issuance follows organisation creation, the
organisation can remain `ACTIVE` without invitations and is not retried (§12.1
R3). A hard failure of the whole startup is not acceptable in a multi-organisation
deployment.

#### 6.3.4 Acceptance (`PENDING` → `ACCEPTED`)

The transition is available to any authenticated person holding a valid code. The
guards run in order: the code is verified cryptographically before any query or
transaction (HS256 in constant time over the received header and payload, never
branching on `alg`, payload parsed only after the MAC verifies, `ver` and `exp`
checked); the authenticated identity has an enabled `AuthenticationProfile`; the
claims are read from the authenticated principal when it is a `JsonWebToken`; the
verified `sub` identifies the inviting organisation and its tenant is established
and must equal `sub`; the identity's provider resolves to an enabled provider of
the organisation (or, for an allowed public method with no row there, the default
organisation's provider record) and supplies the acceptance policy; the invitation
row is returned by the repository in `PENDING` (an expired row is transitioned by
the repository to `EXPIRED` on retrieval and cannot pass this guard); and the
email policy matches.

The transition is one atomic conditional `PENDING → ACCEPTED` guarded by the
identifier and the state; the repository's retrieval has already applied expiry.
In the same transaction it
creates the `UserProfile` when absent and enabled (an existing enabled `UserProfile`
is a no-op for membership, role and pointer; a disabled one rejects without
consuming the invitation), grants the invited role as one individual row when a
new membership is created, advances the organisation's `updated`
with a targeted update that
does not load the aggregate, sets the `AuthenticationProfile.email` projection and
adds the organisation pointer (idempotently), and defines the audit event for
emission once the framework exists (§13). The cross-schema email and pointer write
is part of that transaction, never a best-effort second step (F13, §12.1 R4). The
code's verification completes before the transaction opens (no provider call in a
transaction, CODING-STANDARDS §10). The success response is the organisation
identifier and name once; the code is not echoed.

#### 6.3.5 Acceptance rejection (`PENDING` stays; Error outcome)

An expired row (returned by the repository as `EXPIRED`), an expired token, an
already `ACCEPTED` (spent) row, a revoked or unknown row, an unverifiable code, a
mismatched `sub` or tenant, a missing or disabled `AuthenticationProfile`, a
provider not enabled for the organisation, a disabled organisation, or an
email-policy rejection all leave the invitation status as returned by the
repository and the acceptance writes no state; the attempt names nothing and
returns the single Error outcome. Separately, a valid code presented by an
authenticated identity whose `UserProfile` is disabled leaves the invitation
`PENDING` and unconsumed and returns the clear membership-disabled refusal (F26),
so the same code works after the profile is re-enabled.

#### 6.3.6 Concurrent acceptance and spent codes

A retry with a code whose invitation is already `ACCEPTED` is rejected: the row
is no longer `PENDING`, so the attempt returns the Error outcome and changes
nothing (whether presented by the same identity or another). Two different
identities redeeming concurrently may both read `PENDING`: the conditional
transition succeeds for exactly one; the other updates zero rows, re-reads, is not
the accepted identity, and receives the Error outcome with no partial state.
Concurrent acceptances into one organisation do not contend on the organisation's
version: the `updated` advance is a targeted update that does not load the
aggregate, so a conflict cannot surface as a 409.

#### 6.3.7 Time-based expiry, reserved revocation and resend

`PENDING → EXPIRED` is the time-based transition applied by the repository when
the record is retrieved; it is not a scheduled job or sweep. `PENDING → REVOKED`
belongs to the deferred invite-management feature (§12.4). This feature adds no
scheduled job, sweep, revoke or resend operation.

There is no transition from `EXPIRED` or any terminal state back to `PENDING` or
to `ACCEPTED`. If a person wants to resend an invitation later, it is a **new
invitation** (a new row with a new identifier and expiry); the old invitation
remains terminal. Because of that, a later management list, if added, must show
only the latest invitation per recipient (email) so multiple historical rows for
the same recipient are not displayed.

### 6.4 API contracts

One new endpoint, in group A:

```
POST /api/auth/acceptInvite
Authentication: required (401 when unauthenticated)
Organisation header: not required; if present it is ignored
Request:  application/json   { "code": "<compact JWS>" }
Success:  200 application/json  OrganisationHeader  { "id": "<uuid>", "name": "<organisation name>" }
Failure:  400 application/problem+json  the single Error outcome for unacceptable codes;
          a valid code whose authenticated identity has a disabled UserProfile returns
          the clear membership-disabled refusal (F26)
```

- The organisation is resolved only from the verified `sub` and the invitation
  row; it is never taken from the header or the body. The routing-context tenant is
  not used; the acceptance helper establishes the organisation's tenant (F12, F30).
- The success body is returned once and contains no invitation data, no email and
  no role.
- Missing or blank `code` is a boundary validation error; an unacceptable code is
  the single Error outcome. Neither distinguishes expired, revoked,
  unknown or mismatched.
- A valid code whose authenticated identity has a disabled `UserProfile` returns
  the distinct membership-disabled refusal and does not consume the invitation
  (F26).
- The resource carries the group A documentation annotation, like every other
  group A resource (API-AND-DATABASE §3.1).
- No other API is added: no issue, revoke, resend, list, get or decline operation.
- The endpoint is a `POST` because it changes state; it is never a `GET`.

## 7 · Screens

**None — backend only.**

| Screen | File | Purpose |
| --- | --- | --- |
| none | — | — |

The Angular invitation landing screen, URL capture and replace, the "enter invite
code" field and the neutral error surface are a **dependent future feature**,
recorded in §2. Its prerequisites are this API and its own screen designs, neither
of which is in place.

The organisation is named once, after authentication (ADR-0046); whether the later
invitation email or a screen shows it is for those features. Only the invitation
email's content (including the 24-hour expiry it carries) belongs to the delivery
feature; the organisation selector's "enter invite code" entry and the redirect
after acceptance belong to the later frontend feature. This backend names the
organisation only in the acceptance response.

## 8 · Requirements

Requirements use RFC 2119 keywords.

### 8.1 Functional requirements

- **F1** An invitation **MUST** be a row in the inviting organisation's schema
  with the fields and indexes in §6.2. There **MUST NOT** be a global invitation
  table, and there **MUST NOT** be a cross-schema foreign key; the accepting
  identity is held by value.
- **F2** The invitation row **MUST** be the authority for lifecycle and role. The
  code **MUST NOT** be treated as the grant.
- **F3** Every `ownerInvitees` entry that satisfies `isValidEmail` **MUST** produce
  one `PENDING` invitation when its organisation is created, with role
  `organisation_owner`, `issued_by` null, `issued_at` now and `expires_at` 24
  hours later. The invitation identifier, `iat` and `exp` **MUST** be fixed and
  the code's HMAC **MUST** be computed before the database transaction that
  inserts the row opens; no remote provider call may sit inside a transaction
  (CODING-STANDARDS §10). An address that does not satisfy `isValidEmail` **MUST**
  be filtered out by the initialisation loader with a warning through the logging
  facade, and **MUST NOT** fail the load or the boot. Addresses **MUST** be
  normalised (trim and case-fold), and duplicates **MUST** be collapsed to one
  invitation. A failed issue **MUST** be reported for that organisation and
  **MUST NOT** abort the startup of the others.
- **F4** Issuing an invitation **MUST NOT** create an `AuthenticationProfile`, a
  `UserProfile` or a role row. This feature **MUST NOT** offer a general
  invite-and-grant operation, and **MUST NOT** grant a `PFM_*` role.
- **F5** The invitation code **MUST** be a JWS in **Compact Serialization** — three
  URL-safe base64url parts, small enough to display and copy. Its header carries
  only `alg: HS256`; its claims are `sub` (the inviting organisation UUID), `jti`
  (the invitation), `iat`, `exp` and `ver`. It **MUST NOT** carry `iss`, `aud`,
  `cty`, `typ` or a key identifier, and **MUST NOT** contain the email, the role or
  the invitee's identity. The token is recognised as an invitation by where it is
  presented and by the MAC, so no issuer or audience claim is needed.
- **F6** The code **MUST** be authenticated with **HS256** (HMAC-SHA-256) over the
  signing input. The algorithm is symmetric because the platform is both signer and
  verifier; no public key exists. The HMAC key **MUST** be at least 256 bits, and
  the invitation key **MUST NOT** be the OIDC provider keys, the session key or the
  credential-vault key. There is **one platform-wide invitation key**, created and
  used through the crypto provider (§6.1, F27). The provider performs the HMAC and
  **MUST NOT** return the key: returning it would require an enveloped key stored
  and cached, and reading that key would cost the same remote decrypt as performing
  the HMAC. Issuance and acceptance are low frequency, so the remote call is
  accepted. The session key and the credential-vault key are different: they are
  envelope keys, unlocked for local use (F27). Invitation-key rotation is parked
  (Appendix B Q18).
- **F7** Verification **MUST** compute HS256 over the received header and payload
  itself, compare the MAC in **constant time**, and parse the payload only after
  the MAC verifies. It **MUST NOT** select the algorithm or the key from the header
  and **MUST NOT** branch on `alg`; any header change, including `alg: none` or an
  asymmetric value, alters the signing input and fails the MAC. Before any database
  query, verification **MUST** require a supported `ver` and an unexpired `exp`
  with a bounded clock skew; checking that the verified `sub` addresses an existing
  organisation is a separate database check performed after cryptographic
  verification and its absence is the Error outcome. There is no `iss`,
  `aud`, `typ`, `cty` or key-identifier check.
- **F8** The code **MUST** be a capability only. It **MUST NOT** be a
  credential for any principal and **MUST NOT** be accepted by the OIDC or session
  layer.
- **F9** This feature **MUST NOT** expose a decode, peek or preview operation. If a
  later feature decodes the code before verification — permitted only to choose the
  organisation's login page — the decoded `sub` **MUST NOT** be trusted for
  anything else, and the organisation **MUST NOT** be named before authentication.
- **F10** `POST /api/auth/acceptInvite` **MUST** be a group A operation,
  authenticated, requiring no organisation header, with a body containing only the
  code. The organisation **MUST** be resolved only from the verified `sub` and the
  row. The routing-context tenant is not used; the acceptance helper establishes
  the organisation's tenant from the verified `sub` (F12, F30).
- **F11** A successful acceptance **MUST** return the organisation identifier and
  name once, and **MUST NOT** return the code, the invitation identifier, the
  email, the role or any other invitation data.
- **F12** `SecurityHelpers.acceptInvite(jws)` **MUST** be the only acceptance
  entry point; its only input **MUST** be the code, and the authenticated identity
  **MUST** be read from the injected authentication context, never from an
  argument. That single method **MUST** do the verification, identity,
  organisation, tenant, provider-policy and delegation work: verify the code fully
  and cryptographically before any database query or transaction; read the
  identity and its claims from the authenticated principal when it is a
  `JsonWebToken`; read the organisation from the verified `sub`; establish that
  organisation's tenant and assert it equals `sub` (F30); load the invitation row
  from the organisation schema through its repository, which applies the
  time-based `PENDING → EXPIRED` transition on retrieval (F15); resolve the
  provider acceptance policy (F29); and
  delegate to the acceptance service. It **MUST** require that the identity has an
  enabled `AuthenticationProfile`; absent or disabled is the Error outcome, never a server error.
- **F13** Acceptance **MUST** be one atomic conditional `PENDING → ACCEPTED`
  transition guarded by the identifier and the state, in the same
  transaction as the `UserProfile` creation when absent (an existing enabled row is
  a no-op; a disabled row rejects without consuming the invitation, F26), the role grant,
  the organisation `updated` advance (a targeted update that does not load the
  aggregate), the accepting identity's `AuthenticationProfile` email projection and
  the cross-schema organisation pointer. The pointer write **MUST NOT** be a
  best-effort second step. The provider verification completes before the
  transaction opens; no remote provider call sits inside a transaction
  (CODING-STANDARDS §10).
- **F14** A second redemption of a code whose invitation is already `ACCEPTED` —
  by the same identity or another — **MUST** fail with the Error outcome and change
  nothing; a concurrent second redemption **MUST** fail safely.
- **F15** The repository **MUST** apply the time-based `PENDING → EXPIRED`
  transition when it retrieves an invitation whose `expires_at` has passed, so a
  record returned by the repository is always in its correct state. Acceptance
  **MUST NOT** duplicate the expiry transition or write `EXPIRED` itself: it reads
  through the repository and an `EXPIRED` record yields the Error outcome. The
  code's own `exp` is checked cryptographically as part of F7. This feature
  **MUST NOT** add a scheduled expiry sweep; retention and erasure belong to a
  later platform cleanup feature (§12.4). There is no transition from `EXPIRED` or
  a terminal status back to `PENDING`; a resend creates a new invitation.
- **F16** The acceptance policy **MUST** live on the identity provider, not in an
  organisation setting: `inviteEmailMatchEnforcement` (`EXACT`, `PATTERN`, `NONE`;
  default `EXACT`), `emailClaimPreferenceOrder` (required ordered claim names,
  non-empty) and `inviteEmailPattern` (a full-string regular expression, default
  empty, used only by `PATTERN`), read live at acceptance from the provider the
  accepting identity's issuer resolved to (F29). The extractor **MUST** read the
  claims in `emailClaimPreferenceOrder`, keep every candidate that is a valid
  email, and normalise each by trimming and case-folding (no `+`-tag or alias
  normalisation).
  - `EXACT`: the ordered candidates are filtered to those equal to the invitation
    email. An empty result **MUST** yield the Error outcome; a non-empty
    result is accepted and the matched invitation email becomes
    `AuthenticationProfile.email`.
  - `PATTERN`: the ordered candidates are filtered to those equal to the invitation
    email **or** matching `inviteEmailPattern` as a full-string match. An empty
    result **MUST** yield the Error outcome; a non-empty result is
    accepted and its first element becomes `AuthenticationProfile.email`.
  - `NONE`: the emails are not checked against the invitation; acceptance **MUST**
    succeed and `AuthenticationProfile.email` **MUST NOT** be updated.
  In every mode the invitation-versus-accepted divergence **MUST** be captured in
  the acceptance audit event (F18). `AuthenticationProfile.email` is the
  **destination** of the clarified address, never an input to the check: the login
  sync has already set it from the first valid claim, and acceptance either
  overwrites it with the clarified value (`EXACT`, `PATTERN`) or leaves it as the
  login value (`NONE`). The claims **MUST** be read from the authenticated principal
  when it is a `JsonWebToken` (the validated ID token), and the read **MUST** happen
  before the privileged request replaces the principal; a principal of another type
  **MUST** yield the Error outcome. Multi-valued claims (string, list, set
  and array forms) **MUST** be handled. The `@IdToken` injection **MUST NOT** be
  used for this (Appendix B Q24).
- **F16a** The login claim sync **MUST** use the same extractor with the default
  order `email`, `preferred_username`, `proxyAddresses`, reading the claims from
  the injected `@IdToken` (valid at `/api/auth/login`; every other place, including
  acceptance, reads the authenticated principal as F16 states). It sets the
  **initial** `AuthenticationProfile.email` to the first valid candidate. On every
  later sign-in it **MUST** keep the stored email only when it is one of the
  extracted candidates in that default order — a membership test against the whole
  list, not a comparison with a single claim — and when it is not, it **MUST** set
  the first valid candidate. When no candidate is valid it **MUST** clear the
  projection. The guarantee is scoped to the login default order: an address
  clarified by an acceptance from a claim outside that order, or a claim value the
  extractor rejects (for example an Entra `proxyAddresses` value prefixed `SMTP:`),
  is not among the login candidates and is therefore replaced or cleared on the
  next sign-in. It runs on the platform schema and does not resolve the provider's
  order (Appendix B Q15, Q24). The login OIDC configuration **MUST** request the claims
  named in the default order; that is a deployment prerequisite.
- **F17** Expired, revoked, unknown, unverifiable, mismatched and
  wrong-organisation codes **MUST** all yield one Error outcome, with
  the same status, problem type and message; the outcome **MUST NOT** distinguish
  the cause and **MUST NOT** name or confirm the organisation.
- **F18** The feature **MUST** define these audit events and, once the Hamoni audit
  framework (ADR-0026) exists, emit them through it: `INVITATION_ISSUED` (actor,
  organisation, invitation identifier, invited email) and `INVITATION_ACCEPTED`
  (actor, organisation, invitation identifier, accepted email, and the invited
  email when it differs). No custom audit handler and no ad-hoc logging **MUST** be
  used, and the row is state, not audit. **Implementing these calls is out of scope
  until the framework exists**; the deferral is an accepted exception (§13).
  Revoke and resend are deferred to the invite-management feature (§12.4) and
  their audit events are not defined by 0002.
- **F19** Acceptance **MUST** update the accepting identity's own
  `AuthenticationProfile` in the acceptance transaction: set its email projection to
  the first accepted candidate (F16) and add the organisation pointer,
  idempotently. The pointer is a discovery list; the enabled `UserProfile` remains
  the authority for access. This bounded cross-schema write is the only write to
  the platform schema; its structure is unchanged.
- **F20** When acceptance creates a new membership (`UserProfile` absent), the role
  granted **MUST** be the row's role and **MUST NOT** be a `PFM_*` role. In this
  feature it **MUST** be `organisation_owner`. The grant **MUST** be idempotent
  (no duplicate row), and a new grant **MUST** advance the organisation's `updated`
  in the same transaction; the advance **MUST** be a targeted update that does not
  load the aggregate, so concurrent acceptances into one organisation do not
  contend on the version or surface a 409.
- **F21** `OrganisationIdentityProvider` **MUST** gain
  `inviteEmailMatchEnforcement` (enum, not null, default `EXACT`),
  `emailClaimPreferenceOrder` (required ordered claim names, not null, no default)
  and `inviteEmailPattern` (a full-string regular expression, not null,
  default empty, used only by `PATTERN`), set when the provider is created from the
  initialisation document and validated there: `emailClaimPreferenceOrder` is
  required, non-empty and rejected with an error when absent or blank (no
  defaulting); the regex compiler accepts the pattern, it is length-bounded,
  it matches the whole candidate (Kotlin `matches`), and a pattern that does not
  compile or would run unbounded **MUST** be a creation error for that provider, not
  a boot failure for the other organisations. The column additions **MUST** be
  additive so an older version ignores them and existing rows remain valid;
  `emailClaimPreferenceOrder` is required for newly created providers and has no
  service fallback. This feature **MUST NOT**
  add an organisation setting for the policy and **MUST NOT** add a
  provider-management surface.
- **F22** Acceptance changes an access fact and, when the authorisation cache
  exists, **MUST** invalidate the affected identity's entry (ADR-0054). Issuing an
  invitation changes no access fact and **MUST NOT** invalidate; revoking an
  invitation (deferred, §12.4) does not invalidate either.
- **F23** The code **MUST NOT** be stored on the invitation row, **MUST NOT** be
  logged except by the dedicated development-logger diagnostic (F28), and **MUST
  NOT** be
  returned except to the in-process issuer. It **MUST**
  be accepted only in the body of the acceptance operation.
- **F24** The invitation **MUST** have its own permission scope and the matrix in
  §10, so access is resolved by the authorisation model rather than a bespoke check:
  an organisation owner resolves to STEWARD, a system identity holding the new
  system-only `ORG_INVITEE` role resolves to OWNER (the acceptance path), and
  AFFILIATED/NONE have no permission. The permission map enhancement/extension is
  in scope for this feature. `ORG_INVITEE` is introduced by this feature. It
  **MUST NOT** be exposed by a public read or list endpoint.
- **F25** The new table **MUST** be created by a forward-only additive migration
  generated from the model (ADR-0067) and applied to every organisation schema, and
  the three provider columns **MUST** be added by the same additive process so
  existing rows remain valid and an older version ignores them; the service
  applies no default to `emailClaimPreferenceOrder` and requires an explicit value
  on creation; the platform schema's structure **MUST NOT** change.
- **F26** The `UserProfile` rules are:
  - when no `UserProfile` exists, acceptance **MUST** create it enabled and grant
    the invited role;
  - when an enabled `UserProfile` already exists, the person already has access:
    acceptance consumes the invitation normally but creates or changes no
    `UserProfile`, role or `AuthenticationProfile` organisation pointer;
  - when a `UserProfile` exists and is disabled, acceptance **MUST** reject without
    consuming the invitation (the row remains `PENDING`, so the same token works
    after the profile is re-enabled) and **MUST NOT** enable it. After the code and
    identity are verified, the refusal **MUST** tell the person that the invitation
    is valid but their membership is disabled, distinct from the Error outcome for
    unacceptable codes. Re-enabling is a separate administrative action, never an
    invitation (Appendix B Q4);
  - acceptance **MUST NOT** admit into a disabled organisation (Error outcome);
  - issuance **MUST NOT** create an invitation for an email that resolves to an
    identity holding a disabled `UserProfile` in the organisation; it **MUST** fail
    with a clear error and create no invitation. Issuing for an identity already
    holding an enabled `UserProfile` is a no-op and creates no invitation.
- **F27** A **`PlatformSPI`** **MUST** be defined as a non-reactive provider
  interface, supplied as a Quarkus bean constructed and initialised by the platform
  extension at start-up (not a typical Java factory), together with a **SmallRye
  config source** for the properties it supplies. The provider interface and its
  operations are recorded in Appendix A. This feature uses the crypto provider
  only. There **MUST NOT** be a
  general key retrieval, and the invitation key **MUST NOT** be returned at all.
  The **session** and **credential-vault** keys are envelope keys: the session key
  is unlocked once at start-up, the organisation vault key per organisation; the
  vault envelope uses **one** platform key (`hamoni.core.vault-envelope`) and
  per-organisation data keys wrapped by it; an optional scope parameter is a later
  additive change. The invitation key is operational. `usage` **MUST** be a typed
  `KeyUsage` value `(component, usage)` with `Component` fixed to `CORE` or
  `PLUGIN`, serialised as `hamoni.<component>.<usage>`; the platform usages are
  fixed constants (`hamoni.core.session`, `hamoni.core.invite-code`,
  `hamoni.core.vault-envelope`), and a plugin usage is added only through a
  validated factory, so a caller never passes arbitrary text and the serialised
  code is stable. `type` **MUST** be the fixed `KeyType` enum (`SYMMETRIC`,
  `ASYMMETRIC`, `HMAC`). Key creation is **CORE-only** in this feature: a `PLUGIN`
  usage is reserved but refused until a governed, organisation-scoped capability
  exists. The provider **MUST** store key material encrypted and shared, and
  **MUST** handle concurrent first creation so two instances cannot create
  different keys; KMS envelope encryption is the AWS shortcut. Every operation that
  does work **MUST** be reactive and return `Uni`; the SPI bean's accessors
  **MUST NOT** do work. The config source **MUST** supply the one platform session
  key and any other platform config the application needs at start-up, resolved
  from the provider. The Quarkus secrets it supplies are
  `quarkus.http.auth.session.encryption.key` and
  `quarkus.oidc.token-state-manager.encryption-secret`, both from that one session
  key (`hamoni.core.session`), because both protect browser session/token state.
  The same key is used by every provider, including the AWS provider. The key
  cannot be changed at runtime, only by a restart; because Quarkus needs the actual
  value, it is treated as potentially compromised in memory and the deployment
  **MUST** restart at least weekly to enforce rotation and generate a new key. The
  bootstrap contribution (HTTPS certificates, database and messaging connections)
  is supplied through the same source. The `dev` provider **MUST** generate
  in-memory keys. The contract is settled at this shape; it is packaged by F27a.
  The interface code, the `dev` provider's in-memory key store, the config-source
  registration and the first-creation concurrency are implementation detail for
  the build; the AWS provider's KMS calls belong to the deployment.
- **F27a** The platform SPI **MUST** be packaged as Quarkus extensions directly
  under `extension/` (ADR-0068; ADR-0073, proposed in §14), named per
  `extension/AGENTS.md` as `<group>-<capability>` with the extension group
  `platform` (no hyphen): the SPI extension is `platform-spi` and the provider
  extension pairs are `platform-dev`, `platform-docker`, `platform-aws-eks` and
  `platform-aws-ec2`. No `extension/platform/` grouping directory is introduced.
  The SPI **MUST** be a minimal extension carrying the interfaces and a
  `PlatformProviderBuildItem`, with no provider of its own. Each provider **MUST**
  be its own extension pair — this feature delivers `platform-dev`; the cloud and
  container providers are later — that depends on the SPI extension and **MUST
  NOT** depend on `common/`. Cloud SDK types **MUST** stay inside the provider
  extensions (or a shared library inside the extension tree); the SPI **MUST NOT**
  expose a cloud type. Each provider's deployment module **MUST** be gated by its
  own `hamoni.platform.<name>` build property and produce the build item plus a
  synthetic `PlatformSPI` bean registered through its recorder, and the SPI
  extension's build step **MUST** fail unless exactly one provider is active. The
  `dev` provider **MUST** be active in the `dev` and `test` profiles so the
  exactly-one-provider build check passes in tests. The `dev` provider (the
  development-mode Java process) and the `docker` provider (a fully built container)
  **MUST** be separate extensions.
- **F28** The issuance path **MAY** emit an issued invitation code as a TRACE-level
  message through a **dedicated development logger** in the top-level `dev`
  category namespace; it **MUST NOT** be logged at any other level or through any
  other logger, and no separate development bean or table-reading dumper exists.
  The logging configuration **MUST** attach a separate handler to the `dev`
  category with parent handlers disabled (not additive into the root logger), set
  the base level for all `dev.*` loggers to `OFF` in every profile (production
  entirely muted), set the build-time minimum level to permit `TRACE`, and enable
  the category at `TRACE` with its dedicated handler in the `dev` profile.
  `createOrganisation` keeps its `Uni<Organisation>` return and no code is carried
  on the organisation. This is the accepted exception to CODING-STANDARDS §7 and
  §14 recorded in §13/§14.
- **F29** Acceptance **MUST** resolve the accepting identity's OIDC issuer to an
  enabled `OrganisationIdentityProvider` of the inviting organisation, or to an
  allowed public sign-in method, and use that provider's acceptance policy (F16).
  The authenticating provider is already known from the identity/session and the
  identity-provider index maps it to the organisation. For a public method with no
  row in the inviting organisation, the policy **MUST** be resolved from the
  default organisation's provider record; if no record exists in either, the
  outcome **MUST** be the Error outcome. The default organisation's
  provider record therefore governs acceptance in any other organisation for that
  public method. The resolution is a `SecurityHelpers` helper sharing the provider
  merge used for the sign-in methods. The email match is not a substitute for this
  check.
- **F30** The acceptance helper **MUST** establish the tenant for the organisation
  in the verified `sub` and **MUST** assert that the tenant it establishes is that
  organisation, failing closed (Error outcome) if it is not. The
  routing-context tenant is not used.

### 8.2 Non-functional requirements

- **N1** The feature **MUST** be reactive end to end and **MUST NOT** block an
  input/output thread (ADR-0032, ADR-0033, ADR-0034). The MAC comparison is short
  CPU work; a provider call that is remote **MUST** be reactive and **MUST NOT** be
  awaited on a blocking path.
- **N2** Code verification **MUST** complete before any database access or
  transaction, so an unverifiable code costs no query and cannot touch a schema.
  No remote provider call (HMAC or verify) **MUST** sit inside a database
  transaction (CODING-STANDARDS §10).
- **N3** The feature **MUST NOT** log the code, the HMAC key, the invitation email
  at informational level, or any session material (CODING-STANDARDS §4, §14). The
  only exception is the dedicated development-logger diagnostic (F28).
- **N4** No secret, key or token **MUST** appear in the repository, a test fixture
  with a real value, or a log. Test key material **MUST** be generated in-process
  and ephemeral.
- **N5** The JWS construction and claim handling **MUST** use
  `io.quarkus:quarkus-smallrye-jwt-build`, as the user directed, declared in
  `gradle/libs.versions.toml` (ADR-0002). The library builds the header and claims
  content; it is **not** given the invite key. The platform assembles the compact
  string with the provider's MAC (F6, F27). Adding it **MUST NOT** change the
  existing OIDC and session authentication, and the sign-in flows **MUST** be
  re-tested. The full `quarkus-smallrye-jwt` authentication extension is not added
  by this feature.
- **N6** The login path changes only in claim handling: the name, family-name and
  given-name projection and the login outcome **MUST** remain unchanged, and the
  sign-in flows **MUST** be re-tested.
- **N7** The platform SPI's operations **MUST** be reactive (ADR-0032), and the
  request path **MUST NOT** perform an unbounded scan.
- **N8** The config source **MUST** supply the one platform session key to both
  `quarkus.http.auth.session.encryption.key` and
  `quarkus.oidc.token-state-manager.encryption-secret` from the same key, because
  both encrypt browser session/token state and Quarkus requires the actual value.
  The key **MUST** be treated as potentially compromised in memory; it cannot be
  changed at runtime, only by a restart, and the deployment **MUST** restart at
  least weekly to enforce rotation and generate a new key. Sticky sessions cover
  rolling upgrades between restarts.
- **N9** Isolation **MUST** remain by schema (ADR-0052): a code for one organisation
  **MUST NOT** read or write another organisation, and the only cross-schema writes
  are the accepting identity's own `AuthenticationProfile` — its email projection
  and its organisation pointer (F19). The platform schema's structure is unchanged.
- **N10** Migrations **MUST** be additive and safe under a rolling deployment
  (ADR-0058); the new table and the three provider columns **MUST** be ignored
  cleanly by an older version, and the provider fields **MUST** carry defaults so
  existing rows stay valid.
- **N11** The Error outcome **MUST NOT** be distinguishable by status,
  problem type or message; timing differences **SHOULD** be minimised but are not a
  security claim. Each invalid verification attempt costs a remote provider call;
  rate limiting is deferred (§12.1).
- **N12** Tests **MUST** be deterministic with an injected clock and no sleeps
  (CODING-STANDARDS §16.6).
- **N13** The login OIDC configuration **MUST** request the claims named in the
  login default order (`email`, `preferred_username`, `proxyAddresses`); that is a
  deployment prerequisite (the per-organisation configuration currently requests no
  scopes).

## 9 · Pre- and post-conditions

- **Pre-conditions (issue):** the organisation is being created by the bootstrap
  initialiser; its schema is migrated; `ownerInvitees` is present, or absent;
  addresses that fail `isValidEmail` are dropped with a warning; the platform SPI
  and invitation key are available.
- **Pre-conditions (accept):** the caller is authenticated and has an enabled
  `AuthenticationProfile`; the invitation HMAC key is available; the code verifies
  cryptographically before any query or transaction; the identity's issuer
  resolves to an enabled provider carrying the acceptance policy (or, for an
  allowed public method, the default organisation's provider record); the
  invitation row exists in the organisation named by the verified `sub`.
- **Post-conditions (issue):** one `PENDING` row per distinct valid address; a code
  exists for the caller and, in the dev profile only, may be emitted as a
  TRACE-level diagnostic through the dedicated development logger; no identity,
  profile or role exists.
- **Post-conditions (accept success):** the row is `ACCEPTED` with
  `accepted_by`/`accepted_at`; a `UserProfile` is created enabled when absent (an
  existing enabled row is a no-op; a disabled row stops the transition and consumes
  nothing); the individual role row exists; the organisation's `updated` advanced
  by a targeted update; the profile email is the accepted candidate and the pointer
  exists, both written in the acceptance transaction; the audit event is defined for
  emission once the framework exists; the response names the organisation once;
  nothing else changed.
- **Post-conditions (accept failure):** acceptance writes no state; the invitation
  is in the state the repository returned (an expired record is `EXPIRED`); one
  Error outcome; no organisation named.
- **Post-conditions (expiry):** the repository applies `PENDING → EXPIRED` when it
  retrieves an expired record, so the returned record is always in its correct
  state; an expired invitation never redeems; no scheduled job exists; retention
  and erasure belong to the later cleanup feature (§12.4).
- **No revoke or resend operation exists in this feature (§12.4).**

## 10 · Security

The general rule is unchanged: every B/C operation is access-checked, and the
organisation is resolved from the header. Acceptance is the **documented
architecture exception** (§13): it is a group A operation whose organisation is
resolved from the verified capability (its tenant established by the helper), and
whose writes are then authorised by the ordinary authoriser under a system
identity.

| Operation | Who may perform it | Basis |
| --- | --- | --- |
| Issue owner invitations | the bootstrap initializer only, inside the organisation's provisioning request | bootstrap document; no HTTP caller; role fixed to `organisation_owner`; audit event defined |
| Accept | any authenticated identity holding a valid code | the code, the invitation row, the provider's acceptance policy and an issuer enabled for the organisation; no organisation header; no `UserProfile` needed |
| Expiry transition (`PENDING → EXPIRED`) | the repository on retrieval | time-based; applied by the repository when the record is read; no job and no endpoint |
| Read or update an invitation | an organisation owner (STEWARD) or the acceptance system identity (`ORG_INVITEE`, OWNER) | resolved by the authoriser; no endpoint is added in this feature; no delete grant |
| Log an issued code | the issuance path; dedicated `dev` logger | TRACE-level through the dedicated development logger; separate handler, non-additive to root; base level OFF in all profiles (production muted), TRACE and handler enabled in `dev`; no separate bean; accepted deviation (§13) |
| Change a provider's acceptance policy | an owner or steward, through a provider-management path | that path does not exist yet; the policy is set at creation from the bootstrap document, and a change must be audited |

- The invitation is the owner of its own record: its permission model is in scope,
  with its own permission scope and the following matrix added to the authorisation
  permission map and relationship resolution.
  `STEWARD` is an organisation owner (in an enabled organisation with an enabled
  `UserProfile`); `OWNER` is a system identity holding the new system-only
  `ORG_INVITEE` role in the acceptance privileged request; `AFFILIATED` and `NONE`
  have no permission. `ORG_INVITEE` is introduced by this feature.

  | Permission \ Role | Steward | Owner | Affiliated | None |
  | --- | --- | --- | --- | --- |
  | Create | Yes | — | — | — |
  | Delete | — (Q25) | — | — | — |
  | Read | Yes | Yes | — | — |
  | Read Full | Yes | Yes | — | — |
  | Update | Yes | Yes | — | — |
  | Update Full | Yes | — | — | — |

  No public endpoint exposes the invitation; the grants serve the service layer
  and the later management surface. No `DELETE` grant is made in this feature;
  whether an owner may delete an invitation is open question Q25 (§12.3).
- The accepting identity's bounded write is **only** its own `UserProfile` (created
  when absent; an existing enabled row is a no-op; a disabled row rejects without
  consuming the invitation), its own individual role row, the invitation row, its own
  `AuthenticationProfile` (its email projection and its organisation pointer), the
  organisation's `updated` (a targeted update not loading the aggregate) and the
  audit event it defines. It **MUST NOT** write another identity, another
  organisation, a platform role, or an organisation setting. The cross-schema write
  is bounded to the accepting identity's own `AuthenticationProfile`; the platform
  schema's structure is unchanged.
- The code is never a credential: it grants no principal, is never accepted by the
  OIDC/session layer, and is never placed in the session credential (ADR-0047,
  ADR-0051).
- The invitation's email and role stay in the row; they are never in the code,
  never in a URL and never logged, except that in the dev profile the dedicated
  development logger may emit a TRACE-level diagnostic. The one disclosure is
  the organisation name in the success response, after authentication, once
  (ADR-0046).
- The Error outcome prevents enumeration of invitations and
  organisations. A valid code presented by an authenticated identity with a
  disabled `UserProfile` returns the distinct membership-disabled refusal; this is
  not an invitation-enumeration surface because the code must first verify and the
  identity is authenticated.
- The acceptance policy is `EXACT` by default on every provider: an invited
  email is the intended recipient. `PATTERN` additionally accepts a known
  identity-email pattern — the Apple relay domains, or a corporate domain — and
  `NONE` makes the code a pure capability without updating the profile
  email; in every mode the divergence is captured by the acceptance audit event
  (F18). The pattern and the claim order are supplied when the provider is created
  from the bootstrap document; the Apple relay-domain values are **not** fixed in
  this spec, and there is no update surface (§12.4).
- The invitation key is dedicated and symmetric, separate from the OIDC provider
  keys, the session key and the credential-vault key, so rotating it does not
  invalidate sessions and rotating the session key does not invalidate live
  invitations (ADR-0047). The crypto provider performs the HMAC and never returns
  the invite key; it is never the session or vault key. The session and
  credential-vault keys are envelope keys and are unlocked for local use; the
  session key is the one supplied through the config source to both
  `quarkus.http.auth.session.encryption.key` and
  `quarkus.oidc.token-state-manager.encryption-secret`, so both browser-session
  secrets share the same key. Because Quarkus needs the actual value, the key is
  treated as potentially compromised in memory; it cannot be changed at runtime,
  only by a restart, and the deployment must restart at least weekly to enforce
  rotation. Rotating the invitation key is a deployment
  action that invalidates every live code, and the organisations re-issue
  (Appendix B Q18).
- CSRF: the endpoint is a state-changing `POST` authenticated by the session
  cookie and accepts only `application/json`, which a cross-site form cannot
  submit; the session cookie's `SameSite` posture is deployment configuration
  (§12.1).

## 11 · Testing scenarios

### 11.1 Positive

- Bootstrap with two distinct `ownerInvitees` creates two `PENDING` invitations
  with role `organisation_owner`, `issued_by` null, a 24-hour expiry and codes
  that verify and carry only the agreed claims; the MAC is computed before the
  insert transaction opens.
- Bootstrap with duplicate addresses (including case/whitespace variants) creates
  one invitation per normalised address.
- An `ownerInvitees` entry that fails `isValidEmail` is dropped with a warning
  through the logging facade, and the organisation still initialises with the
  remaining addresses.
- In the dev profile, each issued code may be emitted as a TRACE-level diagnostic
  through the dedicated development logger; the base level is OFF outside dev so
  no other profile emits it, and the dedicated handler is not additive to root.
- The `dev` provider generates an in-memory HMAC key and the application
  authenticates and verifies a code with it; no key material is in the tree. The
  `dev` provider is active in the test profile, so the exactly-one-provider build
  check passes in tests.
- An invited person with the matching email accepts: `ACCEPTED`, `accepted_by`
  and `accepted_at` set; a `UserProfile` is created enabled when absent; one
  individual owner role row exists; the organisation's `updated` advanced; the
  email projection and the pointer exist; the response returns the organisation
  identifier and name.
- Acceptance for an identity with an existing enabled `UserProfile` is a no-op for
  membership, role and pointer (the invitation is consumed normally).
- Two different identities redeem the same code concurrently: exactly one
  succeeds, the other gets the Error outcome, and exactly one
  `ACCEPTED` row, one profile and one role row exist.
- Two acceptances into the same organisation do not surface a 409: the `updated`
  advance is a targeted update that does not load the aggregate.
- With `NONE` and a different email, acceptance succeeds and the
  divergence is captured by the acceptance audit event definition (F18).
- With `PATTERN`, acceptance succeeds when a candidate equals the invitation email
  or matches the pattern, and fails when none does; an empty pattern matches no
  non-empty candidate and therefore behaves as `EXACT`.
- Acceptance sets `AuthenticationProfile.email` to the matched invitation email
  under `EXACT`, to the first match under `PATTERN`, and does not update it under
  `NONE`.
- The extractor reads the claims in `emailClaimPreferenceOrder`, ignores a missing
  claim, collects every valid candidate from single-valued and multi-valued
  (list, set, array) claims, and matches any of them.
- The match trims and case-folds (` Owner@Example.COM ` matches
  `owner@example.com`) and does **not** strip a `+` tag.
- The login sync keeps a stored email that is still among the claims, even when it
  is not the first valid candidate; it replaces one that is no longer among them
  with the first valid candidate; and it clears the projection when no candidate
  is valid.
- A public sign-in method with no provider row in the inviting organisation resolves
  its acceptance policy from the default organisation's provider record; no record
  in either yields the Error outcome.
- A stale `PENDING` row past its expiry is transitioned to `EXPIRED` by the
  repository when retrieved, and acceptance yields the Error outcome; no job is
  involved.
- A provider created without an explicit policy has `inviteEmailMatchEnforcement`
  `EXACT` and an empty pattern, while `emailClaimPreferenceOrder` is required: an
  absent or blank value is a creation validation error.
- The provider policy is read at acceptance from the provider row, not snapshotted
  onto the invitation: a change to the provider row between issue and acceptance
  changes the outcome.
- The organisation schema has the new `invitation` table, its primary key and its
  `(email, state)` and `(state, expires_at)` indexes after migration; the platform
  schema's structure is unchanged (acceptance writes only the accepting identity's
  own `AuthenticationProfile` and pointer).
- The code for organisation A cannot accept into organisation B.
- The acceptance response contains no code, invitation identifier, email or role.
- The acceptance helper establishes the tenant from the verified `sub` and accepts
  even when the routing-context tenant differs.
- The sign-in path's name, family-name and given-name projection and login outcome
  are unchanged after the claim-handling change.

### 11.2 Negative

- An anonymous call to the acceptance endpoint is refused as unauthenticated.
- A missing or blank code is a boundary validation error.
- An expired row, an expired token, a revoked row, an unknown `jti`, a malformed
  token, a tampered MAC, a changed header (including `alg: none` or an asymmetric
  `alg`), an unsupported `ver`, a non-UUID `sub`/`jti`, and a `sub`
  that does not address the row all yield the **same** Error outcome.
- A retry with an already `ACCEPTED` (spent) code — by the same identity or another
  — yields the Error outcome and makes no change.
- A disabled `UserProfile` after the invitation was sent rejects the valid code with
  the clear membership-disabled refusal, consumes nothing (the invitation remains
  `PENDING`), and the same code succeeds after the profile is re-enabled.
- Issuance for an email resolving to an identity with a disabled `UserProfile`
  fails with a clear error and creates no invitation; issuance for an existing
  enabled `UserProfile` creates no invitation.
- A missing candidate under `EXACT` yields the Error outcome.
- No candidate equal to the invitation under `EXACT`, or none equal to the
  invitation or matching the pattern under `PATTERN`, yields the Error outcome.
- A caller whose OIDC issuer is not an enabled provider of the inviting
  organisation — including an issuer that resolves to no provider row at all —
  yields the Error outcome. A public method with no provider row in the
  inviting organisation and none in the default organisation also yields the
  Error outcome.
- A caller with no enabled `AuthenticationProfile` yields the Error outcome, never a server error.
- A caller whose principal is not a `JsonWebToken` yields the Error outcome, never a server error.
- The tenant established by the helper not equalling the organisation in the
  verified code yields the Error outcome and writes nothing.
- A code issued for another organisation does not read the other organisation's
  rows.
- An invitation `role` of any `PFM_*` value is refused at issue, and any role
  other than `organisation_owner` is refused while that is the only grantable role.
  An issue attempt without the organisation provisioning authorisation is refused.
- A disabled organisation yields the Error outcome; an existing disabled
  `UserProfile` rejects the code without consuming it and acceptance never enables
  a disabled profile (F26).
- The code is never accepted by the OIDC or session layer as a credential.
- An `AFFILIATED` identity has `NONE` on an invitation; a system identity without
  `ORG_INVITEE` has `NONE` and cannot read or update an invitation.
- Outside the dev profile, no log line, problem body or response contains the code,
  and all `dev.*` loggers have base level OFF; the dedicated handler is not
  additive to root; no separate diagnostic bean exists in any profile.
- An Entra `proxyAddresses` value prefixed `SMTP:` is rejected by `isValidEmail`
  and contributes no candidate.
- Concurrent acceptances into one organisation never surface a 409 conflict; each
  either succeeds or yields the Error outcome, with no partial state and
  one `ACCEPTED` row per invitation.
- No endpoint exposes an invitation.
- The crypto provider returns no key material: there is no general key `get` and
  the invitation key is never returned.
- A test key is never read from a committed fixture; the test key material is
  ephemeral.

## 12 · Risks, issues and open questions

### 12.1 Risks

| # | Risk | Impact if it occurs | Probability | Impact |
| --- | --- | --- | --- | --- |
| R1 | Every invalid verification attempt costs a remote provider call (HMAC/verify); rate limiting is deferred (§12.4). | Latency and provider cost on repeated invalid codes. | Medium | Medium |
| R2 | The role grant changes the `Organisation` aggregate's role collection, so acceptance advances the organisation's `updated` for that role change (not because of the invitation entity). An implementation that loads the `Organisation` aggregate to advance `updated` would contend on its version during concurrent acceptances and surface a 409 instead of the Error outcome. | A successful acceptance could fail as a server conflict; the targeted-update requirement (F13, F20) must be honoured. | Low | Medium |
| R3 | Issuance follows organisation creation; a failure after the organisation is committed leaves it `ACTIVE` without invitations and it is not retried. | An organisation exists with no owner invitations until a database or operator repair. | Medium | Medium |
| R4 | The cross-schema write of the accepting identity's `AuthenticationProfile` (email projection and pointer) from an organisation-bound Hibernate Reactive session is unproven and must be proven by a spike before its shape is fixed. The write must stay in the acceptance transaction; a design change (for example materialising pointers from enabled `UserProfile` rows) is the fallback, not a best-effort second step. | A committed acceptance without the pointer leaves a member unable to enter the organisation through the chooser. | Medium | High |
| R5 | A pathological `inviteEmailPattern` regular expression could be slow; the pattern is validated, compiled, length-bounded and full-string at provider creation, and is supplied only by the bootstrap document. | Slow acceptance for that provider; invalid patterns fail provider creation, not the boot. | Low | Medium |
| R6 | `AuthenticationProfile.email` is a last-writer display value: two organisations inviting one identity at different validated addresses keep whichever acceptance ran last. | Display address may be another organisation's accepted address; benign because both are validated candidates, not a per-organisation contact field. | Medium | Low |
| R7 | The login default order (`email`, `preferred_username`, `proxyAddresses`) can replace an address clarified from a claim outside that order; Entra `proxyAddresses` values arrive prefixed `SMTP:` and are rejected by `isValidEmail`. | The clarified address is replaced or cleared on the next sign-in; `proxyAddresses` contributes nothing unless a bounded prefix rule is agreed (Q26, Issue I4). | Medium | Medium |
| R8 | A stale stored profile email is replaced by the first valid candidate at the next sign-in when it is no longer among the claims. | The display address may not be what the person wants; correcting it is provider-side, there is no in-app edit. | Low | Low |
| R9 | The invitation key has no rotation mechanism; a compromise requires replacing the key, invalidating every live code and requiring re-issue by organisations. | Every live invitation stops working; deployment must re-issue. | Low | High |
| R10 | The session key is held in memory as Quarkus needs its actual value, so it is treated as potentially compromised; it can only be changed by a restart, and the deployment must restart at least weekly to enforce rotation and generate a new key. Periodic restarts and sticky sessions cover rolling upgrades between restarts. | A longer-lived key increases exposure from anything reading process memory; without the weekly restart the key outlives the assumed exposure window. | Low | Medium |
| R11 | Adding `quarkus-smallrye-jwt-build` must not change existing OIDC and session authentication; the sign-in flows must be re-tested and the name/family/given projection and login outcome must remain unchanged. | An authentication regression; mitigated by re-tests (N5, N6). | Low | High |
| R12 | The platform SPI, the `platform-spi` extension and the `platform-dev` provider are new build work; first-creation concurrency and the exactly-one-provider build check must be implemented. | Build and boot failure if the SPI or provider packaging is wrong; mitigated by the settled shape (F27, F27a). | Medium | Medium |
| R13 | Pointer duplicates: `authnprofile_organisations` has no unique constraint on `(authnprofile_id, id)`; a concurrent double acceptance by the same identity could insert a duplicate pointer. | Benign duplicate pointer; the `UserProfile` is authoritative and the insert is idempotent by check. | Low | Low |
| R14 | CSRF on the acceptance POST: the endpoint accepts only JSON and returns a non-cached response, but the deployment's session-cookie `SameSite` posture still has to be confirmed. | A cross-site request could reach the operation if the cookie posture is weak; JSON-only mitigates. | Low | Medium |
| R15 | The claims named in the login default order must be present; the per-organisation OIDC configuration currently requests no scopes and a production ID token may omit them. | Enforcement fails closed; the login configuration must request the claims (N13). | Medium | Medium |
| R16 | A machine caller without an enabled `AuthenticationProfile` and email claim is refused, not served; whether machine callers may ever accept is not decided here. | A machine caller gets the Error outcome; mitigated by the enabled-profile precondition. | Low | Low |
| R17 | Rolling upgrade compatibility window remains open (ADR-0058 is Proposed); the new table and three provider columns are additive and an older version must ignore them cleanly; `emailClaimPreferenceOrder` is required for newly created providers. | A rolling deployment could fail if a non-additive change is introduced; mitigated by F21, F25 and N10. | Medium | Medium |
| R18 | Duplicate live invitations: nothing in the database prevents two `PENDING` invitations for the same email issued independently. Bootstrap dedupes and 0002 has no resend operation; a uniqueness constraint is a later decision. | Two live codes for one email if issuance is later exposed beyond bootstrap; not reachable through 0002's bootstrap. | Low | Low |
| R19 | For an allowed public sign-in method with no provider row in the inviting organisation, the default organisation's provider record governs acceptance in any other organisation; changing that record changes acceptance elsewhere. | A policy change in the default organisation affects acceptance into other organisations for that public method; accepted consequence of Q21 and recorded in ADR-0071. | Low | Medium |
| R20 | The dedicated development logger emits the invitation code at TRACE; if its category/handler were misconfigured to be enabled outside dev, codes would be exposed. | Code exposure in logs; mitigated by the `dev` category base level `OFF` in every profile, a separate non-additive handler, and enabling TRACE with that handler only in the `dev` profile (F28, §13). | Low | Medium |
| R21 | The repository's expiry transition is a state write during a read path. A read-only session, a read outside a transaction, or a surrounding transaction that rolls back can undo the `PENDING → EXPIRED` write; the next retrieval reapplies it. | A caller may observe `PENDING` again after a rollback and no durable `EXPIRED` until a read succeeds; the repository must run the transition in a writable transaction and must apply it before returning the record. | Medium | Medium |

### 12.2 Issues

| # | Issue | Impact | Rating |
| --- | --- | --- | --- |
| I1 | The Hamoni audit framework (ADR-0026) does not exist in `common/`, `extension/` or `control-room/control-room`. F18 specifies `INVITATION_ISSUED` and `INVITATION_ACCEPTED` but 0002 does not emit them; no custom handler and no ad-hoc log stand in. The deferral is an accepted exception (§13) and closes when the framework lands. | Audit is defined but not yet emitted. | Medium |
| I2 | There is no identity-provider update path: providers are created only from the bootstrap document and 0002 adds no update surface. The three acceptance-policy fields are creation-only for now; a future provider-management surface controls them and must audit the change. | Apple-style `PATTERN` relay domains and other policy values can only be set at provider creation. | Medium |
| I3 | No production path delivers a code: delivery is out of scope, bootstrap discards the codes and the development diagnostic is development-only. In production no person can accept until the delivery feature lands. | The flow is unusable in production until the delivery feature exists. | Medium |
| I4 | Entra `proxyAddresses` values arrive with the `SMTP:` prefix, which `isValidEmail` rejects; the `proxyAddresses` claim therefore contributes no candidates unless a bounded prefix rule is agreed (Q26). | Entra identities relying on `proxyAddresses` fail closed under `EXACT` and `PATTERN`. | Medium |

### 12.3 Open questions

| # | Question |
| --- | --- |
| Q25 | May an organisation owner delete an invitation record? Recommendation: no `DELETE` grant in this feature (no delete operation exists; invitation history is retained and erasure belongs to the later cleanup feature); settle the management-surface policy when that feature is designed. |
| Q26 | Should the extractor accept a bounded case-insensitive `SMTP:` prefix on `proxyAddresses` values, or reject them as `isValidEmail` does today? Recommendation: reject and record the limitation in this feature, consistent with the settled no-alias/normalisation policy; add a bounded prefix rule only if an Entra organisation needs it. |

### 12.4 Concerns for later features

- **Revoke, resend and the invite-management surface.** Deferred to the invite-management feature; the interface shape is unknown. The state vocabulary keeps `REVOKED` for that feature, but 0002 adds no revoke/resend operation and defines no audit event for them. Resending an invitation later is a **new invitation** (a new row, identifier and expiry); there is no transition from `EXPIRED` or any terminal invitation back to `PENDING`, and the old invitation remains terminal. A future management list must show only the latest invitation per recipient (email) when more than one exists. Whether an owner may delete an invitation is Q25.
- **Retention, erasure and the periodic cleanup.** The invitation row retains the invitee's email after acceptance, revocation and expiry; retention and erasure are part of the later periodic cleanup feature. Expiry-state transitions are not a cleaning job: the repository applies `PENDING → EXPIRED` on retrieval (F15).
- **Email delivery and content.** A sender, template, retries and bounces are a later spec; the 24-hour expiry lives in the invitation email; the organisation is named once after authentication (ADR-0046). Production code delivery is not solved here.
- **The Angular invitation UI feature.** The invitation landing screen, URL capture and replace, the "enter invite code" field and the neutral error surface; its screens are not designed here.
- **The identity-provider management surface.** A later feature to update/reorder the provider policy fields (including Apple relay domains) with permission checks and audit.
- **Re-invite policy and the full role set.** The general re-invite workflow, a general invite-and-grant API and the wider set of invite-grantable roles belong to later features; 0002 grants only `organisation_owner` and defines the existing-enabled/disabled-profile rules in F26.
- **The authorisation cache (ADR-0054).** The cache itself is out of scope; when it exists, acceptance must invalidate the affected identity's entry and add the organisation pointer (F22).
- **The audit framework (ADR-0026).** When it lands, 0002's specified events are emitted through it and its implementation closes the accepted deferral (§13).
- **The credential vault and plugin crypto.** The vault, its cache/rotation, and plugin access to the crypto provider (a governed, organisation-scoped capability with quotas and a kill switch) are later features; the vault is architecture context only.
- **Production platform providers and key provisioning.** `platform-docker`, `platform-aws-eks` and `platform-aws-ec2`, their cloud SDKs, KMS calls, key provisioning, the at-least-weekly session-key restart cycle and the invitation-key rotation runbook are deployment work; runtime refresh without a restart is not possible.

## 13 · Exceptions to the architecture

**Three accepted exceptions.**

**The group A acceptance operation resolves its organisation from the capability
and runs a privileged request for it.** The caller is authenticated but is not yet
a member, so an ordinary B/C request cannot establish the tenant. The only seam is
`SecurityHelpers.acceptInvite(jws)`: its only input is the code; it verifies the
code cryptographically before any query or transaction (MAC in constant time;
`ver`, `exp`), reads the authenticated identity and its claims from the
authenticated principal when it is a `JsonWebToken`, reads the verified `sub`, and
then establishes that organisation's request context from the verified `sub`. The
routing-context tenant is not used. The authenticating provider is already known
from the identity/session and the identity-provider index maps it to the
organisation; there is no issuer column and no tenant-resolver change. Within that
context the writes are authorised by the ordinary authoriser under a system
identity: the invitation has its own permission scope, the organisation owner
resolves to STEWARD, a system identity carrying the new `ORG_INVITEE` role resolves
to OWNER, and AFFILIATED/NONE have no permission (matrix in §10). `ORG_INVITEE` is
introduced by this feature. This is the existing privileged-request mechanism, not
a bypass of the authoriser; the write stays
bounded to the accepting identity's own `UserProfile` (created when absent; an
existing enabled row is a no-op; a disabled row rejects without consuming the
invitation) and
individual role row, the invitation row, its own `AuthenticationProfile` (email
projection and pointer), the organisation's `updated` and the audit event it
defines (F18).

The user accepted the tenant-from-capability shape on **2026-12-09**, provided the
method verifies the JWS first and is passed only the JWS. It is recorded as
ADR-0071 in §14.

**Auditing is specified but not implemented (user decision, 2026-12-09).** The
audit events are defined in F18, but the Hamoni audit framework (ADR-0026) does not
exist. This feature does not emit them, adds no custom handler and no ad-hoc log,
and the omission is a tracked deferral that closes when the framework lands.

**In the dev profile only, the issuance path may emit invitation codes as a
TRACE-level diagnostic through a dedicated development logger (user decision,
2026-12-09; refined 2026-12-28).** No code is logged at any other level or through
any other logger. The logging configuration attaches a separate handler to the
top-level `dev` category with parent handlers disabled (not additive to the root
logger), sets the base level for all `dev.*` loggers to `OFF` in every profile
(production entirely muted), and enables the `dev` category at `TRACE` with its
handler in the `dev` profile. There is no
separate development bean: the code exists only in the issuance return and,
optionally, this diagnostic. The diagnostic uses the logging facade — it does not
write directly to the console (CODING-STANDARDS §1.2) — and is an accepted
deviation from §7 and §14; it exists so the flow can be exercised without a
delivery channel and is removed once delivery makes it unnecessary.

**ADR-0043's access rule is preserved.** This is a new decision (ADR-0069), not an
exception: an invitation is a pending record, and acceptance creates the
membership (`UserProfile`) when absent; the rule that access needs an enabled
provider and a profile is unchanged.

**The authorisation model is implemented code.** Acceptance uses the existing
`PlatformAuthoriser` and the implemented `UserProfile`, `OrganisationRole` and
`AuthenticationProfile` entities; `ORG_INVITEE` and the invitation permission
matrix are introduced by this feature.

### 13.1 Architecture review record

The final architect review (2026-12-14) raised the feedback below, which was not
taken; the resolutions are the user's decisions. Accepted feedback is in the text
and is not recorded here.

| Architect feedback | Resolution |
| --- | --- |
| Acceptance needs a tenant-resolver change; the routing-context tenant would be the platform schema. | **Declined.** The single `SecurityHelpers` method takes only the invite and establishes the tenant from the verified `sub`; the routing-context tenant is irrelevant. No resolver change. |
| The acceptance writes are not authorised; the authorisation model has no system conditions, and `PFM_AUTHENTICATION_PROFILE_ADMIN` would be platform-wide. | **Declined.** F24 is the settled model: the invitation is the owner of its record, an organisation owner is STEWARD, and `ORG_INVITEE` is OWNER on that record; the matrix is in §10. Do not re-litigate. |
| Add an issuer column, or track the issuer on the `SecurityIdentity`, to resolve the provider. | **Declined.** No issuer column. The authenticating provider is known from the identity/session, and the identity-provider index maps it to the organisation; all inside the `SecurityHelpers`. |
| Add `ORG_INVITEE` and the invitation scope by changing the authorisation model. | **Declined.** The invitation model is this feature's; `ORG_INVITEE` and the matrix in §10 are introduced here, on the implemented `PlatformAuthoriser`. |
| Decide invitation-email retention before build. | **Declined.** Retention is part of the later periodic cleanup (§12.4). |

## 14 · Proposed changes to the governing documents

The design proposes; the BA applies the approved changes at the end of planning, so
the build has the context. No governing document is edited during design. These
proposals are for the user's review.

- **ARCHITECTURE-DECISIONS.md**
  - **ADR-0069** — *An invitation is an organisation-scoped pending record; its
    code is a capability.* Preserves ADR-0043's access rule and revocation
    intent; refines ADR-0046 and ADR-0054. Records the row and its fields and
    indexes, no global table, no cross-schema foreign key, the row as the
    authority, the minimal-claim code, the atomic `PENDING → ACCEPTED`
    transition, spent-code rejection and concurrency outcomes, the `UserProfile`
    rules (create when absent; no-op when enabled; reject without consuming when
    disabled), the time-based `PENDING → EXPIRED` transition applied by the
    repository on retrieval, the provider acceptance
    policy (`inviteEmailMatchEnforcement`, `emailClaimPreferenceOrder` required,
    `inviteEmailPattern`) as creation-only with the claim order required and no
    default, and the state vocabulary
    (`PENDING`/`ACCEPTED`/`EXPIRED` written by this feature; `REVOKED` reserved).
    Revoke, resend and
    the invite-management surface are deferred to a later feature; retention and
    erasure belong to the later cleanup. Records that only
    `organisation_owner` is grantable in 0002, that re-invite policy is later, that
    `ORG_INVITEE` is introduced by 0002, and the invitation permission matrix
    (organisation owner STEWARD, system `ORG_INVITEE` OWNER, AFFILIATED/NONE none).
  - **ADR-0070** — *The invitation code is a minimal-claim token authenticated with
    HS256.* Contrasts with ADR-0055 (no issuer at all); refines ADR-0047. Records
    the JWS Compact Serialization, the header (`alg: HS256` only — no `cty`, `kid`
    or `typ`, and the algorithm is never consulted on verify) and the claim set
    (`sub` organisation, `jti`, `iat`, `exp`, `ver`; no `iss`, `aud`, `cty`, key
    identifier, role, email or identity), the one platform-wide HMAC key of at
    least 256 bits, verification that computes HS256 over the received header and
    payload itself, compares the MAC in constant time and parses the payload only
    after the MAC verifies, never selects the algorithm or key from the header, the
    Error outcome, and the rule that the code is never a credential. The
    key is separate from the session, OIDC and vault keys, it is never returned,
    rotation is parked, and the code is not logged outside the dedicated
    development-logger TRACE diagnostic.
  - **ADR-0071** — *Invitation acceptance is a group A operation resolved to its
    organisation by the invitation.* Refines ADR-0049 and ADR-0064. Records the
    endpoint, the organisation resolved from the verified `sub`, the single
    `SecurityHelpers` method taking only the code and doing verification, identity,
    organisation, tenant, provider-policy and delegation, the privileged request
    that establishes that tenant and runs the writes under the authoriser, the
    narrow exception to "group A is outside tenant resolution", the bounded write,
    the audit, and that the authenticating provider is known from the
    identity/session with the identity-provider index mapping it to the
    organisation (no issuer column). Records that for an allowed public sign-in
    method with no provider row in the inviting organisation, the default
    organisation's provider record governs acceptance in any organisation; no
    record in either is the Error outcome. Records the new `ORG_INVITEE`
    system role and that the invitation has its own permission scope (owner STEWARD,
    `ORG_INVITEE` OWNER, AFFILIATED/NONE none; matrix in §10).
  - **ADR-0072** — *Platform capabilities are supplied through a `PlatformSPI`;
    asymmetric key material never enters the application.* Records the SPI as a
    non-reactive provider interface supplied as a Quarkus bean constructed and
    initialised by the platform extension at start-up (not a typical Java factory),
    with the provider interface reference in Appendix A; the SPI-defined storage
    capability is not in scope for this feature. Records the SmallRye config source
    supplying the one platform session key to both
    `quarkus.http.auth.session.encryption.key` and
    `quarkus.oidc.token-state-manager.encryption-secret` (the same key for both
    browser-session secrets), and other platform properties at start-up; the
    credential vault is common code over encrypted organisation-schema storage.
    Records that the invitation code is the first use
    and is symmetric (HS256), that **operational** keys (the invite key) are used
    only inside the provider and never returned while **envelope** keys (the
    session and vault keys) are unlocked for local use, that the session key is held
    in memory and treated as potentially compromised, cannot be changed at runtime
    and is rotated by a restart at least weekly, that asymmetric private key
    material never enters the application, that key material is stored encrypted
    and shared with concurrency-safe first creation, that key creation is core-only
    with `PLUGIN` reserved and refused, and that a `dev` provider supplies
    in-memory keys. **Obeys ADR-0032** rather than refining it; refines ADR-0003,
    ADR-0047 and ADR-0068.
  - **ADR-0073** — *Platform providers are Quarkus extensions, one image per
    platform.* Records the layout directly under `extension/`: the extension group
    is `platform` (no hyphen), the SPI extension is `platform-spi` (minimal,
    interfaces and a `PlatformProviderBuildItem`, no provider) and the provider
    extension pairs are `platform-dev`, `platform-docker`, `platform-aws-eks` and
    `platform-aws-ec2` — named `<group>-<capability>` per `extension/AGENTS.md`;
    each provider depends on the SPI and never on `common`; cloud SDKs are confined
    to the provider extensions or a shared library inside the extension tree; the
    SPI has no cloud types. No `extension/platform/` grouping directory is
    introduced. Each provider's deployment module, gated by its own
    `hamoni.platform.<name>` build property, produces the build item and registers
    the `PlatformSPI` synthetic bean through a recorder; the SPI extension's build
    step fails unless exactly one provider is active. The `dev` provider is active
    in the `dev` and `test` profiles so the exactly-one-provider build check passes
    in tests. The devmode provider is a separate extension from the docker
    provider. Refines ADR-0003, ADR-0068 and ADR-0072.
  - **ADR-0066 refinement** — add a refinement (or a new record refining ADR-0066)
    for the **bounded cross-schema write**: the permitted cross-schema path is
    currently a *read*; this feature needs a write from the organisation-scoped
    acceptance transaction to the accepting identity's own `AuthenticationProfile`
    in the platform schema — its email projection and its organisation pointer —
    bounded to the accepting identity's own record and addressed by identity UUID.
    The platform schema's structure is unchanged; no other platform row is written.
  - **ADR-0043** — add a note that an invitation is a pending record and
    acceptance creates the membership (`UserProfile`) when absent; the access rule
    (an enabled provider and a profile) stands.
  - **ADR-0046** — add a **Refined by ADR-0069** note: an invitation is a pending
    record and acceptance creates the membership (`UserProfile`) when absent; the
    two-way rule, the organisation named once after authentication, and the absence
    of a decline control are unchanged.
  - **ADR-0054** — wording fix: only **acceptance** changes an access fact and
    invalidates the affected identity's entry; issuing an invitation and revoking
    an invitation do not. Acceptance **adds the organisation pointer**.
- **API-AND-DATABASE.md**
  - §3.1: group A's purpose includes invitation acceptance.
  - **§3.2 and §4.2 — group A wording:** group A requests are outside tenant
    resolution generally, but invitation acceptance is the documented exception:
    it is a group A operation that resolves its organisation from the verified
    capability and establishes that organisation's tenant in the single
    `SecurityHelpers`; it carries no organisation header, and the routing-context
    tenant is irrelevant.
  - §3.3 and §3.4: the acceptance call carries no organisation header; the code is
    a capability, not a credential; it identifies an invitation, not a principal;
    it is never accepted by OIDC and never placed in a session credential; no
    organisation is carried in any credential.
  - **§3.7 — authorisation-cache invalidation:** only acceptance changes an access
    fact and invalidates the affected identity's entry (and adds the organisation
    pointer); issuing and revoking an invitation do not invalidate.
  - new **§3.13 Invitations**: the HS256 claim set (no `iss`, `aud`, `typ` or
    `kid`), the acceptance endpoint/body/response, the organisation named once
    after authentication, the single Error outcome, the public-method
    default-organisation policy resolution, no decline, not reachable
    unauthenticated, bootstrap-only issuance, and that revoke/resend are deferred.
    The frontend capture/replacement and any `Referrer-Policy` are the dependent UI
    feature's; the backend never emits the code in a URL and never logs it outside
    the dedicated development-logger diagnostic.
  - §4.1 and §4.2: the organisation-schema `invitation` table with its fields, primary
    key and `(email, state)` and `(state, expires_at)` indexes; the full state
    vocabulary; the atomic acceptance; no cross-schema foreign key; the platform
    schema's structure is unchanged, but acceptance writes the accepting identity's
    own `AuthenticationProfile` (email projection and organisation pointer) as the
    bounded cross-schema write refining ADR-0066; the invitation permission model
    and `ORG_INVITEE`; the audit events defined for issue/accept only; expiry
    transition time-based and applied by the repository on retrieval; retention and
    erasure a later cleanup;
    and the identity provider's three acceptance-policy fields, set at creation
    (`inviteEmailMatchEnforcement` default `EXACT`, `emailClaimPreferenceOrder`
    required with no default, `inviteEmailPattern` default empty), with no update
    surface and no organisation setting.
  - §4.4: the new table and the three provider columns are additive migrations with
    backwards-compatible defaults; §4.7 records the constrained string state.
  - §5: frontend capture, URL replace and manual entry, and the neutral-error
    rule; no organisation named before authentication; the organisation is named
    once after authentication (ADR-0046); the email content belongs to the delivery
    feature.
  - §6: record the remaining API/database open questions — the owner-delete
    invitation policy (Q25), the `SMTP:` prefix limitation (Q26), invitation
    retention/cleanup, and the identity-provider management surface. The public
    sign-in method policy is resolved (Q21).
- **CODING-STANDARDS.md**
  - §4: a capability code (an invitation code, a download link) is not a
    credential: it is never logged, is stripped from the URL after capture, carries
    the minimum claims, and is never accepted by the OIDC or session layer.
  - **§7 and §14 — the dedicated development-logger TRACE diagnostic:** record as an
    accepted deviation that, in the dev profile only, the issuance path may emit an
    issued invitation code at TRACE level through a dedicated development logger
    (separate category and handler, non-additive to root, with the base level for
    all `dev.*` loggers `OFF` outside dev) using the logging facade; it obeys §1.2
    by using the facade and is never logged through any other logger or at any
    other level. No separate development bean exists.
  - **§10 and §11 — group A wording:** group A requests are outside tenant
    resolution generally, with the documented acceptance exception: the acceptance
    helper establishes the organisation's tenant from the verified capability and
    carries no organisation header.
  - §16: test key material is generated in-process and ephemeral; no real key in a
    fixture.

## Appendix A · Implementation guidance — provider API, enums, constants and documentation

> Recorded from the design conversation of 2026-12-09 to 2026-12-11. It preserves
> the detailed API shape, enum values and documentation agreed for the
> implementation; the implementation approach carries it into code. It adds no
> requirement beyond §8 and §14.

### A.1 `PlatformSPI`

- A non-reactive provider interface supplied as a Quarkus bean constructed and
  initialised by the platform extension at start-up (not a typical Java factory).
  The interface is the reference; this feature uses the crypto provider only.
- `getCryptoProvider(): CryptoProvider`, `getStorageProvider(): StorageProvider`
  (the storage provider is defined by the SPI but is not in scope for this feature).
- Supplied by a Quarkus extension (ADR-0073); the application injects `PlatformSPI`.
- A SmallRye config source supplies the one platform session key (to both
  `quarkus.http.auth.session.encryption.key` and
  `quarkus.oidc.token-state-manager.encryption-secret`) and other platform
  properties at start-up. The session key cannot be changed at runtime; only a
  restart changes it, and the deployment restarts at least weekly to enforce
  rotation and generate a new key.
- The accessors do no work; every operation that does work is reactive (`Uni`).

### A.2 `CryptoProvider`

Signatures (illustrative):

```kotlin
fun hmac(usage: KeyUsage, data: ByteArray, algo: MacAlgorithm): Uni<ByteArray>
fun hmacDigest(usage: KeyUsage, digest: Digest, algo: MacAlgorithm): Uni<ByteArray>
fun encrypt(usage: KeyUsage, data: ByteArray, algo: EncryptionAlgorithm): Uni<ByteArray>
fun decrypt(usage: KeyUsage, data: ByteArray, algo: EncryptionAlgorithm): Uni<ByteArray>
fun sign(usage: KeyUsage, data: ByteArray, algo: SignatureAlgorithm): Uni<ByteArray>
fun signDigest(usage: KeyUsage, digest: Digest, algo: SignatureAlgorithm): Uni<ByteArray>
fun verify(usage: KeyUsage, data: ByteArray, signature: ByteArray, algo: SignatureAlgorithm): Uni<Boolean>
fun verifyDigest(usage: KeyUsage, digest: Digest, signature: ByteArray, algo: SignatureAlgorithm): Uni<Boolean>
fun ensureKey(usage: KeyUsage, type: KeyType): Uni<Unit>
fun createEnvelopedKey(usage: KeyUsage, type: KeyType): Uni<EnvelopedKey>
fun getPublicKey(usage: KeyUsage): Uni<PublicKey>
```

Design notes from the design conversation:

- There is **no general `get`**. A key is never handed back except the envelope
  cases below and `getPublicKey` for asymmetric.
- `hmac(usage, data, algo)`: the algorithm restricts the data length; the caller
  passes bytes, never a domain object (streams are not supported).
- `hmacDigest(usage, digest, algo)`: the caller hashes large data; the algorithm
  fixes the digest length. This is how large JSON Process payloads are handled
  without a 4 KB ceiling.
- `encrypt`/`decrypt`: small values only (the provider limit, about 4 KB); larger
  data uses `createEnvelopedKey` plus local encryption.
- `sign`/`verify`: data-length limited; larger data uses `signDigest`/`verifyDigest`
  (detached signatures).
- `verify` takes the data as well as the signature.
- `ensureKey`: idempotent, concurrency-safe create-if-missing; core-only.
- `createEnvelopedKey`: returns a newly generated plaintext data key and its
  encrypted form (the KMS `GenerateDataKey` shortcut); it is not a retrieval of the
  invite key.
- `getPublicKey`: asymmetric only.
- Over-limit data is rejected, never truncated.
- Operational versus envelope: the invite key is operational and never returned;
  the session and credential-vault keys are envelope and are unlocked.

### A.3 `KeyUsage`, `Component`, `KeyType`

```kotlin
data class KeyUsage(val component: Component, val usage: String) {
    val code: String get() = "hamoni.${component.code}.$usage"
}
enum class Component(val code: String) { CORE("core"), PLUGIN("plugin") }
enum class KeyType { SYMMETRIC, ASYMMETRIC, HMAC }
```

- Fixed core usages: `KeyUsage(CORE, "session")` → `hamoni.core.session`,
  `KeyUsage(CORE, "invite-code")` → `hamoni.core.invite-code`,
  `KeyUsage(CORE, "vault-envelope")` → `hamoni.core.vault-envelope`.
- Plugin usages are created only through a validated factory; the plugin id is
  inside `usage`; the `hamoni.core` namespace is reserved; the serialised code is
  stable and is what is persisted.
- The code is validated (lowercase, dots/hyphens, bounded length); no free text
  crosses the SPI.

### A.4 Invitation token constants

- `alg`: `HS256` (header only; never consulted on verify).
- `ver`: `1`.
- TTL: 24 hours.
- Claims: `sub` (organisation UUID), `jti` (invitation UUID), `iat`, `exp`, `ver`.
- No `iss`, `aud`, `cty`, `kid`, `typ`, email, role or invitee identity.
- Compact serialization: `base64url(header) + "." + base64url(payload) + "." +
  base64url(mac)`; the header is `{"alg":"HS256"}`.
- Verification: compute HS256 over the received header and payload, compare the MAC
  in constant time, parse the payload only after the MAC verifies, and never branch
  on `alg`; check `ver` and `exp` before any query; checking that `sub` addresses an
  existing organisation is a separate database query after cryptographic
  verification; any failure is the Error outcome.
- The compact string's header and claims content is built with
  `io.quarkus:quarkus-smallrye-jwt-build`; the library is never given the invite
  key, and the platform assembles the compact string with the MAC computed by the
  provider.

### A.5 Email-match enums and column documentation (verbatim from the design)

- `inviteEmailMatchEnforcement` — column documentation: "The method of matching the
  invitee recipient email with the email addresses extracted from the OIDC token in
  'emailClaimPreferenceOrder' order. The first valid email becomes the
  AuthenticationProfile.email".
  - `EXACT`: "One of the emails extracted from the OIDC token must match the invite
    recipient email address exactly, post normalisation. If the email does not
    match, the invite process will fail."
  - `PATTERN`: "One of the emails extracted from the OIDC token must match the
    invite recipient email address exactly or the pattern provided. The
    AuthenticationProfile.email will be updated with the first match found. If no
    matches are found, the invite process will fail."
  - `NONE`: "Emails in the OIDC token are not checked against the invite recipient
    email address. No update to AuthenticationProfile.email will be performed".
- `emailClaimPreferenceOrder` — column documentation: "The order in which OIDC
  claims are evaluated for a valid email address". Required, non-empty and no
  default: the initialisation document must state it explicitly; an absent or blank
  value is a creation validation error. Any management UI supplies its own default
  in the form, but the service rejects an unset value.
- `inviteEmailPattern` — column documentation: "A regular expression that must
  match a email extracted from the OIDC claims in 'emailClaimPreferenceOrder'
  order". Default empty string; full-string match required; an empty string fails
  all matches (fail-safe).

Note: the design's `EXACT` description says "post normalisation"; normalisation is
trim and case-fold, with no `+`/alias handling. The design's `PATTERN` description
matches the final rule (equal to the invitation email or the pattern).

### A.6 Key-role rules

- Invite key: platform-wide, HMAC, operational, never returned; the provider
  performs the HMAC; rotation is parked; a compromise means replacement, which
  invalidates live codes.
- Session key: platform-wide, symmetric, envelope, unlocked once at start-up and
  held by the application; the Quarkus secrets
  `quarkus.http.auth.session.encryption.key` and
  `quarkus.oidc.token-state-manager.encryption-secret` both receive this one
  session key (they serve the same browser-session encryption purpose); the value
  is held in memory and treated as potentially compromised; it cannot be changed at
  runtime, only by a restart, and the deployment restarts at least weekly to
  enforce rotation and generate a new key; sticky sessions cover rolling upgrades
  between restarts.
- Credential vault: one platform `hamoni.core.vault-envelope` key; per-organisation
  data keys wrapped by it and stored in the organisation schema; unlocked per
  organisation; no organisation in the unlock; schema isolation is the binding; an
  optional scope parameter is a later additive change; not used by this feature.

### A.7 Packaging and loading

- Quarkus extensions directly under `extension/`, named
  `<group>-<capability>` with extension group `platform` (no hyphen): the minimal
  SPI extension `platform-spi`; provider extension pairs `platform-dev`,
  `platform-docker`, `platform-aws-eks` and `platform-aws-ec2`.
- Each provider depends on the SPI and never on `common/`; cloud SDKs are confined
  to the provider extensions or a shared library inside the extension tree.
- Each provider's deployment module is gated by `hamoni.platform.<name>` and
  produces a `PlatformProviderBuildItem` plus a synthetic `PlatformSPI` bean; the
  SPI extension's build step fails unless exactly one provider is active. The `dev`
  provider is active in the `dev` and `test` profiles so the exactly-one-provider
  check passes in tests.
- `dev` (devmode Java process) is separate from `docker` (fully built container).

## Appendix B · Record of settled decisions (Q1–Q24)

> The user decided Q1–Q12 on **2026-12-09**, and the design conversation of
> **2026-12-09 to 2026-12-11** settled Q13–Q20; Q21–Q24 were settled on
> **2026-12-14**. Each is now a requirement or a named out-of-scope item. This is
> the record of the decisions; the requirements in §8 are the binding text.

| # | Decision | Where it lands |
| --- | --- | --- |
| Q1 | **Delivery is out of scope.** A sender is a later spec and is deliberately not elicited here. In the dev profile only, the issuance path may emit codes as a TRACE-level diagnostic through a dedicated development logger; base level OFF otherwise; no separate bean. | §2, §6.1, F28, §13 |
| Q2 | **The invitation code is authenticated with HS256** (symmetric, because the platform is both signer and verifier; it is smaller and post-quantum acceptable). The invite key is platform-wide, operational and never returned; the provider performs the HMAC. Key generation and custody are settled at the shape level; the `dev` provider's implementation belongs to the build, and the cloud providers to the deployment. No asymmetric key and no `kid` registry endpoint. | §6.1, F6, F27, ADR-0070, ADR-0072 |
| Q3 | **Live read at acceptance**; no snapshot. The policy lives on the identity provider (Q12). | F16 |
| Q4 | **Conservative membership.** A disabled organisation is refused; a disabled `UserProfile` is never enabled by acceptance; re-enabling is an administrative action, never an invitation; only `organisation_owner` is grantable. Existing-enabled profiles are a no-op; issuance to a disabled profile is an error (F26). | F20, F26 |
| Q5 | **Break-glass is out of scope.** Bootstrap is the only issuance; an unusable address warns rather than fails; recovery from an ownerless organisation is a later operator feature. | F3, §12.4 |
| Q6 | **The surface is frontend.** The organisation selector, the code entry and the redirect are the deferred UI feature; what a screen or the invitation email shows is not decided here. | §7 |
| Q7 | **URL hygiene and rate limiting belong to the UI feature and the deployment.** The backend owns one generic outcome, no code in a backend URL, and no logging outside development; rate limiting is deferred. | §8.2, §10, §12.1 |
| Q8 | **`organisation_member` is never a stored grant.** It is derived from an enabled `UserProfile`; acceptance creates the membership, so the invitation grants only the role above it. | F20, §3 |
| Q9 | **No expiry sweep.** The repository applies the time-based `PENDING → EXPIRED` transition on retrieval; no scheduled cleaning job marks expiry. Retention/erasure belongs to the later periodic cleanup. | F15, §6.3, §12.4 |
| Q10 | **The table and the three provider columns are additive**; existing rows remain valid and no new setting key is written, so the `fromCode` hazard does not arise here. `emailClaimPreferenceOrder` is required for newly created providers. | F21, §8.2 |
| Q11 | **The frontend is a dependent future feature.** No screens in this spec. | §2, §7 |
| Q12 | **The acceptance policy is on the identity provider**, not an organisation setting and not a connector type: `inviteEmailMatchEnforcement` (`EXACT`/`PATTERN`/`NONE`), `emailClaimPreferenceOrder` and `inviteEmailPattern`, set at creation from the bootstrap document. The earlier organisation setting `enforceInviteAndOidcEmailMatch` is **removed**; no setting key is added, and there is no provider update surface. | §6.2, F16, F21, §12.2 |
| Q13 | **The token is a JWS in Compact Serialization** whose header carries `alg: HS256` only — no `cty`, `kid` or `typ` — and whose claims are `sub` (organisation), `jti`, `iat`, `exp` and `ver`, with no `iss`, no `aud`, no email, no role and no invitee identity. It is recognised by the endpoint and the MAC. Verification computes HS256 over the received header and payload itself, compares the MAC in constant time, never consults or branches on the header `alg`, and parses the payload only after the MAC verifies, so `alg: none`, an asymmetric value or any other header change fails. | §6.1, §6.3, F5, F7, ADR-0070 |
| Q14 | **The email-match policy is final.** `inviteEmailMatchEnforcement` is `EXACT` (default), `PATTERN` or `NONE`; the extractor reads `emailClaimPreferenceOrder` in order, keeps valid emails, trims and case-folds, and does no `+`/alias normalisation. `EXACT` keeps candidates equal to the invitation email and makes the matched address the projection; `PATTERN` keeps equal or pattern-matching candidates and makes the first match the projection; `NONE` checks nothing and leaves the projection. An empty result is the Error outcome in `EXACT` and `PATTERN`. The pattern is a validated, compiled, bounded full-string regex, empty by default. Apple is `PATTERN` with relay domains supplied at provider creation; the values are not fixed here. | §6.2, §10, F16, F21, ADR-0069 |
| Q15 | **Claims are read from the authenticated principal** when it is a `JsonWebToken`, in the acceptance seam before the privileged request replaces it; any other principal type is the Error outcome, and the `@IdToken` injection is not used for acceptance. Multi-valued claims are handled. `AuthenticationProfile.email` is a **destination**, never an input. The login sync's claim **handling** uses the default order `email`, `preferred_username`, `proxyAddresses`; it runs on the platform schema and does not read the provider's order. The login configuration must request the named claims; that is a deployment prerequisite. | F16, F16a, §12.1 |
| Q16 | **`PlatformSPI` shape is settled**: a non-reactive provider interface supplied as a Quarkus bean constructed and initialised by the platform extension at start-up (not a typical Java factory), plus a SmallRye config source; the defined provider interface and its operations are preserved in Appendix A, with no general key retrieval and the invite key operational and never returned; typed `KeyUsage(component, usage)` with `CORE`/`PLUGIN` and `KeyType`; core-only key creation with `PLUGIN` refused; the session and vault keys envelope and unlocked, with **one** vault-envelope key (`hamoni.core.vault-envelope`) and per-organisation data keys wrapped by it. The credential vault is architecture context and is not used by this feature; the SPI defines storage, which is not part of this scope. The interface code, the `dev` provider's in-memory key handling, the config-source registration and the first-creation concurrency belong to the build; the AWS provider and its KMS calls belong to the deployment. | §2, §6.1, F27, Appendix A, ADR-0072 |
| Q17 | **Provider packaging is settled**: Quarkus extensions directly under `extension/`, named `<group>-<capability>` with extension group `platform` (no hyphen): the minimal SPI extension `platform-spi` and provider pairs `platform-dev`, `platform-docker`, `platform-aws-eks`, `platform-aws-ec2`; each gated by its own `hamoni.platform.<name>` build property, never depending on `common/`, with cloud SDKs confined to the extension tree and the SPI extension's build step refusing zero or more than one active provider. `dev` (devmode Java process) is separate from `docker` (fully built container) and active in the `test` profile too. This feature delivers the SPI and `dev`; the rest are deployment. | §2, §6.1, F27a, ADR-0073 |
| Q18 | **Invitation-key rotation is parked**, and plugin access to the crypto provider is withheld. There is no rotation mechanism in this feature: a compromise means replacing the key, which invalidates every live code, and the organisations re-issue. Plugin crypto waits for a governed, organisation-scoped capability with quotas and a kill switch. | F6, §10, §12.1 |
| Q19 | **Session-key rotation is by restart** (updated 2026-12-28): the platform session key is supplied to both `quarkus.http.auth.session.encryption.key` and `quarkus.oidc.token-state-manager.encryption-secret`; because Quarkus requires the value in memory it is treated as potentially compromised, it cannot be changed at runtime, and the deployment restarts at least weekly to enforce rotation and generate a new key. Sticky sessions cover rolling upgrades; runtime refresh without a restart is not possible. | §8.2 (N8), §12.1 R10 |
| Q20 | **Platform scope confirmations.** Backend only, no screens; audit events specified but not implemented; delivery out of scope with a dev-only TRACE-level diagnostic through a dedicated development logger; no expiry cleaning job (repository transition on retrieval); the identity-provider management surface a later feature; the credential vault not used by this feature; only `organisation_owner` grantable with re-invite policy later; retention part of the later periodic cleanup. | §2, §7, §13, F18, F28 |
| Q21 | **Public sign-in methods may accept an invitation.** For an allowed public method with no row in the inviting organisation, the acceptance policy is resolved from the default organisation's provider record; no record in either is the Error outcome. That default record therefore governs acceptance in any other organisation for that public method. A `SecurityHelpers` helper shares the provider merge used for the sign-in methods. | §6.1, F29, §12.1 |
| Q22 | **The claim order is required explicitly** (corrected 2026-12-28): `emailClaimPreferenceOrder` has no default; the initialisation document must supply a non-empty value and an absent or blank value is rejected by creation validation. A management UI may present a default in its form, but the service requires the value. | §6.2, F21 |
| Q23 | **`quarkus-smallrye-jwt-build` is the JWS dependency.** It builds the header and claims content; the platform assembles the compact string with the provider's MAC; the library never receives the invite key. The full authentication extension is not added now. | §8.2, F6, F27 |
| Q24 | **The login sync reads `@IdToken`.** It is valid at login; all other places, including acceptance, use the principal. | F16, F16a, §12.1 |

**Later settled decisions (after Q24).** Revoke and resend are deferred to the
invite-management feature and this feature adds neither operation; retention is part
of the later periodic cleanup; `ORG_INVITEE` and the invitation permission matrix
belong to this feature; the extension names are `platform-spi`, `platform-dev`,
`platform-docker`, `platform-aws-eks` and `platform-aws-ec2` directly under
`extension/`; the dedicated development-logger TRACE diagnostic uses the logging facade; the
authorisation model is implemented in the codebase and the user's approval of this
spec is not recorded here. On 2026-12-28 the session-key treatment was corrected:
both Quarkus secrets share the one session key, which is held in memory and
rotated by a restart; the deployment restarts at least weekly to enforce rotation and
generate a new key. On 2026-12-28 the
invitation-status model was clarified: `EXPIRED` is part of the state model of
the record; its transition from `PENDING` is time-based (logically on the clock)
and is applied by the repository when the record is retrieved, so a returned record
is always in its correct state; there is no scheduled expiry job; Error is a
processing outcome, not a state; there is no transition from `EXPIRED` or a terminal
status back to `PENDING` — a resend creates a new invitation, and a future
management list shows only the latest per recipient. On 2026-12-28
`emailClaimPreferenceOrder` was corrected to be required with no default: creation
validation rejects absent or blank values; a management UI may present its own
default. Also on 2026-12-28: the acceptance endpoint is `/api/auth/acceptInvite`;
`SecurityHelpers.acceptInvite(jws)` keeps its name; the session key can only change
by restart (at least weekly); the HMAC interface reference lives in Appendix A; the
issuance trace diagnostic uses a dedicated development logger with a separate
non-additive handler, base level OFF in every profile and TRACE with its handler
enabled only in the dev profile; a spent invitation code is rejected on retry; and
the `UserProfile` rules
are as F26 (existing enabled is a no-op; disabled rejects without consuming and
returns the distinct membership-disabled refusal).
