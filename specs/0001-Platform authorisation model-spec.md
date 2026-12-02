# Build spec — Platform authorisation model

| Field | Value |
| --- | --- |
| Feature | `0001` — Platform authorisation model |
| Spec | `specs/0001-Platform authorisation model-spec.md` |
| State | In review |
| Created | 2026-11-25 17:06 |
| Approved |  |
| Approved by |  |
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
- the authoriser API (`checkOrganisationAccess`, `checkObjectPermission`, the
  helper functions) and its permitted / not-permitted outcome;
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

`checkOrganisationAccess()` checks that the principal has access to the current
organisation — an enabled organisation-scoped user profile. It is separate from
object permissions; its outcome is permitted / not permitted.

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

## 5 · Start and end states

- **Start:** a service needs to perform an operation on an object.
- **End:** the authorisation check returns permitted (`Uni<Unit>`) or not
  permitted (`Uni` failure). The operation is not necessarily a database
  operation.

## 6 · Architectural changes

### 6.1 Software architecture

Authorisation is one bean, `PlatformAuthoriser`, with the check methods
(`checkOrganisationAccess`, `checkObjectPermission`, and the helper functions). A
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

Two flows, not one:

- **A — platform-scoped (group A):** the caller is the principal; the relationship
  is self or a platform role; the permission is read from the matrix; permitted /
  not permitted.
- **B/C — organisation-scoped:** `checkOrganisationAccess()` (an enabled user
  profile), then the relationship and permission; permitted / not permitted.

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
- The authoriser **MUST** provide `checkOrganisationAccess()` for organisation
  access.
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
general rule is: `STEWARD` all; `OWNER` `READ`, `READ_FULL`, `UPDATE`;
`AFFILIATED` `READ`; `NONE` none. The attribute sets are defined by the entity
annotations; the tables record the grants, not the fields.

### 10.1 Organisation

| Permission | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| `READ` | Yes | Yes | Yes | — |
| `READ_FULL` | Yes | Yes | — | — |
| `UPDATE` | Yes | Yes | — | — |
| `UPDATE_FULL` | Yes | — | — | — |
| `CREATE` | Yes | — | — | — |
| `DELETE` | Yes | Yes | — | — |

`CREATE` and `DELETE` are provisioning-related; the provisioning flow is out of
scope. `DELETE` by an Owner only where self-provisioning applies.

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
