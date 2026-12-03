# Build spec — Platform authorisation model

| Field | Value |
| --- | --- |
| Feature | `0001` — Platform authorisation model |
| Spec | `specs/0001-Platform authorisation model-spec.md` |
| State | Approved |
| Created | 2026-11-25 17:06 |
| Approved | 2026-12-03 09:41 |
| Approved by | Tim Hurman <tim.hurman@hamoni.ai> |
| Handed to build |  |
| Plan lead | Plan lead |
| Standards | `CODING-STANDARDS.md`, `ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md` |
| UI reference | `screens/` |
| Screens | none — backend and documentation only |
| Supersedes | none |

## 1 · Feature summary

The authorisation framework is a single `PlatformAuthoriser` bean. Before a
service performs an operation on an object, it calls the authoriser; the
authoriser resolves the principal's **relationship** to the object and reads the
granted **data permission** from an explicit per-entity matrix. This spec defines
the permission and relationship vocabulary, the permitted / not-permitted
outcome, the organisation-access check, and the build-time annotations that
record each entity's attribute scopes.

The permission tables in this spec exist to verify that the annotations are
applied correctly. They are **not** the long-running documentation; that is
generated from the entity annotations.

## 2 · Scope

**In scope**

- the permission and relationship vocabulary;
- the authoriser API (`checkObjectPermission` and the helper functions) and its
  permitted / not-permitted outcome; organisation access is the Organisation
  relationship (§4.5);
- the Organisation and Authentication Profile matrices, as annotation
  verification;
- the attribute-scope annotations and the documentor contract;
- the in-scope entity annotations;
- the requirement that services call the authoriser before an operation.

**Out of scope**

- HTTP and exception handling: the authoriser throws `SecurityException`; how it
  is rendered is elsewhere;
- caching: resolving the relationship is costly because it may query the
  database; the cache design is a later spec;
- provisioning flows, and how a principal or a platform role is assigned;
- SCIM, API keys, the platform-role bootstrap, the default organisation;
- the audit framework;
- the Project, Process and ProcessInstance matrices;
- the owner-delegate team model;
- organisation isolation (ADR-0052, ADR-0066; already implemented);
- row-level authorisation.

## 3 · Relevant ADRs

ADR-0022 (OIDC identity), ADR-0023 (groups and derived roles), ADR-0024
(permission and ownership), ADR-0041 and ADR-0043 (authentication, authorisation
and organisation access), ADR-0047 (stateless backend), ADR-0052 (schema
isolation), ADR-0054 (admission cache), ADR-0056 (identity claims), ADR-0064
(organisation header), ADR-0066 (access-checked identity read). These are
referenced, not restated. The new and changed decisions are proposed in §14.

## 4 · Functional description

### 4.1 Permissions

Six data permissions: `CREATE`, `READ`, `READ_FULL`, `UPDATE`, `UPDATE_FULL`,
`DELETE`. Closed-world: a permission absent from the matrix is not permitted.
`READ` and `UPDATE` are the base grants; `READ_FULL` and `UPDATE_FULL` add the
restricted attributes. The attribute set is defined per entity by the
annotations, not by this document.

### 4.2 Relationships

Four relationships: `STEWARD`, `OWNER`, `AFFILIATED`, `NONE`. The relationship is
evaluated per principal and object; the permission is then read from the explicit
matrix. The general rule (with the per-entity differences in §10) is:

- `STEWARD` — every permission;
- `OWNER` — `READ`, `READ_FULL`, `UPDATE`;
- `AFFILIATED` — `READ`;
- `NONE` — none.

### 4.3 Outcomes

Authorisation has exactly two outcomes: **permitted** (`Uni<Unit>`) and **not
permitted** (a `Uni` failure / `SecurityException`). HTTP handling is out of
scope.

### 4.4 Creation

Creation is checked like any other operation, except that the object identifier
**may be null** (some creations know the key, some do not). Every other check
requires a non-null identifier.

### 4.5 Organisation access

Access to the organisation is the **Organisation relationship**, not a separate
admission method. A principal with an enabled organisation-scoped user profile is
`AFFILIATED`; a named owner is `OWNER`; the Organisation Provisioning role is
`STEWARD`; otherwise `NONE`. A `NONE` relationship is no access. The
organisation-scoped check establishes this relationship first, then the object's
relationship and permission.

### 4.6 Roles

Platform-scoped roles are carried on the `SecurityIdentity.roles`; they are
evaluated once and carried. The per-object relationship is evaluated separately.
How a principal acquires a platform role is out of scope.

### 4.7 Costly relationship resolution

Resolving the relationship can require database calls and is the costly part of a
check. The resolution must be separable so it can be cached; the cache itself is
a later spec.

### 4.8 Attribute-scope annotations

Two build-time annotations record the attribute sets. They are documentation
metadata, not enforcement; the matrix remains authoritative, and the documentor
reads them to generate the attribute documentation and validate the matrix.

- `@PermissionScope(governedBy = <PermissibleEntity>)` — class level, optional.
  Names the `PermissibleEntity` that governs the entity (the surrogate case, for
  example `OrganisationIdentityProvider` → `Organisation`). Absent = the entity
  governs itself when it implements `PermissibleEntity`.
- `@AttributeScope(read = ..., update = ...)` — field level (`@field:`),
  optional. `AccessScope` is `NORMAL` (the base grant), `FULL` (the restricted
  grant) or `NONE` (never on that axis). Both default to `NORMAL`.

### 4.9 Facts and policy

The relationship records a durable fact — who owns or belongs. A setting, flag,
object state or deployment mode changes the **permissions** for a relationship,
never the relationship itself. The relationship changes only when the fact changes
(appointed or removed, joins or leaves, the user profile is revoked, the target no
longer belongs). This keeps the relationship cache structural.

The specific cases:

- **Owner `DELETE` of an organisation** (multi-organisation and self-provisioning):
  a build-time grant, composed into the permission map when the map is constructed
  from the configuration. The relationship stays `OWNER`; there is no runtime
  check.
- **Team settings (multiple)**: settings can adjust the effective Team permission
  set — for example, the membership setting lets a user enumerate the team
  members. The relationship stays as it is; when the setting allows, the effective
  set includes `READ_FULL`. At the extreme it can grant `READ_FULL` even to a
  principal with `NONE` on the Team, but the check still requires organisation
  access (a non-`NONE` Organisation relationship); without that it fails
  completely. The relationship cache is untouched; the augmentation is policy.
  The exact team settings and their scope are multiple and will be detailed in the
  team design.
- **Disabled organisation**: the relationship stays. Entry is refused at the next
  login or session timeout — the OIDC session is short and requires a refresh.
  The authoriser does not change the relationship or the matrix. Mapping the
  session and cache expiry events is out of scope for this spec.
- **Disabled owner profile**: the relationship stays `OWNER` and the matrix keeps
  `READ_FULL`; the login rejects the entry. `AuthenticationProfile.enabled` (a
  platform ban) is distinct from `UserProfile.enabled` (membership): a disabled
  member is `NONE`, while a named owner keeps `OWNER`. An existing session is left
  to timeout; that is out of scope.
- **`PFM_PLATFORM_ADMIN`**: no grant; it is reserved for process-runner
  allocation.
- **AuthenticationProfile peer**: `AFFILIATED` when the tenant is an organisation,
  the caller has a non-`NONE` Organisation relationship, and the target has an
  enabled `UserProfile` in that organisation; the `organisations` pointer is a
  pre-check, not the authority. Self is `OWNER`, the profile administrator is
  `STEWARD`, otherwise `NONE`. The relationship cache key includes the current
  organisation.

## 5 · Start and end states

- **Start:** a service needs to perform an operation on an object.
- **End:** the authorisation check returns permitted (`Uni<Unit>`) or not
  permitted (`Uni` failure). The operation is not necessarily a database
  operation.

## 6 · Architectural changes

### 6.1 Software architecture

Authorisation is one bean, `PlatformAuthoriser`, with the check methods
(`checkObjectPermission` and the helper functions). A
service calls the appropriate check before the operation. The bean resolves the
relationship (the costly part), reads the permission from the explicit matrix,
and returns permitted / not permitted. Platform roles are read from the
`SecurityIdentity`. The relationship resolution is designed to be cacheable; the
cache is a later spec. The detailed class and file changes are in the
implementation plan.

### 6.2 Data models

- **`UserProfile`** — organisation schema; the enabled membership of an identity
  in an organisation. It implements the settings interface for the per-person
  locale components. Its fields, annotations and setting keys are in the
  implementation plan.
- **`OrganisationRole`** — organisation schema; the named owner(s) of an
  organisation. Its fields and annotations are in the implementation plan.
- **`AuthenticationProfile`** — existing. Its attribute scopes are recorded by the
  annotations on its fields (for example `email` is `READ_FULL`).

No new APIs.

### 6.3 State flows

The flow depends on the object and service being checked, not on the API group:

- **Organisation-scoped objects** (Organisation, Team, Project,
  `IdentityProviderIndex`): establish the caller's Organisation relationship —
  non-`NONE` means `AFFILIATED`, `OWNER` or `STEWARD`; `NONE` is not permitted —
  then resolve the object's relationship and read its permission.
- **Self-scoped records** (AuthenticationProfile): evaluate the caller's
  relationship to the record itself — self is `OWNER`, a peer in the same
  organisation is `AFFILIATED`, an administrator is `STEWARD`, otherwise `NONE` —
  and read the permission from the matrix.
- **Platform roles** (for example Organisation Provisioning) are carried on the
  `SecurityIdentity` and may grant access across organisations, but only the
  permissions the matrix records (create and delete, and maybe `READ`, on the
  Organisation).

Row-level authorisation is not part of this framework.

### 6.4 API contracts

No new APIs. Services that perform operations must call the authoriser; the exact
service changes are in the implementation plan.

## 7 · Screens

none. Backend and documentation only.

## 8 · Requirements

Requirements use RFC 2119 keywords.

### 8.1 Functional requirements

- The system **MUST** provide one centralised authoriser; every object check
  **MUST** go through it.
- The permission vocabulary **MUST** be `CREATE`, `READ`, `READ_FULL`, `UPDATE`,
  `UPDATE_FULL`, `DELETE`; the relationship vocabulary **MUST** be `STEWARD`,
  `OWNER`, `AFFILIATED`, `NONE`.
- Permissions **MUST** be closed-world and read from the explicit matrix; the
  implementation **MUST NOT** derive one grant from another.
- The authoriser **MUST** return permitted (`Uni<Unit>`) or not permitted
  (`SecurityException`); HTTP handling is out of scope.
- Creation **MUST** allow a null identifier; every other check **MUST** require a
  non-null identifier.
- Organisation access **MUST** be the Organisation relationship: an enabled user
  profile is `AFFILIATED`, a named owner is `OWNER`, the provisioning role is
  `STEWARD`, otherwise `NONE`. There **MUST NOT** be a separate admission method.
- Platform roles **MUST** be read from the `SecurityIdentity`; role assignment is
  out of scope.
- The relationship resolution **MUST** be separable so it can be cached later.
- The attribute-scope annotations **MUST** be available and applied to the
  in-scope entities; the documentor **MUST** be able to generate the attribute
  documentation from them.
- No new APIs; services **MUST** call the authoriser before an operation.

### 8.2 Non-functional requirements

- The authoriser **MUST** be reactive and non-blocking (ADR-0032, ADR-0033).
- The authoriser **MUST** be stateless; the credential identifies the caller only
  (ADR-0047).
- The authoriser **MUST** use the current tenant for organisation-scoped checks;
  organisation isolation is by schema (ADR-0052, ADR-0064, ADR-0066).
- The authoriser **MUST** use the existing persistence/session style; no new
  persistence mechanism.

## 9 · Pre- and post-conditions

- **Pre-conditions:** the caller is authenticated; for organisation-scoped
  checks, the organisation header is present and the tenant is resolved.
- **Post-conditions:** the check has returned permitted or not permitted; a
  permitted check has not changed any state.

## 10 · Security

The matrices verify the annotations and record the per-entity differences. The
general rule is: `STEWARD` all, except the Organisation Provisioning Steward on
the Organisation (create, delete, `UPDATE_FULL`, maybe `READ`); `OWNER` `READ`,
`READ_FULL`,
`UPDATE`; `AFFILIATED` `READ`; `NONE` none. The attribute sets are defined by the
entity annotations; the tables record the grants, not the fields.

### 10.1 Organisation

| Permission | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| `READ` | Maybe | Yes | Yes | — |
| `READ_FULL` | — | Yes | — | — |
| `UPDATE` | — | Yes | — | — |
| `UPDATE_FULL` | Yes | — | — | — |
| `CREATE` | Yes | — | — | — |
| `DELETE` | Yes | Yes | — | — |

The Steward on the Organisation is the Organisation Provisioning role: it can
create and delete any organisation and enable/disable it (`UPDATE_FULL`); it does
not get the full read or the base update. Whether it may `READ` the organisation
is under consideration: reading across organisations must be guarded, whereas the
enable/disable update can be blind. `CREATE` and `DELETE` are provisioning-related;
the provisioning flow is out of scope. `DELETE` by an Owner only where
self-provisioning applies.

### 10.2 Authentication Profile

| Permission | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| `READ` | Yes | Yes | Yes | — |
| `READ_FULL` | Yes | Yes | — | — |
| `UPDATE` | Yes | Yes | — | — |
| `UPDATE_FULL` | Yes | — | — | — |
| `CREATE` | Yes | — | — | — |
| `DELETE` | Yes | — | — | — |

The attribute sets are the annotations: `email` is `READ_FULL`, the enabled
state is `UPDATE_FULL`, and so on. The matrix records the grants.

The `AFFILIATED` relationship is the peer case: the tenant is an organisation, the
caller has a non-`NONE` Organisation relationship, and the target has an enabled
`UserProfile` in that organisation. The `AuthenticationProfile.organisations`
pointer is a pre-check, not the authority. Self is `OWNER`, the profile
administrator is `STEWARD`, otherwise `NONE`. The relationship cache key includes
the current organisation.

### 10.3 Team — design evidence, out of scope

| Permission | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| `READ` | Yes | Yes | Yes | Yes |
| `READ_FULL` | Yes | Yes | Maybe | — |
| `UPDATE` | Yes | Yes | — | — |
| `UPDATE_FULL` | Yes | Yes | — | — |
| `CREATE` | Yes | — | — | Maybe |
| `DELETE` | Yes | Yes | — | — |

The Team matrix is design evidence; it is not implemented by this feature.

### 10.4 Isolation

Isolation is by schema (ADR-0052) with the one access-checked identity read
(ADR-0066). It is already implemented and is not restated here.

## 11 · Testing scenarios

### 11.1 Positive

- A Steward passes every check on the object type they steward.
- An Owner passes `READ`, `READ_FULL` and `UPDATE`.
- An Affiliated principal passes `READ` and fails `READ_FULL`.
- Creation with a null identifier is permitted where the matrix allows it.
- A permitted check returns `Uni<Unit>` and changes no state.
- The annotations document the attribute scopes, and the documentor generates the
  attribute documentation and validates the matrix.

### 11.2 Negative

- A `NONE` principal is not permitted any permission.
- An Affiliated principal is not permitted `READ_FULL`.
- A check for a permission absent from the matrix is not permitted.
- A non-creation check with a null identifier fails.
- A failed check returns a `SecurityException` (a `Uni` failure), not a
  special-cased response.
- A non-permissible entity without `@PermissionScope` is reported by the
  documentor; a `FULL` attribute without a matching matrix row is reported.

## 12 · Risks, edge cases and assumptions

- **Model change:** Project, Process and ProcessInstance may need a grant set (or
  more relationship values) if their additive team grants cannot be expressed as
  one relationship. Accepted; refine when those matrices are specified.
- **Model change:** the owner-delegate team may change the `OrganisationRole`
  shape. Accepted; refine with the Team model.
- **Out-of-scope dependencies:** caching, provisioning, platform-role assignment,
  SCIM, the audit framework, and the disabled/removed-identity name policy are
  recorded and deferred.
- **Annotations:** the in-scope entities must be annotated; the current
  implementation is partial.
- **Session expiry:** a disabled organisation or profile is left to the next login
  or session timeout; an existing session survives until then. Mapping the
  session and cache expiry events is out of scope.
- **Team settings:** the team settings are multiple; they can adjust the effective
  Team permission set (for example, granting `READ_FULL` to a `NONE` relationship
  when organisation access exists). The exact settings, their scope and the policy
  version are deferred to the team design.
- **Steward read:** whether the Organisation Provisioning Steward may `READ` or
  `READ_FULL` an organisation is under consideration; cross-organisation read must
  be guarded, while the enable/disable update can be blind.
- **Configuration:** `ConfigurationService` must expose the self-provisioning flag
  (and the exact build-time flags) for the owner `DELETE` composition.

## 13 · Exceptions to the architecture

None accepted.

## 14 · Proposed changes to the governing documents

The design proposes; the implementation plan carries these; they are applied with
the build.

- **ARCHITECTURE-DECISIONS.md:** a record for the six data permissions and the
  four relationships (base/full vocabulary; `STEWARD`/`OWNER`/`AFFILIATED`/`NONE`);
  a record for the stateless persistence/session style using `SessionOperations`
  (not `@Transactional`); a refinement of ADR-0056 for the email scope (`READ_FULL`,
  person-owned update).
- **CODING-STANDARDS.md:** the data-permission vocabulary; the attribute-scope
  annotations; the `SessionOperations` session style.
- **API-AND-DATABASE.md:** the email/identity-attribute wording; the attribute
  scopes; no change to isolation.

No governing document is edited during design.
