# Build spec — Organisation invitation system

| Field | Value |
| --- | --- |
| Feature | `0002` — Organisation invitation system |
| Spec | `specs/0002-Organisation invitation system-spec.md` |

**Status log.**

| Date/time | Status | Who |
| --- | --- | --- |
| 2026-12-09 12:17 | Draft | Plan lead |
| 2026-12-11 12:38 | Ready for review | Plan lead |
| 2026-12-14 12:53 | Architect review complete | Solution Architect |

## 1 · Feature summary

An organisation can invite a person to join it by email. The invitation is a
**pending record in the inviting organisation's own schema**, carrying the email,
the role to grant, an expiry and a lifecycle state. The invitation code is a
**minimal-claim token authenticated with a symmetric MAC (HS256)** — a capability
— that carries only the organisation, the invitation identifier and the times —
never the email and never the role. The invited person signs in first, then redeems
the code; the record, not the token, is the source of truth.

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
  The defined provider interface is in Appendix A; this feature uses the crypto
  provider only, and the invitation key is internal to it and never readable or
  returned;
- bootstrap issuance from the initialisation document's `ownerInvitees` list as
  organisation owners;
- the bootstrap issue operation only — this feature adds no general issue,
  revoke or resend operation;
- the group A acceptance operation and its `SecurityHelpers.acceptInvite(jws)`
  seam, including the atomic transition, the role grant, the
  `AuthenticationProfile` email projection and organisation pointer, and cache
  invalidation when the cache exists;
- the **audit events** the feature must emit, specified here but not implemented
  until the framework exists (§13);
- the dev-profile output of issued invitation codes (F28);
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
  sender is a later spec and is not elicited here;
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
- no scheduled expiry sweep;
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
an enabled provider and a profile; no profile is created before the person signs
in, and acceptance creates the membership (`UserProfile`) when absent (ADR-0069,
§14).

## 4 · Functional description

An organisation invites a person to join it by email. In this feature the only
invitation source is the bootstrap document: each `ownerInvitees` address becomes
a pending owner invitation when the organisation is created. The invitation code
is delivered out of band (delivery is not built); the person presents it after
signing in, either as a link parameter or by entering it, and the acceptance
operation either joins them to the organisation as its owner or refuses them: the
single Error outcome for an unacceptable code, and a distinct message when the
invitation is valid but the person's membership is disabled (F18, F26).

Sending is **not** part of this feature. Issuance returns the code only to its
in-process caller; a delivery feature (email, template, retries, bounces) is a
later spec and its design is deliberately not elicited here. In production nothing
delivers the code, so no person can accept until the delivery feature lands; that
is recorded as an issue (§12.2, I3), not solved here.

The repository translates a `PENDING` invitation whose `expires_at` has passed to
`EXPIRED` when it retrieves the record, so a record returned by the repository is
always in its current state.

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
- **Invitation status** — the lifecycle state of the invitation record
  (`PENDING`, `ACCEPTED`, `REVOKED`, `EXPIRED`); the states are defined in §6.3.2.
- **Acceptance outcome** — the success response (the organisation identifier and
  name), the membership-disabled refusal (F26), or the **Error** outcome. The
  Error outcome is a processing outcome, not an invitation status: it leaves the
  stored invitation row unchanged, does not distinguish expired, revoked, unknown,
  unverifiable, mismatched or otherwise unacceptable codes, and never names the
  organisation.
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
  invitation is `ACCEPTED` and the outcome is success — or (ii) the user has been
  refused: the single Error outcome for an unacceptable code, or the
  membership-disabled refusal (F26) with the invitation remaining `PENDING`, and
  no other state change. For the second start state, pending invitations exist for
  the valid `ownerInvitees` addresses.

## 6 · Architectural changes

### 6.1 Software architecture

The feature is a small set of classes in `control-room/control-room`, plus the
platform extensions `platform-spi` and `platform-dev` under `extension/`:

- **`Invitation`** — the organisation-schema entity and its repository for the
  invitation record, its states and transitions. The invitation's permission map
  extension is in scope; the matrix is in §10.
- **`InvitationService`** — the internal tenant-scoped service for bootstrap issue
  and acceptance. Acceptance is reachable only through the security seam; its
  writes are authorised under the privileged request that seam establishes (§13).
  Revoke and resend are not operations of this feature.
- **`InvitationCode`** — builds the minimal-claim invitation code and verifies it
  (F5–F7, Appendix A.4), using the platform crypto provider for the HMAC; it never
  receives key material and exposes no decode or peek operation.
- **`PlatformSPI`** — the non-reactive provider interface supplied as a Quarkus
  bean by the platform extension, with its SmallRye config source; its shape,
  operations and packaging are in Appendix A. This feature uses the crypto provider
  only.
- **`SecurityHelpers.acceptInvite(jws)`** — the single acceptance seam. It takes
  only the code, verifies it, resolves the authenticated identity, the inviting
  organisation and its tenant, resolves the provider policy, loads the invitation
  through its repository and delegates to `InvitationService.accept`. The
  authenticating provider is known from the identity/session; the identity-provider
  index maps it to the organisation.
- **`InvitationResource`** — the thin group A resource for the endpoint in §6.4.
- **Bootstrap wiring** — `OrganisationInitialiser` supplies the initialisation
  document's `ownerInvitees` list to the bootstrap issue path. A failed issue is
  reported for that organisation and does not abort the others; recovery from an
  organisation left `ACTIVE` without invitations is a database or operator action.
- **Login claim sync** — the existing sign-in claim handling uses the shared email
  extractor; the name, family-name and given-name projection and the login outcome
  are unchanged.
- **Development diagnostic** — the dedicated development logger in Appendix A.8 is
  used only for the dev-profile output in F28.

The detailed classes and files are in the implementation approach; implementation
guidance moved out of these sections is in Appendix A.

### 6.2 Data models

- **`Invitation`** — organisation schema. One row per issued invitation. Fields:
  `id` (UUID primary key; also the token `jti`), `email` (normalised at issue),
  `role` (the role to grant; a `Role` value stored by its stable code), `state`
  (one of the states in §6.3.2, stored as a constrained string by its stable code,
  API-AND-DATABASE §4.7), `expires_at`, `issued_at`, `issued_by` (identity UUID;
  null for bootstrap), `accepted_by`, `accepted_at`, `revoked_at` (reserved for the
  later invite-management feature; no writer in this feature). It carries no code.
  The table has primary key `id` and indexes on `(email, state)` and
  `(state, expires_at)`; there is no unique constraint on `email`. There is no
  global invitation table and no cross-schema foreign key; the accepting identity
  is held by value (ADR-0052, ADR-0066). The row is the authority for lifecycle and
  role. Its permission model is in §10.
- **`OrganisationIdentityProvider`** — existing entity, three new fields, set when
  the provider is created from the initialisation document; there is no update
  surface:
  - `invite_email_match_enforcement` — enum `EXACT` (default), `PATTERN`, `NONE`;
    not null.
  - `email_claim_preference_order` — required, non-empty ordered claim names; not
    null; no default.
  - `invite_email_pattern` — full-string regular expression, not null, default
    `'^$'`, used only by `PATTERN`.
  The field documentation agreed in design is in Appendix A.5; the matching rules
  are F16.
- **Other existing entities:** `UserProfile`, `OrganisationRole`, `Organisation`,
  and `AuthenticationProfile` / `AuthenticationProfileOrganisation` (the accepting
  identity's email projection and organisation pointer). The `UserProfile` rules
  are F26, and the writes are F20–F21.

### 6.3 State flows

#### 6.3.1 Invitation state diagram

```mermaid
stateDiagram-v2
    [*] --> PENDING : bootstrap issuance
    PENDING --> ACCEPTED : acceptance succeeds
    PENDING --> EXPIRED : expires_at passed
    PENDING --> REVOKED : revoked
    ACCEPTED --> [*]
    EXPIRED --> [*]
    REVOKED --> [*]
```

#### 6.3.2 Invitation states

| State | Meaning | Written by this feature |
| --- | --- | --- |
| `PENDING` | Issued and awaiting acceptance; the record may be redeemed until `expires_at`. | Yes — bootstrap issuance |
| `ACCEPTED` | Terminal; the invitation has been redeemed. | Yes — acceptance |
| `REVOKED` | Terminal; reserved for the later invite-management feature. | No |
| `EXPIRED` | Terminal; `expires_at` has passed. | Yes |

#### 6.3.3 Entry transition: none → `PENDING` (bootstrap issuance)

The condition is the bootstrap document's `ownerInvitees` list when an organisation
is created. Each distinct normalised address that is a valid email address yields
one `PENDING` invitation with role `organisation_owner`, issued now and expiring 24
hours later; invalid addresses are excluded, duplicates collapse, and no other
record is created (F3, F4).

#### 6.3.4 `PENDING` → `ACCEPTED`

The trigger is an authenticated person presenting a verifiable code for an
invitation that is `PENDING` and unexpired. The guards are: the code verifies
cryptographically for the invitation; the accepting identity has an enabled
`AuthenticationProfile`; the claims satisfy the provider's acceptance policy;
the provider is enabled for the inviting organisation (or, for an allowed public
method with no row there, the default organisation's provider record); and the
membership rules of F26 hold. The outcome is `ACCEPTED` with `accepted_by` and
`accepted_at`, and the writes in F13, F20, F21 and F26 take effect in the same
transaction. The requirements are F12–F16, F20–F21, F26 and F29–F30.

#### 6.3.5 `PENDING` → `EXPIRED`

The condition is that `expires_at` has passed. The state is terminal and does not
redeem; there is no transition back to `PENDING` or to `ACCEPTED`.

#### 6.3.6 `PENDING` → `REVOKED`

The condition is revocation. This belongs to the later invite-management feature
and is not performed by this feature (§2, §12.4).

#### 6.3.7 Terminal states and resend

`ACCEPTED`, `EXPIRED` and `REVOKED` are terminal. A later resend is a new
invitation — a new row, identifier and expiry — not a transition from a terminal
state; the old invitation remains terminal. A future management list shows only the
latest invitation per recipient (email) (§12.4).

### 6.4 API contracts

One new endpoint, in group A:

```
POST /api/auth/acceptInvite
Authentication: required (401 when unauthenticated)
Organisation header: not required; if present it is ignored
Request:  application/json   { "code": "<compact JWS>" }
Success:  200 application/json  OrganisationHeader  { "id": "<uuid>", "name": "<organisation name>" }
Failure:  400 application/problem+json  the single Error outcome for unacceptable codes;
          a valid code whose authenticated identity has a disabled `UserProfile` returns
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
- The resource carries the group A documentation annotation, like every other
  group A resource (API-AND-DATABASE §3.1).
- No other API is added: no issue, revoke, resend, list, get or decline operation.
- The endpoint is a `POST` because it changes state; it is never a `GET`.

## 7 · Screens

**None — backend only.**

| Screen | File | Purpose |
| --- | --- | --- |
| none | — | — |

## 8 · Requirements

Requirements use RFC 2119 keywords.

### 8.1 Functional requirements

- **F1** An invitation **MUST** be a record in the inviting organisation's schema
  with the fields and indexes in §6.2, created by a forward-only additive migration
  applied to every organisation schema. There **MUST NOT** be a global invitation
  table, and there **MUST NOT** be a cross-schema foreign key; the accepting
  identity is held by value.
- **F2** The invitation record **MUST** be the authority for lifecycle and role.
  The code **MUST NOT** be treated as the grant.
- **F3** Every `ownerInvitees` entry that is a valid email address **MUST** produce
  one `PENDING` invitation when its organisation is created, with role
  `organisation_owner`, `issued_by` null, `issued_at` now and `expires_at` 24 hours
  later. Addresses **MUST** be normalised (trim and case-fold), duplicates
  collapsed, and invalid addresses excluded with a warning through the logging
  facade without failing the load or boot. A failed issue **MUST** be reported for
  that organisation and **MUST NOT** abort the startup of the others.
- **F4** Issuing an invitation **MUST NOT** create an `AuthenticationProfile`, a
  `UserProfile` or a role row. This feature **MUST NOT** offer a general
  invite-and-grant operation, and **MUST NOT** grant a `PFM_*` role.
- **F5** The invitation code **MUST** be a JWS in **Compact Serialization** — three
  URL-safe base64url parts. Its header **MUST** carry only `alg: HS256`; its
  claims **MUST** be `sub` (the inviting organisation UUID), `jti` (the invitation
  UUID), `iat`, `exp` and `ver`. It **MUST NOT** carry `iss`, `aud`, `cty`, `typ`
  or a key identifier, and **MUST NOT** contain the email, the role or the
  invitee's identity.
- **F6** The code **MUST** be authenticated with **HS256**. There **MUST** be one
  platform-wide invitation key of at least 256 bits, separate from the OIDC
  provider keys, the session key and the credential-vault key, created and used
  through the platform crypto provider. The provider **MUST NOT** return the
  invitation key. Invitation-key rotation is parked (Q18).
- **F7** Verification **MUST** compute HS256 over the received header and payload
  itself, compare the MAC in constant time, and parse the payload only after the
  MAC verifies. It **MUST NOT** select the algorithm or key from the header and
  **MUST NOT** branch on `alg`; any header change, including `alg: none` or an
  asymmetric value, alters the signing input and fails the MAC. Before any database
  query it **MUST** require a supported `ver` and an unexpired `exp` with a bounded
  clock skew. Checking that the verified `sub` addresses an existing organisation
  is a separate check after cryptographic verification.
- **F8** The code **MUST** be a capability only. It **MUST NOT** be a credential
  for any principal and **MUST NOT** be accepted by the OIDC or session layer.
- **F9** This feature **MUST NOT** expose a decode, peek or preview operation. If a
  later feature decodes the code before verification — permitted only to choose the
  organisation's login page — the decoded `sub` **MUST NOT** be trusted for
  anything else, and the organisation **MUST NOT** be named before authentication.
- **F10** Acceptance **MUST** be the group A operation defined in §6.4, requiring no
  organisation header, with a body containing only the code. The organisation
  **MUST** be resolved only from the verified `sub` and the invitation record; the
  routing-context tenant **MUST NOT** be used.
- **F11** A successful acceptance **MUST** return the organisation identifier and
  name once, and **MUST NOT** return the code, the invitation identifier, the email,
  the role or any other invitation data.
- **F12** `SecurityHelpers.acceptInvite(jws)` **MUST** be the only acceptance entry
  point; its only input **MUST** be the code, and the authenticated identity
  **MUST** be read from the injected authentication context, never from an
  argument. The accepting identity **MUST** have an enabled
  `AuthenticationProfile`; absent or disabled is the Error outcome, never a server
  error.
- **F13** Acceptance **MUST** be one atomic conditional `PENDING → ACCEPTED`
  transition in the same transaction as the `UserProfile` handling (F26), the role
  grant (F21), the organisation `updated` advance (F21), the accepting identity's
  `AuthenticationProfile` email projection and organisation pointer (F20), and the
  audit event definition (F19). The pointer write **MUST NOT** be a best-effort
  second step.
- **F14** A second redemption of a code whose invitation is already `ACCEPTED` —
  by the same identity or another — **MUST** fail with the Error outcome and change
  nothing; a concurrent second redemption **MUST** fail safely.
- **F15** An invitation whose `expires_at` has passed **MUST** be `EXPIRED` and
  **MUST NOT** redeem. The code's `exp` **MUST** also be checked (F7). This feature
  **MUST NOT** add a scheduled expiry sweep; retention and erasure belong to a
  later platform cleanup (§12.4).
- **F16** The acceptance policy **MUST** be the three fields on the identity
  provider in §6.2, read live at acceptance from the provider that F29 resolves. The
  extractor **MUST** read the claims in `emailClaimPreferenceOrder`, keep every
  candidate that is a valid email, and normalise each by trimming and case-folding
  (no `+`-tag or alias normalisation). The claims **MUST** be read from the
  authenticated principal when it is a `JsonWebToken`; a principal of another type
  **MUST** yield the Error outcome. Multi-valued claims (string, list, set and array
  forms) **MUST** be handled. `AuthenticationProfile.email` is a **destination**,
  never an input to the check.
  - `EXACT`: candidates are filtered to those equal to the invitation email. An
    empty result **MUST** yield the Error outcome; a non-empty result is accepted
    and the matched invitation email becomes `AuthenticationProfile.email`.
  - `PATTERN`: candidates are filtered to those equal to the invitation email
    **or** matching `inviteEmailPattern` as a full-string match. An empty result
    **MUST** yield the Error outcome; a non-empty result is accepted and its first
    element becomes `AuthenticationProfile.email`.
  - `NONE`: the emails are not checked against the invitation; acceptance **MUST**
    succeed and `AuthenticationProfile.email` **MUST NOT** be updated.
  In every mode the invitation-versus-accepted divergence **MUST** be captured in
  the acceptance audit event (F19). All email-address determination **MUST** use
  this extractor and these normalisation rules; only the ordered claim list differs
  (F17).
- **F17** The login claim sync **MUST** use the extractor and normalisation rules of
  F16 with the default order `email`, `preferred_username`, `proxyAddresses`,
  reading the claims from the injected `@IdToken` (valid at `/api/auth/login`). It
  sets the **initial** `AuthenticationProfile.email` to the first valid candidate.
  On every later sign-in it **MUST** keep the stored email only when it is one of
  the extracted candidates in that default order, otherwise set the first valid
  candidate; when no candidate is valid it **MUST** clear the projection. The
  guarantee is scoped to the login default order (R7, I4). The login OIDC
  configuration **MUST** request the claims named in the default order.
- **F18** Expired, revoked, unknown, unverifiable, mismatched and
  wrong-organisation codes **MUST** all yield one Error outcome, with the same
  status, problem type and message; the outcome **MUST NOT** distinguish the cause
  and **MUST NOT** name or confirm the organisation. This rule does not apply to
  the membership-disabled refusal (F26).
- **F19** The feature **MUST** define these audit events and, once the Hamoni audit
  framework (ADR-0026) exists, emit them through it: `INVITATION_ISSUED` (actor,
  organisation, invitation identifier, invited email) and `INVITATION_ACCEPTED`
  (actor, organisation, invitation identifier, accepted email, and the invited email
  when it differs). No custom audit handler and no ad-hoc logging **MUST** be used;
  the record is state, not audit. **Implementing these calls is out of scope until
  the framework exists**; the deferral is an accepted exception (§13). Revoke and
  resend define no audit event in this feature (§12.4).
- **F20** Acceptance **MUST** update the accepting identity's own
  `AuthenticationProfile` in the acceptance transaction: apply the email projection
  decided by F16 and add the organisation pointer, idempotently. The pointer is a
  discovery list; the enabled `UserProfile` remains the authority for access. This
  bounded cross-schema write is the only write to the platform schema; its
  structure is unchanged.
- **F21** When acceptance creates a new membership (`UserProfile` absent), the role
  granted **MUST** be the row's role and **MUST NOT** be a `PFM_*` role; in this
  feature it **MUST** be `organisation_owner`. The grant **MUST** be idempotent and
  a new grant **MUST** advance the organisation's `updated` in the same
  transaction. Concurrent acceptances into one organisation **MUST NOT** contend on
  the organisation's version (R2).
- **F22** `OrganisationIdentityProvider` **MUST** be created with the three policy
  fields in §6.2 and validate them at creation: an absent or blank
  `emailClaimPreferenceOrder` **MUST** be rejected with an error and no default is
  applied; `inviteEmailPattern` **MUST** compile, be length-bounded, and match the
  whole candidate; a pattern that fails validation **MUST** be a creation error for
  that provider, not a boot failure for other organisations. The three column
  additions **MUST** be additive so an older version ignores them and existing rows
  remain valid. This feature **MUST NOT** add an organisation setting for the
  policy and **MUST NOT** add a provider-management surface.
- **F23** Acceptance changes an access fact and, when the authorisation cache
  exists, **MUST** invalidate the affected identity's entry (ADR-0054). Issuing an
  invitation changes no access fact and **MUST NOT** invalidate; revoking an
  invitation does not invalidate either.
- **F24** The code **MUST NOT** be stored on the invitation row, **MUST NOT** be
  logged except by the dev-profile output (F28), and **MUST NOT** be returned
  except to the in-process issuer. It **MUST** be accepted only in the body of the
  acceptance operation.
- **F25** The invitation **MUST** have its own permission scope and the matrix in
  §10; `ORG_INVITEE` is introduced by this feature. The invitation **MUST NOT** be
  exposed by a public read or list endpoint.
- **F26** The `UserProfile` rules are:
  - when no `UserProfile` exists, acceptance **MUST** create it enabled and grant
    the invited role (F21);
  - when an enabled `UserProfile` already exists, the person already has access:
    acceptance consumes the invitation normally, with no change to membership, role
    or the `AuthenticationProfile` organisation pointer;
  - when a `UserProfile` exists and is disabled, acceptance **MUST** reject without
    consuming the invitation (the row remains `PENDING`, so the same code works
    after the profile is re-enabled) and **MUST NOT** enable it. After the code and
    identity are verified, the refusal **MUST** tell the person that the invitation
    is valid but their membership is disabled, distinct from the Error outcome for
    unacceptable codes. Re-enabling is a separate administrative action, never an
    invitation (Q4);
  - acceptance **MUST NOT** admit into a disabled organisation (Error outcome);
  - issuance **MUST NOT** create an invitation for an email that resolves to an
    identity holding a disabled `UserProfile` in the organisation; it **MUST** fail
    with a clear error and create no invitation. Issuing for an identity already
    holding an enabled `UserProfile` is a no-op and creates no invitation.
- **F27** The platform SPI **MUST** be delivered as the Quarkus extensions in
  Appendix A.7: a minimal `platform-spi` extension supplies `PlatformSPI` as a
  Quarkus bean and makes the build fail unless exactly one platform provider is
  active; each provider extension is gated by its own `hamoni.platform.<name>`
  build property; this feature delivers `platform-spi` and `platform-dev`, and the
  `dev` provider **MUST** be active in the `dev` and `test` profiles. The SPI
  **MUST** expose the crypto provider used by this feature and the SmallRye config
  source supplying the platform configuration in Appendix A.1; the storage provider
  is defined by the SPI but is out of scope for this feature (Appendix A.1–A.2).
- **F28** In the `dev` profile only, an issued invitation code **MUST** be output at
  `TRACE` level through the dedicated development logger in the top-level `dev`
  category; in every other profile all `dev.*` loggers **MUST** be at base level
  `OFF` and the code **MUST NOT** be logged anywhere. The development logger
  **MUST** use a separate handler that is not additive to the root logger, and the
  build-time minimum level for the category **MUST** permit `TRACE`. The code
  **MUST** still be returned only to the in-process issuer; no separate development
  bean or table-reading dumper exists. The implementation configuration is in
  Appendix A.8.
- **F29** Acceptance **MUST** resolve the accepting identity's OIDC issuer to an
  enabled `OrganisationIdentityProvider` of the inviting organisation, or to an
  allowed public sign-in method, and use that provider's acceptance policy (F16).
  For a public method with no row in the inviting organisation, the policy **MUST**
  be resolved from the default organisation's provider record; if no record exists
  in either, the outcome **MUST** be the Error outcome. The default organisation's
  provider record therefore governs acceptance in any other organisation for that
  public method. The email match is not a substitute for this check.
- **F30** The acceptance helper **MUST** establish the tenant for the organisation
  in the verified `sub` and **MUST** assert that the tenant it establishes is that
  organisation, failing closed (Error outcome) if it is not. The routing-context
  tenant is not used (F10).

### 8.2 Non-functional requirements

- **N1** The feature **MUST** be reactive end to end and **MUST NOT** block an
  input/output thread (ADR-0032, ADR-0033, ADR-0034). A remote provider call
  **MUST** be reactive and **MUST NOT** be awaited on a blocking path.
- **N2** Code verification **MUST** complete before any database access, so an
  unverifiable code costs no query and cannot touch a schema. No remote provider
  call (HMAC or verify) **MUST** sit inside a database transaction (CODING-STANDARDS
  §10).
- **N3** The feature **MUST NOT** log the code, the HMAC key, the invitation email
  at informational level, or any session material (CODING-STANDARDS §4, §14). The
  only exception is the dev-profile output in F28.
- **N4** No secret, key or token **MUST** appear in the repository, a test fixture
  with a real value, or a log. Test key material **MUST** be generated in-process
  and ephemeral.
- **N5** The login path changes only in claim handling: the name, family-name and
  given-name projection and the login outcome **MUST** remain unchanged, and the
  sign-in flows **MUST** be re-tested (F17).
- **N6** The platform SPI's operations **MUST** be reactive (ADR-0032), and the
  request path **MUST NOT** perform an unbounded scan.
- **N7** Isolation **MUST** remain by schema (ADR-0052): a code for one organisation
  **MUST NOT** read or write another organisation; the only cross-schema writes are
  those in F20.
- **N8** The Error outcome **MUST NOT** be distinguishable by status, problem type
  or message; timing differences **SHOULD** be minimised but are not a security
  claim. Rate limiting is deferred (Q7).
- **N9** Tests **MUST** be deterministic with an injected clock and no sleeps
  (CODING-STANDARDS §16.6).
- **N10** The platform config source **MUST** supply one session key to both
  `quarkus.http.auth.session.encryption.key` and
  `quarkus.oidc.token-state-manager.encryption-secret`. The key **MUST NOT** be
  changeable at runtime, so rotation is by restart and the deployment **MUST**
  restart at least weekly. The key is held in memory and treated as potentially
  compromised (Appendix A.1, A.6; R10).
- **N11** The JWS header and claims content **MUST** be built with
  `io.quarkus:quarkus-smallrye-jwt-build` (declared in `gradle/libs.versions.toml`,
  ADR-0002); the library **MUST NOT** receive the invitation key; the platform
  assembles the compact string with the MAC computed by the provider (Appendix A.4,
  Q23).

## 9 · Pre- and post-conditions

- **Pre-conditions (issue):** the organisation is being created by the bootstrap
  initialiser; its schema is migrated; `ownerInvitees` is present, or absent; the
  platform SPI and invitation key are available.
- **Pre-conditions (accept):** the caller is authenticated and has an enabled
  `AuthenticationProfile`; the code verifies per F7 before any database access; the
  identity's issuer resolves to an enabled provider carrying the acceptance policy
  (or, for an allowed public method, the default organisation's provider record);
  the invitation exists in the organisation named by the verified `sub`.
- **Post-conditions (issue):** one `PENDING` record per distinct valid address; the
  code is returned to the caller (and in dev surfaced per F28); no identity,
  profile or role exists.
- **Post-conditions (accept success):** the invitation is `ACCEPTED` with
  `accepted_by`/`accepted_at`; the acceptance writes (F13, F20, F21, F26) are
  applied; the response names the organisation once; nothing else changed.
- **Post-conditions (accept failure):** acceptance writes no state; the single
  Error outcome (or the membership-disabled refusal under F26, with the invitation
  still `PENDING`) is returned; no organisation is named.
- **Post-conditions (expiry):** an expired invitation never redeems.
- **No revoke or resend operation exists in this feature.**

## 10 · Security

The general rule is unchanged: every B/C operation is access-checked, and the
organisation is resolved from the header. Acceptance is the **documented
architecture exception** (§13): it is a group A operation whose organisation is
resolved from the verified capability (its tenant established by the helper), and
whose writes are then authorised by the ordinary authoriser under a system
identity.

| Operation | Who may perform it | Basis |
| --- | --- | --- |
| Issue owner invitations | the bootstrap initializer only, inside the organisation's provisioning request | bootstrap document; no HTTP caller; role fixed to `organisation_owner`; audit event defined (F19) |
| Accept | any authenticated identity with an enabled `AuthenticationProfile` and a valid code | the code, the invitation record, the provider's acceptance policy and an enabled provider for the organisation; no organisation header; no `UserProfile` needed |
| Read or update an invitation | an organisation owner (STEWARD) or the acceptance system identity (`ORG_INVITEE`, OWNER) | resolved by the authoriser; the matrix below; no endpoint is added in this feature; no delete grant |
| Change a provider's acceptance policy | an owner or steward, through a provider-management path | that path does not exist yet (I2); the policy is set at creation from the bootstrap document, and a change must be audited |

The invitation **owns its own record**: it has its own permission scope, and its
matrix below is added to the authorisation permission map and relationship
resolution. `STEWARD` is an organisation owner (in an enabled organisation with an
enabled `UserProfile`); `OWNER` is a system identity holding the new system-only
`ORG_INVITEE` role in the acceptance privileged request; `AFFILIATED` and `NONE`
have no permission. `ORG_INVITEE` is introduced by this feature (F25).

| Permission \ Role | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| Create | Yes | — | — | — |
| Delete | — (Q25) | — | — | — |
| Read | Yes | Yes | — | — |
| Read Full | Yes | Yes | — | — |
| Update | Yes | Yes | — | — |
| Update Full | Yes | — | — | — |

No public endpoint exposes the invitation; the grants serve the service layer and
the later management surface. No `DELETE` grant is made in this feature; whether an
owner may delete an invitation is open question Q25 (§12.3).

- Acceptance writes are limited to the accepting identity's own `UserProfile`, its
  own individual role row, the invitation row, its own `AuthenticationProfile`
  (email projection and organisation pointer), the organisation's `updated` and
  the audit event (F13, F20, F21, F26). It **MUST NOT** write another identity,
  another organisation, a platform role, or an organisation setting.
- The Error outcome prevents enumeration of invitations and organisations. A valid
  code presented by an authenticated identity with a disabled `UserProfile` returns
  the membership-disabled refusal; this is not an enumeration surface because the
  code must verify and the identity is authenticated.
- CSRF: the endpoint is a state-changing `POST` authenticated by the session
  cookie and accepts only `application/json`, which a cross-site form cannot
  submit; the session cookie's `SameSite` posture is deployment configuration
  (R14).

## 11 · Testing scenarios

### 11.1 Positive

- Bootstrap with two distinct `ownerInvitees` creates two `PENDING` invitations
  with role `organisation_owner`, `issued_by` null, a 24-hour expiry and codes
  that verify and carry only the claims in F5 (F3, F7, N2).
- Bootstrap with duplicate addresses (including case/whitespace variants) creates
  one invitation per normalised address.
- An `ownerInvitees` entry that fails `isValidEmail` is dropped with a warning
  through the logging facade, and the organisation still initialises with the
  remaining addresses.
- In the dev profile the issued code is emitted at `TRACE` through the dedicated
  development logger; outside dev no profile logs it (F28).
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
- Two acceptances into the same organisation do not conflict on the organisation's
  version (F21, R2).
- With `NONE` and a different email, acceptance succeeds and the
  divergence is captured by the acceptance audit event definition (F19).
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
- An invitation past its expiry is `EXPIRED` and does not redeem (F15).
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
- Outside the dev profile, no log line, problem body or response contains the
  code, and no other logger emits it (F28, N3).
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
| R1 | Every invalid verification attempt costs a remote provider call (HMAC/verify); rate limiting is deferred (Q7). | Latency and provider cost on repeated invalid codes. | Medium | Medium |
| R2 | The role grant changes the `Organisation` aggregate's role collection, so acceptance advances the organisation's `updated` for that role change (not because of the invitation entity). An implementation that loads the `Organisation` aggregate to advance `updated` would contend on its version during concurrent acceptances and surface a 409 instead of the Error outcome. | A successful acceptance could fail as a server conflict; the requirement in F13 and F21 must be honoured. | Low | Medium |
| R3 | Issuance follows organisation creation; a failure after the organisation is committed leaves it `ACTIVE` without invitations and it is not retried. | An organisation exists with no owner invitations until a database or operator repair. | Medium | Medium |
| R4 | The cross-schema write of the accepting identity's `AuthenticationProfile` (email projection and pointer) from an organisation-bound Hibernate Reactive session is unproven and must be proven by a spike before its shape is fixed. The write must stay in the acceptance transaction; a design change (for example materialising pointers from enabled `UserProfile` rows) is the fallback, not a best-effort second step. | A committed acceptance without the pointer leaves a member unable to enter the organisation through the chooser. | Medium | High |
| R5 | A pathological `inviteEmailPattern` regular expression could be slow; the pattern is validated, compiled, length-bounded and full-string at provider creation, and is supplied only by the bootstrap document. | Slow acceptance for that provider; invalid patterns fail provider creation, not the boot. | Low | Medium |
| R6 | `AuthenticationProfile.email` is a last-writer display value: two organisations inviting one identity at different validated addresses keep whichever acceptance ran last. | Display address may be another organisation's accepted address; benign because both are validated candidates, not a per-organisation contact field. | Medium | Low |
| R7 | The login default order (`email`, `preferred_username`, `proxyAddresses`) can replace an address clarified from a claim outside that order; Entra `proxyAddresses` values arrive prefixed `SMTP:` and are rejected by `isValidEmail`. | The clarified address is replaced or cleared on the next sign-in; `proxyAddresses` contributes nothing unless a bounded prefix rule is agreed (Q26, Issue I4). | Medium | Medium |
| R8 | A stale stored profile email is replaced by the first valid candidate at the next sign-in when it is no longer among the claims. | The display address may not be what the person wants; correcting it is provider-side, there is no in-app edit. | Low | Low |
| R9 | The invitation key has no rotation mechanism; a compromise requires replacing the key, invalidating every live code and requiring re-issue by organisations. | Every live invitation stops working; deployment must re-issue. | Low | High |
| R10 | The session key is held in memory as Quarkus needs its actual value, so it is treated as potentially compromised; it can only be changed by a restart, and the deployment must restart at least weekly to enforce rotation and generate a new key. Periodic restarts and sticky sessions cover rolling upgrades between restarts. | A longer-lived key increases exposure from anything reading process memory; without the weekly restart the key outlives the assumed exposure window. | Low | Medium |
| R11 | Adding `quarkus-smallrye-jwt-build` must not change existing OIDC and session authentication; the sign-in flows must be re-tested and the name/family/given projection and login outcome must remain unchanged. | An authentication regression; mitigated by re-tests (N5, N11). | Low | High |
| R12 | The platform SPI, the `platform-spi` extension and the `platform-dev` provider are new build work; first-creation concurrency and the exactly-one-provider build check must be implemented. | Build and boot failure if the SPI or provider packaging is wrong; mitigated by the settled shape (F27). | Medium | Medium |
| R13 | Pointer duplicates: `authnprofile_organisations` has no unique constraint on `(authnprofile_id, id)`; a concurrent double acceptance by the same identity could insert a duplicate pointer. | Benign duplicate pointer; the `UserProfile` is authoritative and the insert is idempotent by check. | Low | Low |
| R14 | CSRF on the acceptance POST: the endpoint accepts only JSON and returns a non-cached response, but the deployment's session-cookie `SameSite` posture still has to be confirmed. | A cross-site request could reach the operation if the cookie posture is weak; JSON-only mitigates. | Low | Medium |
| R15 | The claims named in the login default order must be present; the per-organisation OIDC configuration currently requests no scopes and a production ID token may omit them. | Enforcement fails closed; the login configuration must request the claims (F17). | Medium | Medium |
| R16 | A machine caller without an enabled `AuthenticationProfile` and email claim is refused, not served; whether machine callers may ever accept is not decided here. | A machine caller gets the Error outcome; mitigated by the enabled-profile precondition. | Low | Low |
| R17 | Rolling upgrade compatibility window remains open (ADR-0058 is Proposed); the new table and three provider columns are additive and an older version must ignore them cleanly; `emailClaimPreferenceOrder` is required for newly created providers. | A rolling deployment could fail if a non-additive change is introduced; mitigated by F1 and F22. | Medium | Medium |
| R18 | Duplicate live invitations: nothing in the database prevents two `PENDING` invitations for the same email issued independently. Bootstrap dedupes and 0002 has no resend operation; a uniqueness constraint is a later decision. | Two live codes for one email if issuance is later exposed beyond bootstrap; not reachable through 0002's bootstrap. | Low | Low |
| R19 | For an allowed public sign-in method with no provider row in the inviting organisation, the default organisation's provider record governs acceptance in any other organisation; changing that record changes acceptance elsewhere. | A policy change in the default organisation affects acceptance into other organisations for that public method; accepted consequence of Q21 and recorded in ADR-0071. | Low | Medium |
| R20 | The dedicated development logger emits the invitation code at TRACE; if its category/handler were misconfigured to be enabled outside dev, codes would be exposed. | Code exposure in logs; mitigated by the dev-only output and muted base level in F28 and the exception in §13. | Low | Medium |
| R21 | The repository's expiry transition is a state write during a read path. A read-only session, a read outside a transaction, or a surrounding transaction that rolls back can undo the `PENDING → EXPIRED` write; the next retrieval reapplies it. | A caller may observe `PENDING` again after a rollback and no durable `EXPIRED` until a read succeeds; the repository must run the transition in a writable transaction and must apply it before returning the record. | Medium | Medium |

### 12.2 Issues

| # | Issue | Impact | Rating |
| --- | --- | --- | --- |
| I1 | The Hamoni audit framework (ADR-0026) does not exist in `common/`, `extension/` or `control-room/control-room`. F19 specifies `INVITATION_ISSUED` and `INVITATION_ACCEPTED` but 0002 does not emit them; no custom handler and no ad-hoc log stand in. The deferral is an accepted exception (§13) and closes when the framework lands. | Audit is defined but not yet emitted. | Medium |
| I2 | There is no identity-provider update path: providers are created only from the bootstrap document and 0002 adds no update surface. The three acceptance-policy fields are creation-only for now; a future provider-management surface controls them and must audit the change. | Apple-style `PATTERN` relay domains and other policy values can only be set at provider creation. | Medium |
| I3 | No production path delivers a code: delivery is out of scope, bootstrap discards the codes and the development diagnostic is development-only. In production no person can accept until the delivery feature lands. | The flow is unusable in production until the delivery feature exists. | Medium |
| I4 | Entra `proxyAddresses` values arrive with the `SMTP:` prefix, which `isValidEmail` rejects; the `proxyAddresses` claim therefore contributes no candidates unless a bounded prefix rule is agreed (Q26). | Entra identities relying on `proxyAddresses` fail closed under `EXACT` and `PATTERN`. | Medium |

### 12.3 Open questions

| # | Question |
| --- | --- |
| Q25 | May an organisation owner delete an invitation record? Recommendation: no `DELETE` grant in this feature (no delete operation exists; invitation history is retained and erasure belongs to the later cleanup feature); settle the management-surface policy when that feature is designed. |
| Q26 | Should the extractor accept a bounded case-insensitive `SMTP:` prefix on `proxyAddresses` values, or reject them as `isValidEmail` does today? Recommendation: reject and record the limitation in this feature, consistent with the settled no-alias/normalisation policy; add a bounded prefix rule only if an Entra organisation needs it. |

### 12.4 Concerns for later features

- **Revoke, resend and the invite-management surface.** Deferred to the invite-management feature; the interface shape is unknown. 0002 adds no revoke/resend operation and defines no audit event for them; the state model and resend rule are §6.3. Whether an owner may delete an invitation is Q25.
- **Retention, erasure and the periodic cleanup.** The invitation row retains the invitee's email after acceptance, revocation and expiry; retention and erasure are part of the later periodic cleanup feature. Expiry is not a cleaning job: the time-based transition is F15 and the state model is §6.3.
- **Email delivery and content.** A sender, template, retries and bounces are a later spec; the 24-hour expiry lives in the invitation email; the organisation is named once after authentication (ADR-0046). Production code delivery is not solved here.
- **The Angular invitation UI feature.** The invitation landing screen, URL capture and replace, the "enter invite code" field and the neutral error surface; its screens are not designed here.
- **The identity-provider management surface.** A later feature to update/reorder the provider policy fields (including Apple relay domains) with permission checks and audit.
- **Re-invite policy and the full role set.** The general re-invite workflow, a general invite-and-grant API and the wider set of invite-grantable roles belong to later features; 0002 grants only `organisation_owner` and defines the existing-enabled/disabled-profile rules in F26.
- **The authorisation cache (ADR-0054).** The cache itself is out of scope; when it exists, acceptance must invalidate the affected identity's entry (F23).
- **The audit framework (ADR-0026).** When it lands, 0002's specified events are emitted through it and its implementation closes the accepted deferral (§13).
- **The credential vault and plugin crypto.** The vault, its cache/rotation, and plugin access to the crypto provider (a governed, organisation-scoped capability with quotas and a kill switch) are later features; the vault is architecture context only.
- **Production platform providers and key provisioning.** `platform-docker`, `platform-aws-eks` and `platform-aws-ec2`, their cloud SDKs, KMS calls, key provisioning, the at-least-weekly session-key restart cycle and the invitation-key rotation runbook are deployment work; runtime refresh without a restart is not possible.

## 13 · Exceptions to the architecture

**Three accepted exceptions.**

**The group A acceptance operation resolves its organisation from the capability
and runs a privileged request for it.** The caller is authenticated but is not yet
a member, so an ordinary B/C request cannot establish the tenant. The only seam is
`SecurityHelpers.acceptInvite(jws)`, whose only input is the code. It verifies the
code cryptographically before any query or transaction (F7), reads the
authenticated identity and its claims from the principal when it is a
`JsonWebToken`, reads the verified `sub`, and establishes that organisation's
request context from it. The routing-context tenant is not used. The authenticating
provider is known from the identity/session and the identity-provider index maps it
to the organisation; there is no issuer column and no tenant-resolver change.
Within that context the writes are authorised by the ordinary authoriser under a
system identity, using the invitation's own permission scope and the matrix in §10
(organisation owner STEWARD, system `ORG_INVITEE` OWNER; `ORG_INVITEE` is introduced
by this feature). This is the existing privileged-request mechanism, not a bypass
of the authoriser; the write is bounded to the records in F20 and F26, and the
audit event is defined in F19. The user accepted the tenant-from-capability shape
on **2026-12-09**, provided the method verifies the JWS first and is passed only
the code. It is recorded as ADR-0071 in §14.

**Auditing is specified but not implemented (user decision, 2026-12-09).** The
audit events in F19 are defined, but the Hamoni audit framework (ADR-0026) does not
exist. This feature does not emit them, adds no custom handler and no ad-hoc log;
the omission is a tracked deferral that closes when the framework lands.

**In the dev profile only, the issuance path may emit invitation codes as a
TRACE-level diagnostic through a dedicated development logger (user decision,
2026-12-09; refined 2026-12-28).** The requirement is F28; the technical logging
configuration is Appendix A.8. The diagnostic uses the logging facade and does not
write directly to the console (CODING-STANDARDS §1.2), and is an accepted deviation
from §7 and §14. It exists so the flow can be exercised without a delivery channel
and is removed once delivery makes it unnecessary.

### 13.1 Architecture review record

The final architect review (2026-12-14) raised the feedback below, which was not
taken; the resolutions are the user's decisions. Accepted feedback is in the text
and is not recorded here.

| Architect feedback | Resolution |
| --- | --- |
| Acceptance needs a tenant-resolver change; the routing-context tenant would be the platform schema. | **Declined.** The single `SecurityHelpers` method takes only the invite and establishes the tenant from the verified `sub`; the routing-context tenant is irrelevant. No resolver change. |
| The acceptance writes are not authorised; the authorisation model has no system conditions, and `PFM_AUTHENTICATION_PROFILE_ADMIN` would be platform-wide. | **Declined.** F25 and §10 are the settled model: the invitation is the owner of its record, an organisation owner is STEWARD, and `ORG_INVITEE` is OWNER on that record; the matrix is in §10. Do not re-litigate. |
| Add an issuer column, or track the issuer on the `SecurityIdentity`, to resolve the provider. | **Declined.** No issuer column. The authenticating provider is known from the identity/session, and the identity-provider index maps it to the organisation; all inside the `SecurityHelpers`. |
| Add `ORG_INVITEE` and the invitation scope by changing the authorisation model. | **Declined.** The invitation model is this feature's; `ORG_INVITEE` and the matrix in §10 are introduced here, on the implemented `PlatformAuthoriser`. |
| Decide invitation-email retention before build. | **Declined.** Retention is part of the later periodic cleanup (§12.4). |

## 14 · Proposed changes to the governing documents

The design proposes; the BA applies the approved changes at the end of planning, so
the build has the context. No governing document is edited during design. These
proposals are for the user's review.

- **ARCHITECTURE-DECISIONS.md**
  - **ADR-0069** — *An invitation is an organisation-scoped pending record; its
    code is a capability.* Preserves ADR-0043's access rule and revocation intent;
    refines ADR-0046 and ADR-0054. Records the invitation record model, its state
    model and time-based expiry transition, the `UserProfile` rules, the provider
    acceptance policy, the permission model and `ORG_INVITEE`, and the deferral of
    revoke, resend, retention and erasure (F1–F4, F15–F16, F20–F26, §6.2–§6.3,
    §10, §12.4).
  - **ADR-0070** — *The invitation code is a minimal-claim token authenticated with
    HS256.* Contrasts with ADR-0055; refines ADR-0047. Records the JWS Compact
    Serialization, the header and claim set, the verification rules, the single
    platform-wide HMAC key that is never returned, and that the code is never a
    credential and is not logged outside F28 (F5–F9, F24, F28, Appendix A.4).
  - **ADR-0071** — *Invitation acceptance is a group A operation resolved to its
    organisation by the invitation.* Refines ADR-0049 and ADR-0064. Records the
    endpoint, organisation and tenant establishment from the verified `sub`, the
    provider resolution (including the public-method default record), the
    privileged-request write under the authoriser, the new `ORG_INVITEE` system
    role and the invitation permission scope, and that no issuer column or
    tenant-resolver change is added (F10, F12, F25, F29–F30, §6.4, §10, §13).
  - **ADR-0072** — *Platform capabilities are supplied through a `PlatformSPI`;
    asymmetric key material never enters the application.* Records the Quarkus-bean
    SPI, the SmallRye config source and session-key treatment, operational versus
    envelope keys, core-only key creation, concurrency-safe key storage and the
    `dev` provider's in-memory keys; obeys ADR-0032; refines ADR-0003, ADR-0047 and
    ADR-0068 (F27, N6, N10, Appendix A.1–A.3, A.6).
  - **ADR-0073** — *Platform providers are Quarkus extensions, one image per
    platform.* Records the direct `extension/` layout, extension names and group,
    provider gating and the exactly-one-provider build check, and the `dev`
    provider profiles (F27, Appendix A.7).
  - **ADR-0066 refinement** — add a refinement (or a new record refining ADR-0066)
    for the bounded cross-schema write from the organisation-scoped acceptance
    transaction to the accepting identity's own `AuthenticationProfile` (email
    projection and organisation pointer), addressed by identity UUID; the platform
    schema's structure is unchanged (F20, N7).
  - **ADR-0043** — add a note that an invitation is a pending record and acceptance
    creates the membership (`UserProfile`) when absent; the access rule (an enabled
    provider and a profile) stands (F26).
  - **ADR-0046** — add a **Refined by ADR-0069** note; the two-way rule, naming the
    organisation once after authentication, and the absence of a decline control are
    unchanged (F26, ADR-0069).
  - **ADR-0054** — wording fix: only acceptance changes an access fact and
    invalidates the affected identity's entry (and adds the organisation pointer);
    issuing and revoking an invitation do not (F20, F23).
- **API-AND-DATABASE.md**
  - §3.1: group A's purpose includes invitation acceptance.
  - **§3.2 and §4.2 — group A wording:** record the documented acceptance
    exception — the organisation and tenant are established from the verified
    capability in `SecurityHelpers`; no organisation header; the routing-context
    tenant is irrelevant (F10, F30, §13).
  - §3.3 and §3.4: the acceptance call carries no organisation header; the code is
    a capability, not a credential; it identifies an invitation, not a principal; it
    is never accepted by OIDC and never placed in a session credential; no
    organisation is carried in any credential.
  - **§3.7 — authorisation-cache invalidation:** only acceptance changes an access
    fact and invalidates the affected identity's entry (and adds the organisation
    pointer); issuing and revoking an invitation do not (F20, F23).
  - new **§3.13 Invitations**: the endpoint, body and response; the HS256 claim set;
    the single Error outcome and the membership-disabled refusal; the public-method
    default-organisation policy; the organisation named once after authentication;
    no decline; bootstrap-only issuance; revoke and resend deferred; and the
    dev-profile diagnostic (F5, F10–F11, F18–F19, F28–F29).
  - §4.1 and §4.2: the invitation table and its indexes, the state vocabulary and
    expiry model, no cross-schema foreign key, the bounded cross-schema
    `AuthenticationProfile` write, the invitation permission model and
    `ORG_INVITEE`, the audit events, and the provider policy fields with no update
    surface and no organisation setting (§6.2–§6.3, F1, F20, F22, F25–F26).
  - §4.4 and §4.7: additive migrations with backwards-compatible defaults and
    constrained-string states (F1, F22).
  - §5: frontend capture, URL replace and manual entry, and the neutral-error rule;
    no organisation named before authentication; the organisation named once after
    authentication (ADR-0046); the email content belongs to the delivery feature.
  - §6: record the remaining open questions — owner-delete (Q25), the `SMTP:`
    prefix limitation (Q26), invitation retention/cleanup, and the identity-provider
    management surface; the public sign-in method policy is resolved (Q21).
- **CODING-STANDARDS.md**
  - §4: a capability code (an invitation code, a download link) is not a
    credential: it is never logged, is stripped from the URL after capture, carries
    the minimum claims, and is never accepted by the OIDC or session layer.
  - **§7 and §14 — the dedicated development-logger TRACE diagnostic:** record the
    accepted dev-profile diagnostic deviation in F28 and §13 (technical
    configuration in Appendix A.8): logging facade only, dev profile only, no other
    logger or level, and no separate development bean.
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
  `quarkus.oidc.token-state-manager.encryption-secret`; A.6) and other platform
  properties at start-up.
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

### A.8 Development diagnostic configuration

- In the `dev` profile only, the issuance path emits the issued code at `TRACE`
  through a dedicated development logger in the top-level `dev` category. The
  current implementation uses `ResourceLogger.DEV_LOGGER` with category
  `dev.ai.hamoni.control_room` (`dev` plus the application logger category); a
  dedicated category may be configured explicitly instead.
- Configuration shape (implementation input):
  - a separate named console handler, enabled in `dev` and disabled outside it;
  - `quarkus.log.category."dev".level=OFF` as the base level for all `dev.*`
    loggers in every profile (production muted);
  - `quarkus.log.category."dev".handlers=<dev-handler>`;
  - `quarkus.log.category."dev".use-parent-handlers=false` (not additive to the
    root logger);
  - `quarkus.log.category."dev".min-level=TRACE` (build-time minimum permits
    `TRACE`);
  - `%dev.quarkus.log.category."dev".level=TRACE` enabling the category and its
    handler in the `dev` profile.
- The diagnostic uses the logging facade, never direct console writes, at no other
  level and through no other logger. No separate development bean or table-reading
  dumper exists.

## Appendix B · Record of settled decisions (Q1–Q24)

> The user decided Q1–Q12 on **2026-12-09**, and the design conversation of
> **2026-12-09 to 2026-12-11** settled Q13–Q20; Q21–Q24 were settled on
> **2026-12-14**, with the 2026-12-28 corrections noted below. Each is now a
> requirement or a named out-of-scope item. This is the record of the decisions;
> the requirements in §8 are the binding text.

| # | Decision | Where it lands |
| --- | --- | --- |
| Q1 | **Delivery is out of scope.** A sender is a later spec, not elicited here. In the dev profile only, issuance may emit codes at `TRACE` through the dedicated development logger; no separate bean. | §2, F28, §13, Appendix A.8 |
| Q2 | **The code is authenticated with HS256** (symmetric because the platform is both signer and verifier; compact and post-quantum acceptable). The invite key is platform-wide, operational and never returned; the provider performs the HMAC; the `dev` provider supplies an in-memory key. No asymmetric key and no `kid` registry endpoint. | F6, F27, Appendix A.2–A.6, ADR-0070, ADR-0072 |
| Q3 | **Live read at acceptance; no snapshot.** The policy lives on the identity provider (Q12). | F16, F29 |
| Q4 | **Conservative membership.** A disabled organisation is refused; a disabled `UserProfile` is never enabled by acceptance; re-enabling is administrative, never an invitation; only `organisation_owner` is grantable; existing-enabled is a no-op; issuance to a disabled profile is an error. | F21, F26 |
| Q5 | **Break-glass is out of scope.** Bootstrap is the only issuance; an unusable address warns rather than fails; recovery from an ownerless organisation is a later operator feature. | F3, §12.4 |
| Q6 | **The surface is frontend.** The organisation selector, code entry and redirect are the deferred UI feature; what a screen or the invitation email shows is not decided here. | §2, §7, §12.4 |
| Q7 | **URL hygiene and rate limiting belong to the UI feature and the deployment.** The backend owns one generic outcome, no code in a backend URL, and no logging outside development; rate limiting is deferred. | N3, N8, F18, R1 |
| Q8 | **`organisation_member` is never a stored grant.** It is derived from an enabled `UserProfile`; acceptance creates the membership, so the invitation grants only the role above it. | F21, F26, §3 |
| Q9 | **No expiry sweep.** `EXPIRED` is a state of the record with a time-based transition (the repository statement is in §4); no scheduled cleaning job marks expiry; retention and erasure belong to the later cleanup. | F15, §4, §6.3, §12.4 |
| Q10 | **The table and the three provider columns are additive**; existing rows remain valid and no new setting key is written. `emailClaimPreferenceOrder` is required for newly created providers. | F1, F22 |
| Q11 | **The frontend is a dependent future feature.** No screens in this spec. | §2, §7 |
| Q12 | **The acceptance policy is on the identity provider**, not an organisation setting and not a connector type: `inviteEmailMatchEnforcement`, `emailClaimPreferenceOrder` and `inviteEmailPattern`, set at creation from the bootstrap document. The earlier organisation setting `enforceInviteAndOidcEmailMatch` is **removed**; no setting key is added, and there is no provider update surface. | §6.2, F16, F22, I2 |
| Q13 | **The token is a JWS in Compact Serialization** whose header carries `alg: HS256` only and whose claims are `sub`, `jti`, `iat`, `exp` and `ver`, with no `iss`, `aud`, `cty`, `kid`, `typ`, email, role or identity. Verification computes HS256 over the received header and payload, compares the MAC in constant time, never branches on `alg`, parses the payload only after the MAC verifies, and fails on any header change. | F5, F7, Appendix A.4, ADR-0070 |
| Q14 | **The email-match policy is final.** The extractor reads `emailClaimPreferenceOrder` in order, keeps valid emails, trims and case-folds, and does no `+`/alias normalisation; `EXACT`, `PATTERN` and `NONE` behave as F16 states; an empty result is the Error outcome in `EXACT` and `PATTERN`; the pattern is validated, compiled, bounded, full-string and empty by default. Apple is `PATTERN` with relay domains supplied at provider creation; the values are not fixed here. | §6.2, F16, F22, ADR-0069 |
| Q15 | **Claims are read from the authenticated principal** when it is a `JsonWebToken`, in the acceptance seam before the privileged request replaces it; any other principal type is the Error outcome and `@IdToken` is not used for acceptance. Multi-valued claims are handled; `AuthenticationProfile.email` is a destination, never an input. The login sync uses the default order `email`, `preferred_username`, `proxyAddresses`; it does not read the provider's order, and the login configuration must request the named claims. | F16, F17, R15 |
| Q16 | **`PlatformSPI` shape is settled**: a non-reactive provider interface supplied as a Quarkus bean constructed and initialised by the platform extension at start-up, plus a SmallRye config source; the interface and operations are in Appendix A, with no general key retrieval and the invite key operational and never returned; typed `KeyUsage`/`Component`/`KeyType`; core-only key creation with `PLUGIN` refused; session and vault keys envelope and unlocked; one vault-envelope key with per-organisation data keys. The credential vault is context and is not used by this feature; the SPI-defined storage is not in scope. | §2, §6.1, F27, Appendix A, ADR-0072 |
| Q17 | **Provider packaging is settled**: Quarkus extensions directly under `extension/`, named `<group>-<capability>` with extension group `platform`: `platform-spi` and providers `platform-dev`, `platform-docker`, `platform-aws-eks`, `platform-aws-ec2`; each gated by its own `hamoni.platform.<name>` property, never depending on `common/`; cloud SDKs confined to the extension tree; the SPI build step refuses zero or more than one active provider; `dev` is separate from `docker` and active in `test`. This feature delivers the SPI and `dev`. | §2, F27, Appendix A.7, ADR-0073 |
| Q18 | **Invitation-key rotation is parked**, and plugin access to the crypto provider is withheld. A compromise means replacing the key, which invalidates every live code and requires organisations to re-issue; plugin crypto is a later governed capability. | F6, R9, §12.4 |
| Q19 | **Session-key rotation is by restart** (updated 2026-12-28): one session key is supplied to both Quarkus session secrets; it is held in memory and treated as potentially compromised, cannot be changed at runtime, and the deployment restarts at least weekly to enforce rotation; sticky sessions cover rolling upgrades. | N10, Appendix A.1, A.6, R10 |
| Q20 | **Platform scope confirmations.** Backend only, no screens; audit events specified but not implemented; delivery out of scope with the dev-only diagnostic; no expiry cleaning job; identity-provider management later; credential vault not used; only `organisation_owner` grantable; retention later cleanup. | §2, §7, §12.4, F19, F28 |
| Q21 | **Public sign-in methods may accept an invitation.** For an allowed public method with no row in the inviting organisation, the policy is resolved from the default organisation's provider record; no record in either is the Error outcome; the `SecurityHelpers` helper shares the provider merge used for the sign-in methods. | F29, R19, ADR-0071 |
| Q22 | **The claim order is required explicitly** (corrected 2026-12-28): `emailClaimPreferenceOrder` has no default; the initialisation document must supply a non-empty value and an absent or blank value is rejected by creation validation; a management UI may present its own default in the form. | §6.2, F22 |
| Q23 | **`quarkus-smallrye-jwt-build` is the JWS dependency.** It builds the header and claims content; the platform assembles the compact string with the provider's MAC; the library never receives the invite key; the full authentication extension is not added. | N11, F27, Appendix A.4 |
| Q24 | **The login sync reads `@IdToken`.** It is valid at login; all other places, including acceptance, use the principal. | F16, F17 |

**Later settled decisions (after Q24).** Revoke and resend are deferred to the
invite-management feature; retention belongs to the later periodic cleanup;
`ORG_INVITEE` and the invitation permission matrix belong to this feature; the
extension names and layout are Q17; the development diagnostic uses the logging
facade; and the authorisation model is implemented in the codebase. The
2026-12-28 corrections — the endpoint `/api/auth/acceptInvite`, the seam name
`SecurityHelpers.acceptInvite(jws)`, the invitation state model, the required claim
order, the session-key restart cycle, the HMAC interface placement in Appendix A,
the dedicated development-logger configuration, spent-code rejection and the
`UserProfile` rules — are recorded in F15–F17, F26, F28, N10–N11, §6.4, §13 and
Appendix A; the requirements in §8 are binding.
