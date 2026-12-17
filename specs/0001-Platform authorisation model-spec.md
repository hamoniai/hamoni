# Build spec — Platform authorisation model

| Field | Value |
| --- | --- |
| Feature | `0001` — Platform authorisation model |
| Spec | `specs/0001-Platform authorisation model-spec.md` |

**Status log.** One row per status change; the last row is the current state. The
reason for a change is in the git history, not here.

| Date/time | Status | Who |
| --- | --- | --- |
| 2026-11-25 17:06 | Draft | Plan lead |
| 2026-12-03 09:41 | Approved | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-03 | Draft | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-08 | Ready for review | Plan lead |
| 2026-12-08 | Architect review complete | Solution Architect |
| 2026-12-09 12:53 | Approved | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-11 13:07 | Draft | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-11 13:12 | Approved | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-14 14:54 | Draft | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-14 14:57 | Ready for review | Technical Business Analyst |
| 2026-12-14 15:05 | Architect review complete | Solution Architect |
| 2026-12-14 16:45 | Draft | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-14 16:49 | Ready for review | Technical Business Analyst |
| 2026-12-14 16:55 | Architect review complete | Solution Architect |
| 2026-12-14 17:39 | Approved | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-15 11:13 | Draft | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-15 13:18 | Ready for review | Technical Business Analyst |
| 2026-12-15 13:35 | Architect review complete | Solution Architect |
| 2026-12-15 14:22 | Approved | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-15 21:25 | Draft | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-15 21:27 | Ready for review | Technical Business Analyst |
| 2026-12-15 21:39 | Architect review complete | Solution Architect |
| 2026-12-15 22:44 | Approved | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-16 12:28 | Draft | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-16 12:30 | Ready for review | Technical Business Analyst |
| 2026-12-16 12:34 | Architect review complete | Solution Architect |
| 2026-12-16 12:40 | Approved | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-16 17:18 | Draft | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-16 17:24 | Ready for review | Technical Business Analyst |
| 2026-12-16 17:32 | Architect review complete | Solution Architect |
| 2026-12-16 17:47 | Approved | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-17 10:30 | Draft | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-17 10:30 | Ready for review | Technical Business Analyst |
| 2026-12-17 10:34 | Architect review complete | Solution Architect |
| 2026-12-17 10:36 | Approved | Tim Hurman <tim.hurman@hamoni.ai> |

> **Re-opened 2026-12-03** for the post-approval review: baseline metadata, the
> generic role structure, cache-key references, the creation path, the governing
> type, and the platform-role direction. **Extended 2026-12-04** for the
> system-identity sign-in read escalation, the ADR-0056 email wording, and the
> `Organisation.enabled` rule. **Architect review 2026-12-08:** corrected the
> privileged-request identity wording (§4.5), the Organisation Steward row (§10.2),
> the platform-role source rule
> (§4.6), the organisation rules (§4.9), the role-row contract
> (§6.2.2) and the service consequences (§6.2.4); recorded the ADR-0051 wording
> clarification (Principal versus `SecurityIdentity`) and the system-identity role
> mapping as proposed records in §14; and flagged the remaining
> inconsistencies with the existing code in §12. No governing document was edited.

> **Re-opened 2026-12-09:** the 12:19 approval was premature; the spec is
> corrected before re-approval. The user's approval is sealing.

> **Approved 2026-12-09 12:53** by Tim Hurman <tim.hurman@hamoni.ai>.
> **Re-opened 2026-12-11** to align §14 with §10.1; **approved 2026-12-11
> 13:12** by Tim Hurman <tim.hurman@hamoni.ai>. The spec is sealing.

> **Re-opened 2026-12-14** to express the relationship as the §10.1 condition set,
> add the active-owner invariant, and correct the `getSettings()` permission. The
> `UserProfile` enable/disable rule is unchanged.

> **Re-opened 2026-12-15** to bring the spec back to the authorisation scope: the
> management operations (role management, owner management, `UserProfile`
> management, the organisation enable/disable update and the active-owner
> invariant) are out of scope; the attribute documentation requirement is stated
> specifically (generated from the code; the code is the source of truth; no
> tooling requirement); `ORG_USER_ADMIN` is presented by `getRoles()` when its
> conditions hold.

> **Approved 2026-12-15 14:22** by Tim Hurman <tim.hurman@hamoni.ai>. The spec is
> sealing.

> **Re-opened 2026-12-15 21:25** to rename the attribute-scope restriction value
> `AccessScope.NONE` to `AccessScope.NEVER` (the code rename is in the tree), to
> record the future role endpoints in §12.4, and to reflect the per-option security
> level of `OrganisationHydration` (`HydrationSecurityLevel`): the settings
> hydration requires full read, resolving the former issue I1. The requirement is
> otherwise unchanged.

> **Approved 2026-12-15 22:44** by Tim Hurman <tim.hurman@hamoni.ai>. The spec is
> sealing.

> **Re-opened 2026-12-16 12:28** to correct the §10.1 relationship evaluation:
> the `AuthenticationProfile` `Owner` row drops the disabled-profile condition (the
> relationship survives a platform ban; the ban is enforced at sign-in), the
> `AuthenticationProfile` `Affiliated` row is removed, and a `UserProfile`
> `Affiliated` row is added (enabled on both sides, in the current enabled
> organisation) so affiliation is between user profiles.

> **Approved 2026-12-16 12:40** by Tim Hurman <tim.hurman@hamoni.ai>. The spec is
> sealing.

> **Re-opened 2026-12-16 17:18** to correct the disabled-organisation rule for
> the standard Steward relationship: the standard Steward conditions require the
> default organisation (the current tenant) to be enabled, so a standard user
> holding `PFM_ORGANISATION_PROVISIONING` or `PFM_AUTHENTICATION_PROFILE_ADMIN`
> in the default organisation resolves `NONE` on a disabled organisation; the
> §10.1 system-user conditions carry no enabled-organisation condition, so a
> platform Steward through a passed provisioning role can still read the state
> and re-enable it. The purpose of the person-side provisioning role and the
> future multi-organisation management services are recorded in §4.6 and §12.4.

> **Approved 2026-12-16 17:47** by Tim Hurman <tim.hurman@hamoni.ai>. The spec is
> sealing.

> **Re-opened 2026-12-17 10:30** to record the effective roles for the
> Organisation Steward and AuthenticationProfile Steward rows in §10.1
> (`organisation_provisioning` and `authentication_profile_admin`). No other
> requirement changes.

> **Approved 2026-12-17 10:36** by Tim Hurman <tim.hurman@hamoni.ai>. The spec is
> sealing.

## 1 · Feature summary

The authorisation framework is a single `PlatformAuthoriser` bean. Before a
service performs an operation on an object, it calls the authoriser; the
authoriser resolves the principal's **relationship** to the object and reads the
granted **data permission** from an explicit per-entity matrix. This spec defines
the permission and relationship vocabulary, the permitted / not-permitted
outcome, the organisation-access check, and the build-time annotations that
record each entity's attribute scopes.

The permission tables in this spec record the intended grant and verify the
annotations. Once the feature is implemented, **the code is authoritative** and
this spec is reference history; the long-running documentation is generated from
the entity annotations.

## 2 · Scope

**In scope**

- the permission and relationship vocabulary;
- the authoriser API (`checkObjectPermission` and the helper functions) and its
  permitted / not-permitted outcome; organisation access is the Organisation
  relationship (§4.5);
- the generic role structure (the `RoleEntity` / `RoleHolderEntity` interfaces and
  the Organisation's role collection, §6.2);
- the organisation-scoped `UserProfile` membership entity, as authorisation data,
  and its permission model (§6.2, §10); its management is out of scope;
- the user-profile administrator role, `ORG_USER_ADMIN`, and its `UserProfile`
  permission check (an individual holder and the system passed role; a team-held
  grant is deferred with the team model);
- the organisation and platform-role rules (§4.9);
- the Organisation, AuthenticationProfile and UserProfile matrices, as annotation
  verification;
- the attribute-scope annotations; the attribute documentation is generated from
  them (F17) and is produced by the technical writer (§12.4);
- the in-scope entity annotations;
- the requirement that services call the authoriser before an operation.

**Out of scope**

- HTTP and exception handling: the authoriser throws `SecurityException`; how it
  is rendered is elsewhere;
- caching: resolving the relationship is costly because it may query the
  database; the cache design is a later spec;
- provisioning flows, and how a principal or a platform role is assigned;
- management of the role collection: owner management, role assignment, the role
  write validation, and the last-owner invariant (they belong to the role
  management interfaces);
- assignment and management of `ORG_USER_ADMIN`;
- management of the `UserProfile`: its creation, update, enable/disable and
  leave/removal;
- the organisation enable/disable operation;
- the `/organisation/roles` endpoint;
- a documentation generator, annotation processor or command-mode parser: the
  attribute documentation is generated from the code's annotations, and no tooling
  is a requirement;
- SCIM, API keys, and the platform-role bootstrap;
- the audit framework;
- the Project, Process and ProcessInstance matrices;
- the owner-delegate team model;
- organisation isolation (ADR-0052, ADR-0066; already implemented);
- row-level authorisation.

## 3 · Relevant ADRs

ADR-0022 (OIDC identity), ADR-0023 (groups and derived roles), ADR-0024
(permission and ownership), ADR-0032 and ADR-0033 (reactive runtime and
persistence), ADR-0041 and ADR-0043 (authentication, authorisation and
organisation access), ADR-0044 (the organisation chooser), ADR-0045 (the anonymous
login page), ADR-0047 (stateless backend), ADR-0051 (a principal is the
authentication context only), ADR-0052 (schema isolation), ADR-0054 (admission
cache), ADR-0056 (identity claims), ADR-0057 (organisation choice), ADR-0058
(additive migrations), ADR-0064 (organisation header), ADR-0066 (access-checked
identity read), ADR-0067 (migrations generated from the model). Module placement
follows ADR-0003 and `common/AGENTS.md`. These are referenced, not restated. §14
lists the changes this feature proposes to the governing documents.

## 4 · Functional description

**Personas this targets:** The framework is called by service code, not by a
screen. The authorisation subjects it distinguishes are the organisation owner,
the organisation member (`AFFILIATED`), the peer reading another person's profile,
the organisation provisioning administrator, the authentication-profile
administrator, the delegated user-profile administrator (`ORG_USER_ADMIN`), and the
internal system identity used by the privileged requests.
The primary personas are the organisation owner and the platform administrators;
the member and peer are the least-privileged cases the matrix must keep closed.

**Screens:** none — backend and documentation only (see §7).

### 4.1 Permissions

The data permissions are those in `F2`, unique and non-derived (`F3`). This means
that `READ` and `UPDATE` are the ordinary grants, `READ_FULL` and `UPDATE_FULL`
cover the restricted attributes, the axes are independent (`READ_FULL` does **not**
imply `READ`, `UPDATE_FULL` does **not** imply `UPDATE`, and neither ordinary grant
implies its full counterpart), and a response assembled from both `NORMAL` and
`FULL` attributes **MUST** hold the `*_FULL` grant. The attribute set is defined per
entity by the annotations, not by this document.

### 4.2 Relationships

Four relationships: `STEWARD`, `OWNER`, `AFFILIATED`, `NONE`. The relationship is
evaluated per principal and object by §10.1; the permission is then read from
§10.2. Those tables are the authority for every grant, including the per-entity
differences; this section defines only the vocabulary.

### 4.3 Outcomes

The permitted outcome is `Uni<Unit>`; the not-permitted outcome is a failed `Uni`
carrying `SecurityException` (F4).

### 4.4 Creation

Creation is the **same path** as any other check (F5); there is no separate creation
branch. The only difference is that the object identifier **may be null** (some
creations know the key, some do not). Every other check requires a non-null
identifier. With a null identifier there is no object to evaluate the §10.1 object
conditions against, so they are skipped; a newly created object is enabled.

### 4.5 Organisation access

Access to the organisation is the **Organisation relationship**, not a separate
admission method (F6). The relationship is resolved by §10.1 and its grant is
§10.2.

**The privileged request identity.** `SecurityHelpers.executePrivilegedRequestForOrganisation`
is the entry point for any privileged operation, and it is only available inside
`SecurityHelpers`. A system identity has no identifier, so it never resolves to an
authentication profile or user profile.

`executePrivilegedRequestForOrganisation` performs specific scoped requests
because it cannot check the caller context. It mints an internal system identity for
one selected tenant; that identity's authority is exactly the roles passed to it, it
resolves no user facts, and it is not reachable by an external caller.

### 4.6 Roles

There is **one** role type, obtained in one of two ways: (a) a direct grant on
`SecurityIdentity.roles`; (b) evaluated through the current identity's relationship
to an object (F7). §10.1 is the detail; this section is its prelude. A role is
evaluated per request; it is never written into the credential or held for the
session's life (F9).

A `PFM_*` role can be granted to an actual user **only in the default organisation**
(input validation on the role-assignment resources); a user who switches to a
non-default organisation does not see it (F8). An `ORG_*` value on a user identity
confers nothing.

For `PFM_ORGANISATION_PROVISIONING`, system use of the passed role (a privileged
request) can target **any** organisation, while a real user can hold the role only
in the default organisation. Services that manage **other** organisations (add,
remove, enable, disable) are intended to be available to a user holding the role
in the default organisation only, with the role evaluated in the default
organisation's context (confined to the current organisation, N3); the target
organisation may itself be disabled (enable/disable is one of those operations).
The authorisation and execution of those services against another organisation are
a future provisioning requirement; this feature does not decide how the target
operation is performed and adds no management service (§12.4).

Role evaluation and permission evaluation can both be costly, so caching is needed;
caching is out of scope. Permission evaluation is also expensive because the
relationship is fact-based (for example organisation membership) and is resolved from
the conditions in §10.1, so the resolution is a database query. Team settings are a
separate policy example (§4.9).

### 4.7 Performance before the cache

The cost and the caching position are in §4.6. Before the cache, one performance
rule holds:

- The unauthenticated sign-in path performs several privileged requests per call
  (the default organisation's providers, the current organisation's settings and
  providers, and the per-provider lookup). It is on the highest-traffic,
  unauthenticated path, so its cache is a **requirement** for the later cache
  spec, not an optimisation. Until then it is an enumeration/DoS surface already
  recorded in the code (ADR-0045, ADR-0057); this feature does not widen it.

### 4.8 Attribute-scope annotations

Two annotations record the attribute sets. They are not enforcement: once
implemented, **the code is authoritative**, and this spec is reference history.
The attribute documentation is generated from them; no generator, parser or
processor is a requirement (F17). The service requests the permission on the type it is
after (for example `checkObjectRead<Organisation>`); there is **no runtime
entity-to-governing-type map** — the `@PermissionScope` mapping is documentation
only.

- `@PermissionScope(governedBy = <PermissibleEntity>)` — class level, optional.
  Names the `PermissibleEntity` that governs the entity (the surrogate case, for
  example `OrganisationIdentityProvider` → `Organisation`). Absent = the entity
  governs itself when it implements `PermissibleEntity`.
- `@AttributeScope(read = ..., update = ...)` — field level (`@field:`),
  optional. `AccessScope` is `NORMAL` (the `READ`/`UPDATE` grant), `FULL` (the
  `READ_FULL`/`UPDATE_FULL` grant) or `NEVER` (the restriction scope). `NEVER`
  is an unmapped permission level; there is no `READ_NEVER`/`UPDATE_NEVER`
  permission, so no grant can satisfy it. Both default to `NORMAL`.

The **`update` scope is the permission axis, not an edit surface.** It records the
axis on which a caller's permission is checked when a write path exists; it does
not mean the database column is immutable, and it does not create a user-facing
form (F16). Name, family name, given name and email are owned by the OIDC claims
(ADR-0056): the only writer is the sign-in sync
(`SecurityHelpers.getAndSyncAuthenticationProfile`), which refreshes them from the
id-token claims as a projection refresh. That refresh is a system projection, not a
user edit: it is not gated by a user-facing form, the annotations do not enforce it
field by field (§4.8), and it **MUST NOT** be exposed as an HTTP write in this
feature. It still runs through the authoriser as the identity's own `OWNER` with
`UPDATE` (§6.2.4); it does not require `UPDATE_FULL`. The per-field scope values are
confirmed in §10.3.

### 4.9 Facts and policy

The relationship is the evaluation of the condition set in §10.1. A relationship
applies only when every condition in its column holds; the permission matrix is then
static per relationship. The conditions are applied in the relationship resolution,
not as a separate permission step. A setting, flag or policy changes the
**permissions** for a relationship, never the condition set; the condition set
changes when a fact or a condition's state changes. This keeps the permission matrix
constant and the relationship cache structural.

The specific cases:

- **Owner `DELETE` of an organisation**: the conditional grant in §10.2 (footnote
  2) is composed into the permission map once, when the map is constructed at
  startup from the deployment configuration. The relationship stays `OWNER`; there
  is no runtime check. Because the map is constructed at startup, a flag change
  takes effect on the next start, not mid-request.
- **Team settings (multiple)**: settings can adjust the effective Team permission
  set — for example, the membership setting lets a user enumerate the team
  members. The relationship stays as it is; when the setting allows, the effective
  set includes `READ_FULL`. At the extreme it can grant `READ_FULL` even to a
  principal with `NONE` on the Team, but the check still requires organisation
  access (a non-`NONE` Organisation relationship); without that it fails
  completely. The relationship cache is untouched; the augmentation is policy.
  The exact team settings and their scope are multiple and will be detailed in the
  team design.
- **Disabled organisation**: a standard user's relationships (Owner, Affiliated
  and Steward) require an enabled organisation (F14); on a disabled organisation
  they resolve `NONE` and entry is refused at the next authorisation (the launch
  check, ADR-0044/ADR-0057) or session timeout. The §10.1 system-user conditions
  carry no enabled-organisation condition at all, so a privileged request keeps its
  passed relationship and permissions on a disabled organisation; in particular the
  platform Steward reached through the passed provisioning role can read `state()`
  and re-enable the organisation. Mapping the session and cache expiry events is out
  of scope for this spec.
- **The default organisation should not be disabled.** If it is, no user context
  can enter it: the standard Steward relationship requires an enabled organisation,
  so a person holding the platform roles cannot exercise them from a user session
  (other platform credentials are out of scope). The internal privileged requests
  on the unauthenticated sign-in path — `state()` and the default identity
  providers — are unaffected, because the system-user conditions carry no
  enabled-organisation condition. There is no physical lock: this is a
  recommendation with those consequences, not an invariant (F19). No
  organisation-delete operation exists in this feature (F20); a later one must
  consider the default organisation separately.
- **Disabled user profile**: the target's `enabled` is not a condition in the
  Steward row of §10.1. `AuthenticationProfile.enabled` (a platform ban) is
  distinct from `UserProfile.enabled` (membership). The `AuthenticationProfile`
  `OWNER` relationship — the caller's own record — survives a disabled
  `AuthenticationProfile`: the sign-in path refreshes the personal information from
  the claims and the login endpoint then rejects the sign-in (the ban is enforced
  there, not in the relationship), so the self-check needs no organisation tenant.
  A disabled `UserProfile` has no relationship to any organisation-scoped object
  (F14); the `UserProfile` `AFFILIATED` relationship requires an enabled
  `UserProfile` on both sides. An existing session is left to timeout; that is out
  of scope.
- **`PFM_PLATFORM_ADMIN`**: no grant; it is reserved for process-runner
  allocation.
- **Peer display information**: the `organisations` pointer is a cache, not the
  authority; a peer read of a member's display information is authorised on the
  `UserProfile` `AFFILIATED` relationship (§10.1), and any read of the platform
  identity for it is the ADR-0066 access-checked identity read joined to the
  **target's** enabled `UserProfile` in the current organisation, with the enabled
  condition enforced in the join itself (ADR-0066) in addition to the `UserProfile`
  `AFFILIATED` check (§10.2.3). There is no `AuthenticationProfile` peer
  relationship.

## 5 · Start and end states

- **Start:** a service needs to perform an operation on an object.
- **End:** the authorisation check returns permitted (`Uni<Unit>`) or not
  permitted (`Uni` failure). The operation is not necessarily a database
  operation.

## 6 · Architectural changes

### 6.1 Software architecture

Authorisation is one bean, `PlatformAuthoriser`, with the check methods
(`checkObjectPermission` and the helper functions). A service calls the appropriate
check before the operation. The bean resolves the relationship, reads the
permission from the explicit matrix, and returns permitted / not permitted.
Platform roles are evaluated per request (§10.1). The detailed class and file
changes are in the implementation plan.

The relationship is resolved by `PlatformAuthoriser.getObjectRelationship` against
the current `SecurityIdentity`. It takes no caller-supplied holder identifier,
because it would be a security bypass (F21). The check is typed on a
`PermissibleEntity` subtype: it identifies an object that can be evaluated for
authorisation and exposes `id: UUID?` (null only on a creation, §4.4); an embedded
collection has no identifier and is not a `PermissibleEntity`. The §10.1
conditions are resolved from
the current identity in the request's tenant and from the object; a `UserProfile`
can be enabled in one organisation and disabled in another, so the identity side is
per tenant.
The resolution is the costly part and is designed to be separable so it can be
cached later; the `enabled` state is part of the same authorisation fact set.
Caching itself is a later spec.

### 6.2 Data models

- **`UserProfile`** — organisation schema; the enabled membership of an identity
  in an organisation, keyed by the identity UUID (one row per identity per
  organisation; no cross-schema foreign key, ADR-0066). It implements
  `PermissibleEntity` (F11): an organisation owner is its administrator by default,
  but in an enterprise the owner may be a business team while user administration
  is an IT team, so user administration can be delegated through the `ORG_USER_ADMIN`
  role; an individual role-table grant of that role gives the holder `STEWARD` on
  the `UserProfile`, and a team-held grant is deferred with the team model. Its
  fields, annotations and setting keys are in the implementation plan. Its **provisioning is out of
  scope**, so the `AFFILIATED` Organisation relationship — and the `UserProfile`
  self `OWNER` case — is unreachable in a running system until the
  invitation/profile provisioning feature populates the row; this feature provides
  the table, the placeholder repository (default interface methods only) and the
  resolution, and its tests use fixtures.
- **The generic role structure** — two interfaces and one embeddable holder shape,
  mirrored from the settings interfaces (`SettingsEntity` /
  `SettingsHolderEntity`) (F10). It is built for `Organisation`
  (`organisation_role`); the `Team` and `Project` collections are deferred. It is
  **separate from `PermissibleEntity`** for now.
- **`AuthenticationProfile`** — existing, no change.

No new endpoints; the existing `GET /organisation` gains the additive `roles`
hydration (§6.2.2).

This level of detail is deliberate: the requirement is a data-model and
access-method definition. The spec templates may need clarifying to accommodate it.

#### 6.2.1 The role interfaces

| Interface | Mirrors | Shape | Implemented by |
| --- | --- | --- | --- |
| `RoleEntity<T : RoleHolderEntity>` | `SettingsEntity<T>` | `var roles: MutableSet<T>` — the object owns its role collection | the role-holding object; `Organisation` in this feature |
| `RoleHolderEntity` | `SettingsHolderEntity<T>` | the holder row defined in §6.2.2 | the `@Embeddable` row; `OrganisationRole` in this feature |
| `RoleHolderType` (enum) | — | `INDIVIDUAL`, `TEAM` | — |

`RoleHolderType.INDIVIDUAL` means the holder is an individual person (the identity
UUID); `RoleHolderType.TEAM` means the holder is a delegate team (the team UUID).
There is **no entity polymorphism and no discriminator**: a role row is a single
embeddable with a holder-type enum, deliberately. It is mapped as an
`@ElementCollection`, and Hibernate's element-collection polymorphism is an edge
case this design avoids (CODING-STANDARDS §10). A polymorphic hierarchy (an
individual subclass and a team subclass) or a discriminator column would make the
collection mapping fragile for no benefit; the holder type is a plain value.

**Why separate from `PermissibleEntity`.** `PermissibleEntity` marks an object the
authoriser can check (it has an `id`). Holding roles is a different capability:
not every permissible object holds roles — `AuthenticationProfile` is permissible
but role-free, and `OrganisationIdentityProvider` is governed by `Organisation`.
Adding `roles` to `PermissibleEntity` would force a role collection onto every
permissible entity and couple the minimal `common-core` contract to the Control
Room's `Role` vocabulary (which `common-core` cannot import). The role interfaces
stay separate until a requirement shows that every permissible object needs roles.

**Where `Role` and the role interfaces live.** `Role` stays in the Control Room
(`Constants.kt`) and the role interfaces live beside it in the Control Room. They
are the Control Room's authorisation vocabulary: neither `common` nor
`process-runner` uses them, `common-core` must stay dependency-light and free of
application behaviour (common/AGENTS.md), and `common-core` cannot depend on the
Control Room. `SettingsEntity` lives in `common-core` because settings are a
shared contract used by both application areas; roles are not. `Role` is **not**
moved to `common-core` in this feature; if a second area ever needs the role
vocabulary, that is a deliberate move with an ADR.

#### 6.2.2 The organisation's role collection

`Organisation` implements `PermissibleEntity` and `RoleEntity<OrganisationRole>`
and declares `var roles: MutableSet<OrganisationRole>`. `OrganisationRole` is the
`@Embeddable` implementing `RoleHolderEntity` and carrying
`@PermissionScope(Organisation::class)`:

| Field | Type | Mapping |
| --- | --- | --- |
| `role` | `Role` | constrained string carrying the role's **stable code** (its `@SerialName` value, for example `organisation_owner`), never the Kotlin enum name; a JPA converter and a serialiser map it, mirroring a settings key (CODING-STANDARDS §9); not null |
| `holderId` | `UUID` | the individual identity UUID or the delegate team UUID; not null; no database foreign key (an individual lives in the platform schema, ADR-0066, and a shared embeddable cannot carry a conditional team key) |
| `holderType` | `RoleHolderType` | constrained string (`individual` / `team`), declared as the enum's stable codes and mapped by a converter, mirroring `role`; not null |
| `created`, `updated` | `Instant` | inherited from `CommonCollection` |

`OrganisationRole` is `@Serializable`: it is part of the serialised `Organisation`
roles hydration. It defines `equals`/`hashCode` on the
**full grant tuple** (`role`, `holderId`, `holderType`), not on a technical
identifier: a keyless `@ElementCollection` row's identity is its natural key (the
settings row uses its key; the role row its grant tuple). This is the documented
exception to "equality uses the technical identifier" (CODING-STANDARDS §9; §14).
The unique constraint prevents duplicates.

The grant tuple is also the **management address**: a grant is addressed by
`(role, holderType, holderId)` and never by a surrogate identifier. The unique
constraint is the duplicate backstop: a duplicate insert is rejected by it, and a
revoke by the tuple matches zero or one row. Promote the row to an entity only if
a per-grant invariant beyond the tuple must be stored or the row must be queried
independently; a later promotion is additive under ADR-0058. Team and Project role
tables follow the same shape when they arrive.

Mapped as:

- `@ElementCollection` with `@CollectionTable(name = "organisation_role",
  joinColumns = [JoinColumn(name = "organisation_id")])` in the organisation
  schema (the tenant schema, no explicit qualifier);
- a structural foreign key `organisation_id` → `organisation.id` within the
  schema (ADR-0052), named `fk_organisation_role`;
- unique `uk_organisation_role` on `(role, holder_type, holder_id)` — one row per
  grant, so a duplicate grant cannot create a second row;
- index `idx_organisation_role_holder` on `(holder_type, holder_id)` — the
  authoriser's lookup by holder;
- no surrogate `id`: the row's identity is the unique grant tuple, mirroring the
  settings row.

The unique constraint does not carry `organisation_id`: it is the same in a
per-organisation collection table, so including it is pointless overhead. The
holder lookup therefore needs its own `(holder_type, holder_id)` index.

The foreign key does not cascade. No organisation-delete operation exists in this
feature; when one is added it **MUST** remove the organisation's role rows in the
same transaction, or the constraint **MUST** declare an `ON DELETE CASCADE`.

`Organisation.roles` is read `FULL` and update `NORMAL` (§10.3.1). If an
Organisation hydration includes `roles`, it is returned; the `roles` hydration
option declares the full read security level, so the service checks `READ_FULL`
when it is requested (§6.2.4). That hydration is the in-scope read path for the
role assignments, covered by the Owner's `READ_FULL` (F12). The
`/organisation/roles` endpoint is out of scope (context only); management of the
role collection is out of scope (§2).

An organisation's **owners** are individual rows:
`(role = ORG_ORGANISATION_OWNER, holderType = INDIVIDUAL, holderId = <identity>)`.
A **delegate team** is a team-type row in the same collection:
`(role = ORG_ORGANISATION_OWNER, holderType = TEAM, holderId = <team>)`. The same
shape stores every other grant. In this feature the authoriser resolves
**individual** holders; a team row is stored but its expansion into the team's
members is deferred with the team model (§12.4). A role row on a non-default
organisation grants only that organisation's business role; it never grants a
platform role (§4.6). An individual `PFM_*` row on the **default** organisation is
a platform-role grant, read only when the current tenant is the default
organisation; a `PFM_*` row on any other organisation confers nothing, and a
team-held `PFM_*` row is deferred with the team model.

#### 6.2.3 Attribute scopes

The attribute-scope tables and the notes that qualify them are consolidated in
§10.3. This section does not repeat them; §10.3 is the single attribute-scope
section.

#### 6.2.4 Service consequences of the attribute scopes

A service **MUST** check the axis of every attribute it returns or writes: a
response or write that includes one `FULL` attribute needs the `*_FULL` grant, even
if most of the payload is `NORMAL`. The matrices grant both where a relationship
may legitimately do so. The per-field scopes are in §10.3 and the grants in §10.2.
The checks below are the **service-level consequences** of those tables, not a
second matrix; where they name a grant, the table is the authority.

- `AuthenticationProfileService.get` **MUST** check `READ_FULL`: it returns
  `email` (`FULL`), `issuer` and `issuerSubject` (`FULL`), `enabled` (`FULL`) and
  `organisations` (`FULL`).
- `AuthenticationProfileService.updatePersonalInformation` **MUST** write only the
  `NORMAL`-update attributes (`name`, `familyName`, `givenName`, `email`) and
  **MUST NOT** write `enabled` (`FULL`) or `issuer`/`issuerSubject` (`NEVER`). Its
  only caller is the claim sync; it **MUST NOT** be exposed as an HTTP write
  (§4.8).
- `AuthenticationProfileService.create` is reached by the first sign-in sync. It
  pre-assigns the identity's own UUID and checks `CREATE`; the `OWNER` grant is the
  self-create rule in §10.2.
- `Organisation.settings` is `READ`/`UPDATE`: `OrganisationService.getSetting` and
  `getSettings(keys)` check `READ`. The settings read endpoints (`GET
  /organisation/settings` and `GET /organisation?hydrate=settings`) go through
  `OrganisationService.get(hydrate)`; the `settings` hydration option requires full
  read, so they check `READ_FULL` (the returned setting rows include the `FULL`
  `created`/`updated` timestamps, §4.1).
- `OrganisationService.state` checks `READ_FULL` (F15). Its callers are the sign-in path (passed `ORG_ORGANISATION_OWNER` →
  `OWNER`) and `createOrganisation` (passed `PFM_ORGANISATION_PROVISIONING` →
  `STEWARD`); both rows carry `READ_FULL` in §10.2. The §10.1 system-user
  condition carries no enabled-organisation condition.
- `OrganisationService.get` takes the read level from the requested hydration
  options: each `OrganisationHydration` option declares the read and update security
  levels it requires (`HydrationSecurityLevel`: `readRequiresFull`,
  `updateRequiresFull`; `settings` and `identityProviders` require full read, and
  the added `roles` option does too). The service checks `READ_FULL` when any
  requested option requires full read, otherwise `READ`; the check **MUST** be a
  single relationship resolution at that level (there is no cache yet).
- `OrganisationService.getIdentityProviders` and `getIdentityProvider` check
  `READ_FULL` (they return `identityProviders` and its `FULL` fields).
- `OrganisationService.addIdentityProvider` checks `UPDATE` (the `identityProviders`
  update axis is `NORMAL`).
- `OrganisationService.create` checks `CREATE` on the new organisation. The
  identity providers created with it go through `addIdentityProvider`, which checks
  `UPDATE`; the provisioning Steward holds it, so the create path works. The
  returned organisation carries the `FULL`-read collections `identityProviders` and
  `roles` (§10.3.1), so the response relies on the caller's `READ_FULL`, which the
  provisioning Steward holds; a future self-provisioning create path (the
  conditional `NONE` `CREATE`, §10.2.1 footnote 1) has no `READ_FULL` and must not
  receive those collections.

### 6.3 State flows

The flow depends on the object and service being checked, not on the API group:

- **Organisation-scoped objects** (Organisation, Team, Project,
  `IdentityProviderIndex`): establish the caller's Organisation relationship from
  §10.1, then resolve the object's relationship and read its permission from §10.2.
- **Self-scoped records** (AuthenticationProfile): evaluate the caller's
  relationship to the record itself from §10.1 and read the permission from §10.2.
- **`UserProfile`**: resolve the caller's relationship to the profile from §10.1 and
  read the permission from §10.2.3. Management of the profile (including the self
  `DELETE`) is out of scope and has no system-identity mapping; the authorisation
  check itself follows §10.1, including the system `ORG_USER_ADMIN` condition.
- **Platform roles** reach the check through the two ways in §4.6; the mapping and
  the default-organisation condition are in §10.1, and the grant is §10.2. A check
  never escapes the tenant, and an `ORG_*` value on a **user** identity grants
  nothing.
- **The privileged request identity** is the internal system identity; its
  relationship is the §10.1 row for the passed role (a bare identity resolves
  `NONE`) and its permissions are §10.2 (F13). It has no identifier and no
  `UserProfile`. The identity is minted only inside
  `SecurityHelpers.executePrivilegedRequestForOrganisation`, is never
  caller-controlled, and its role grants only in the tenant it was minted for.

Row-level authorisation is not part of this framework.

### 6.4 API contracts

No new endpoints (F18). The existing `GET /organisation` gains the additive `roles`
hydration value and the `Organisation.roles` property (F12, §6.2.2); the
`/organisation/roles` endpoint stays out of scope (§2). Services that perform
operations must call the authoriser; the exact service changes are in the
implementation plan.

## 7 · Screens

none. Backend and documentation only.

## 8 · Requirements

Requirements use RFC 2119 keywords.

### 8.1 Functional requirements

The business facts are numbered `F1`, `F2`, …; the numbering is stable. The rest of
the spec references the number instead of restating the fact.

- **F1** All authorisation **MUST** go through one centralised authoriser.
- **F2** The data permissions **MUST** be `CREATE`, `READ`, `READ_FULL`, `UPDATE`,
  `UPDATE_FULL`, `DELETE`; the relationships **MUST** be `STEWARD`, `OWNER`,
  `AFFILIATED`, `NONE`.
- **F3** Permissions **MUST** be closed-world and **MUST NOT** be derived from one
  another.
- **F4** Authorisation **MUST** have exactly two outcomes, permitted or not
  permitted; HTTP handling is out of scope.
- **F5** Creation **MUST** be authorised on the same path as any other operation.
- **F6** Organisation access **MUST** be the Organisation relationship; there
  **MUST NOT** be a separate admission method.
- **F7** A role is obtained either by a direct grant to the identity or from the
  identity's relationship to the object.
- **F8** A `PFM_*` role is held by an actual user **only in the default
  organisation**; a user who switches to a non-default organisation does not see it.
- **F9** Platform roles **MUST** be evaluated per request and **MUST NOT** be held
  for the session's life.
- **F10** Roles are stored as grants on the object they belong to.
- **F11** A `UserProfile` is an authorisation-checked object.
- **F12** The organisation owner can read the role assignments (through the `roles`
  hydration of `OrganisationService.get`, §6.2.2).
- **F13** A privileged operation **MUST** use only the authority it needs, scoped to
  one organisation.
- **F14** A disabled organisation **MUST** deny the Owner, Affiliated and standard
  Steward relationships to every person; the §10.1 system-user conditions carry no
  enabled-organisation condition, so the platform Steward reached through a passed
  provisioning role in a system context retains its relationship so the
  organisation can be re-enabled. A person whose user profile is disabled **MUST**
  have no relationship to any organisation-scoped object.
- **F15** Reading the organisation state **MUST** require full read permission.
- **F16** A person's name and email **MUST NOT** be editable by a user in Hamoni.
- **F17** When the attribute documentation is generated, it **MUST** be generated
  from the code; the code is the source of truth.
- **F18** No new endpoints; the existing `GET /organisation` gains the additive
  `roles` hydration and `roles` property (§6.2.2); services **MUST** call the
  authoriser before an operation.
- **F19** The default organisation **SHOULD NOT** be disabled.
- **F20** No organisation-delete operation exists in this feature.
- **F21** The authoriser **MUST NOT** accept a caller-supplied identity or holder;
  it always evaluates the current identity.

### 8.2 Non-functional requirements

The non-functional requirements are numbered `N1`, `N2`, ….

- **N1** An authorisation check **MUST** not block or slow a request (ADR-0032,
  ADR-0033).
- **N2** An authorisation check **MUST** be stateless: the credential identifies the
  caller only (ADR-0047).
- **N3** An authorisation check **MUST** be confined to the current organisation;
  isolation is by schema (ADR-0052, ADR-0064, ADR-0066).
- **N4** An authorisation check **MUST** use the platform's existing persistence and
  session approach; it **MUST NOT** introduce a new one.

## 9 · Pre- and post-conditions

- **Pre-conditions:** the caller is authenticated; for organisation-scoped
  checks, the organisation header is present and the tenant is resolved.
- **Post-conditions:** the check has returned permitted or not permitted; a
  permitted check has not changed any state.

## 10 · The permission model

This section is the **single source of truth** for every grant in this feature.
The tables sit together so the relationship, the effective permissions and the
attribute requirements cannot drift: §10.1 resolves the relationship, §10.2 gives
the permissions for that relationship, and §10.3 records the attribute scopes and
maps them to the permission each requires. No other section restates a grant; the
other sections reference these tables. The tables record the intended grant and
verify the annotations. Once the feature is implemented, **the code is
authoritative** and this spec is reference history; the long-running documentation
is generated from the entity annotations.

### 10.1 Relationship evaluation

| Object Type | Relationship | System user condition | Standard user condition | Effective role from `getRoles` |
| --- | --- | --- | --- | --- |
| Organisation | Steward | `SecurityIdentity.roles` contains `PFM_ORGANISATION_PROVISIONING` | `PFM_ORGANISATION_PROVISIONING` in the default organisation's role table, only when the current tenant is the default organisation, the default organisation is enabled, with an enabled `UserProfile` in the default organisation | `organisation_provisioning` |
| Organisation | Owner | `SecurityIdentity.roles` contains `ORG_ORGANISATION_OWNER` | An individual owner in the organisation's role table, with an enabled `UserProfile`, in an enabled organisation | `organisation_owner` |
| Organisation | Affiliated | `SecurityIdentity.roles` contains `ORG_ORGANISATION_MEMBER` | An enabled `UserProfile` entry, in an enabled organisation | `organisation_member` |
| Team — out of scope, design evidence | Steward | — | Owner in the organisation's role table, in an enabled organisation, with an enabled `UserProfile` | — |
| Team — out of scope, design evidence | Owner | — | Owner in the team's role table, team is enabled, in an enabled organisation, with an enabled `UserProfile` | `team_manager` (`ORG_TEAM_MANAGER`) |
| Team — out of scope, design evidence | Affiliated | — | Member in the team's role table, team is enabled, in an enabled organisation, with an enabled `UserProfile` | — |
| AuthenticationProfile | Steward | `SecurityIdentity.roles` contains `PFM_AUTHENTICATION_PROFILE_ADMIN` | `PFM_AUTHENTICATION_PROFILE_ADMIN` in the default organisation's role table, only when the current tenant is the default organisation, the default organisation is enabled, with an enabled `UserProfile` in the default organisation | `authentication_profile_admin` |
| AuthenticationProfile | Owner | — | The record's OIDC issuer and subject match the caller | — |
| UserProfile | Steward | `SecurityIdentity.roles` contains `ORG_USER_ADMIN` | An individual owner or an individual `ORG_USER_ADMIN` holder in the same organisation (with an enabled `UserProfile`, in an enabled organisation) | `organisation_user_admin` |
| UserProfile | Owner | — | Self (the requested identifier equals the caller's identity), with an enabled `UserProfile`, in an enabled organisation | — |
| UserProfile | Affiliated | — | An enabled target `UserProfile` in the current organisation, the current organisation is enabled, and the caller's `UserProfile` in the current organisation is enabled | — |

- The **system-user** conditions carry no enabled-organisation condition; the
  **standard-user** Steward conditions require the default organisation (the
  current tenant) to be enabled, like Owner and Affiliated (F14). A person holding
  `PFM_ORGANISATION_PROVISIONING` or `PFM_AUTHENTICATION_PROFILE_ADMIN` in the
  default organisation resolves `NONE` when the default organisation is disabled;
  a passed provisioning role in a system context still resolves `STEWARD`.
- **System user** is the internal identity minted by a privileged request
  (`IdType.SYSTEM`); its `SecurityIdentity.roles` are exactly the roles passed into
  `executePrivilegedRequestForOrganisation`; it has no identifier and no user facts.
  **Standard user** is a person resolved in the request's tenant. The **System user**
  column is the internal `IdType.SYSTEM` identity only; a standard user's role comes
  from the role table, never from `SecurityIdentity.roles`. The two columns are
  alternative routes, not an ordering.
- The **effective role** column is the `getRoles()` presentation projection; it is
  never an authorisation input, is not a stored grant and does not change this
  table. The names are the `Role` serial codes (`@SerialName`); the enum constants
  are `ORG_ORGANISATION_OWNER`, `ORG_ORGANISATION_MEMBER`, `ORG_TEAM_MANAGER`,
  `ORG_USER_ADMIN`, `PFM_ORGANISATION_PROVISIONING` and
  `PFM_AUTHENTICATION_PROFILE_ADMIN`, with the serial codes `organisation_owner`,
  `organisation_member`, `team_manager`, `organisation_user_admin`,
  `organisation_provisioning` and `authentication_profile_admin`. Every one is
  presented by `getRoles()` when its conditions hold, `ORG_USER_ADMIN` included. A
  role row stores the serial code (§6.2.2).
- A `PFM_*` row on a non-default organisation confers nothing; a `PFM_*` row on the
  default organisation is read only when the current tenant is exactly the default
  organisation, regardless of the target object's schema. A team-held row does not
  resolve until the team model expands membership; only individual holders resolve
  in this feature (§4.6).
- The Team rows are **out of scope — design evidence**; the Team permission block
  in §10.2.4 records the design evidence only and is not implemented by this
  feature.
- A `team_member` role could exist for completeness, but it is **not** returned
  from `getRoles()`: almost everyone holds it and it has no frontend effect. This
  feature does not add it to the `Role` enum.

### 10.2 Effective permissions

The relationship comes from §10.1. Each lookup is explicit and closed-world: a
permission absent from the row is not permitted, and no grant implies another. The
system identity's permissions are the row for the relationship §10.1 resolves from
its passed roles; there is no identity-kind grant. §10.2.1, §10.2.2 and §10.2.3 are
the **implemented** matrices; §10.2.4 is **design evidence only**, owned by the
team design, and is not implemented by this feature.

#### 10.2.1 Organisation

* managed by "Organisation"

| Permission \ Role | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| Create | Yes | — | — | Depends¹ |
| Delete | Yes | Depends² | — | — |
| Read | Yes | Yes | Yes | — |
| Read Full | Yes | Yes | — | — |
| Update | Yes | Yes | — | — |
| Update Full | Yes | — | — | — |

¹ `CREATE` for `NONE` is granted **only when multi-organisation and
self-provisioning are both enabled**. It is composed into the permission map once
at startup from the deployment configuration, not checked at runtime.

² `DELETE` for `OWNER` is granted **only when multi-organisation and
self-provisioning are both enabled**. It is composed into the permission map once
at startup from the deployment configuration, not checked at runtime.

- The default organisation should not be disabled (F19).
- No organisation-delete operation exists (F20); a later one must consider the
  default organisation separately.
- `OrganisationService.state` checks `READ_FULL`; the Steward and Owner rows both
  carry it.

#### 10.2.2 AuthenticationProfile

* managed by "AuthenticationProfile"

| Permission \ Role | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| Create | Yes | Yes¹ | — | — |
| Delete | Yes | — | — | — |
| Read | Yes | Yes | — | — |
| Read Full | Yes | Yes | — | — |
| Update | Yes | Yes | — | — |
| Update Full | Yes | — | — | — |

¹ The `OWNER` `CREATE` is a **self-create only**. `OWNER` is resolved for an
`AuthenticationProfile` only when the requested identifier equals the caller's own
identity, so this permits the first sign-in
(`getAndSyncAuthenticationProfile` → `AuthenticationProfileService.create`) to
create the caller's own profile and nothing else. It is not a privilege escalation.

The attribute sets are in §10.3.6: `email` is `READ_FULL`, `enabled` is
`UPDATE_FULL`, and so on.

The self-read is authorised by `OWNER` (the requested identifier equals the
caller's own). There is no peer relationship on `AuthenticationProfile`: a member's
display information is authorised on the `UserProfile` `AFFILIATED` relationship
(§10.1, §10.2.3). In this feature the `AuthenticationProfile` calls are the
self-read (in the platform schema) and the platform administrator's `STEWARD`; the
peer case is a future organisation-scoped endpoint.

The `OWNER` relationship does not assert `AuthenticationProfile.enabled`: a caller
that needs that fact **MUST** read `enabled` (`READ_FULL`), and no service may
treat a passing self-`OWNER` check as proof that the account is not banned — the
ban is enforced at the sign-in endpoint and, for existing sessions, at session
timeout.

#### 10.2.3 UserProfile

* managed by "UserProfile"

| Permission \ Role | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| Create | Yes | — | — | — |
| Delete | Yes | Yes¹ | — | — |
| Read | Yes | Yes | Yes | — |
| Read Full | Yes | Yes | — | — |
| Update | Yes | Yes | — | — |
| Update Full | Yes | — | — | — |

¹ `OWNER` cannot change `enabled` (`FULL` update); `STEWARD` (`UPDATE_FULL`) can.
An individual `ORG_USER_ADMIN` holder maps to `STEWARD`; the team-held grant is
deferred with the team model. If a caller is both an organisation owner and the
self, `STEWARD` applies. Management of the profile (including the self `DELETE`
operation) is out of scope (§2).

An `AFFILIATED` caller passes `READ` and fails `READ_FULL`. A peer read of personal
information **MUST** be the ADR-0066 access-checked identity read: the platform
identity joined to the **target's** enabled `UserProfile` in the current
organisation. The enabled condition is enforced in the join itself (ADR-0066), in
addition to the `UserProfile` `AFFILIATED` check that authorises the call; a
platform row selected by identity UUID alone **MUST NOT** be returned, and the
response exposes only the fields needed for presentation. The peer case is a future
organisation-scoped endpoint.

#### 10.2.4 Team — design evidence (out of scope)

* managed by "Team" (design evidence)

| Permission \ Role | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| Create | Yes | — | — | Maybe |
| Delete | Yes | Yes | — | — |
| Read | Yes | Yes | Yes | Yes |
| Read Full | Yes | Yes | Maybe | — |
| Update | Yes | Yes | — | — |
| Update Full | Yes | Yes | — | — |

This block is **design evidence only**. It is **out of scope** and owned by the
team design; this feature does not implement it. The `Maybe` and `—` cells are
unsettled design evidence, not grants and not footnotes: they do not imply a
permission that exists today. No Team entity or Team attribute scopes are added by
this feature (§10.3).

### 10.3 Attribute requirements

This is the **single attribute-scope section**. It records the `@AttributeScope`
value of every changed in-scope field — `NORMAL`, `FULL` or `NEVER` on each axis —
in one subsection per table, each naming the `PermissibleEntity` that controls
access; an inherited field whose value does not change is marked
`inherited/no change`. The
annotations are not enforcement: once implemented, the code is authoritative
(§4.8). `NORMAL` maps to `READ`/`UPDATE` in the matrix, `FULL` to
`READ_FULL`/`UPDATE_FULL`, and `NEVER` is the restriction scope: no read (or no
update) is allowed on that axis; no permission satisfies it (there is no
`READ_NEVER`/`UPDATE_NEVER` permission; F2). The `update`
scope is the permission axis, not an edit surface.

#### 10.3.1 Organisation

* managed by "Organisation"

| Field | Read | Update |
| --- | --- | --- |
| `name` | `NORMAL` | `NORMAL` |
| `enabled` | `NORMAL` | `FULL` |
| `settings` | `NORMAL` | `NORMAL` |
| `identityProviders` | `FULL` | `NORMAL` |
| `roles` (§6.2.2) | `FULL` | `NORMAL` |
| `id` | inherited/no change | inherited/no change |
| `created` | inherited/no change | inherited/no change |
| `updated` | inherited/no change | inherited/no change |
| `version` | inherited/no change | inherited/no change |

The `OrganisationSetting` row's `key` and `value` are `NORMAL`/`NORMAL`; the
settings read endpoints (`GET /organisation/settings` and
`GET /organisation?hydrate=settings`) go through `OrganisationService.get(hydrate)`;
the `settings` hydration option requires full read, so they check `READ_FULL` (the
rows include the `FULL` `created`/`updated` timestamps); `getSetting` and
`getSettings(keys)` return values only and check `READ` (§6.2.4).

#### 10.3.2 OrganisationIdentityProvider

* managed by "Organisation"

| Field | Read | Update |
| --- | --- | --- |
| `name` | `NORMAL` | `NORMAL` |
| `url` | `FULL` | `NORMAL` |
| `clientId` | `FULL` | `NORMAL` |
| `clientSecret` | `NEVER` | `NORMAL` |
| `enabled` | `FULL` | `NORMAL` |
| `order` | `FULL` | `NORMAL` |
| `id` | inherited/no change | inherited/no change |
| `created` | inherited/no change | inherited/no change |
| `updated` | inherited/no change | inherited/no change |
| `version` | inherited/no change | inherited/no change |

**`clientSecret`.** The read restriction is a no-op on the
identity provider because the secret is not persisted there — it is held in the
credential provider (out of scope); the field is not persisted
(`jakarta.persistence.Transient`) and the entity's serialiser marks it write-only.
The secret is retrieved from the credential vault when needed (internal, out of
scope).

#### 10.3.3 IdentityProviderIndex

* managed by "Organisation"

| Field | Read | Update |
| --- | --- | --- |
| `organisationId` | `FULL` | `NORMAL` |
| `id` | `NORMAL` | `NEVER` |
| `created` | inherited/no change | inherited/no change |
| `updated` | inherited/no change | inherited/no change |
| `version` | inherited/no change | inherited/no change |

`AutoKeyedEntity.id` currently carries no `@AttributeScope`, so it defaults to
`NORMAL`/`NORMAL`; the annotation **MUST** be added (`read = NORMAL, update = NEVER`)
to match `KeyedEntity.id` — an identifier is generated and never updated. It is
**not** a `PermissibleEntity` and does not need to be, because every check is
requested on `Organisation`, never on the row.

The index lookup itself is **not** an authorisation-controlled read:
`IdentityProviderIndexService.get` is called before authentication to map a
provider identifier the caller already holds to the organisation that owns it,
scoped to the default organisation and the current tenant only. It returns the row
to internal code, never to the interface. The `organisationId` `FULL` scope records
the value's sensitivity if it were ever exposed; it is not a check on this internal
lookup, and the attribute documentation does not report it as an unchecked read.

#### 10.3.4 UserProfile

* managed by "UserProfile"

| Field | Read | Update |
| --- | --- | --- |
| `enabled` | `NORMAL` | `FULL` |
| `settings` | `FULL` | `NORMAL` |
| `id` | inherited/no change | inherited/no change |
| `created` | inherited/no change | inherited/no change |
| `updated` | inherited/no change | inherited/no change |
| `version` | inherited/no change | inherited/no change |

The provisioning create of `UserProfile` rows is out of scope; no system-identity
mapping is defined for it (see §12.4).

`UserProfile.settings` is `FULL` on read so an `AFFILIATED` member cannot read a
peer's settings through the blanket `READ` grant (§10.2.3); Steward and Owner hold
`READ_FULL`. Any future `UserProfile` field added for peer display **MUST** be
checked against the `AFFILIATED` `READ` grant before its read scope is left
`NORMAL`.

#### 10.3.5 OrganisationRole

* managed by "Organisation"

| Field | Read | Update |
| --- | --- | --- |
| `role` | `NORMAL` | `NEVER` |
| `holderId` | `NORMAL` | `NEVER` |
| `holderType` | `NORMAL` | `NEVER` |
| `created` | inherited/no change | inherited/no change |
| `updated` | inherited/no change | inherited/no change |

The role row is part of the `Organisation` aggregate; the governing type is
`Organisation` (§4.8). The collection's `FULL` read governs access (§10.3.1); the
row fields are the payload and are read `NORMAL`. They are not individually
updatable (`NEVER` — the row fields are immutable): grants are added and removed
through the collection, whose `Organisation.roles` update is `NORMAL`. The
collection's `FULL` read has a matching `READ_FULL` row in §10.2.1.

#### 10.3.6 AuthenticationProfile

* managed by "AuthenticationProfile"

**`AuthenticationProfile`** (governs itself):

| Field | Read | Update |
| --- | --- | --- |
| `name` | `NORMAL` | `NORMAL` |
| `familyName` | `NORMAL` | `NORMAL` |
| `givenName` | `NORMAL` | `NORMAL` |
| `email` | `FULL` | `NORMAL` |
| `issuer` | `FULL` | `NEVER` |
| `issuerSubject` | `FULL` | `NEVER` |
| `enabled` | `FULL` | `FULL` |
| `organisations` | `FULL` | `NORMAL` |
| `id` | inherited/no change | inherited/no change |
| `created` | inherited/no change | inherited/no change |
| `updated` | inherited/no change | inherited/no change |
| `version` | inherited/no change | inherited/no change |

The **`update` scope is the permission axis, not an edit surface.** The OIDC claim
sync (`SecurityHelpers.getAndSyncAuthenticationProfile`) is the only writer of
`name`, `familyName`, `givenName` and `email`; it refreshes them from the id-token
claims as a projection refresh. There is no user-facing form, and the sync is not a
permission-governed user edit (§4.8). It still runs through the authoriser as the
identity's own `OWNER` with `UPDATE` (§6.2.4); it does not require `UPDATE_FULL`.

### 10.4 Isolation

Isolation is by schema (ADR-0052) with the one access-checked identity read
(ADR-0066). It is already implemented and is not restated here.

## 11 · Testing scenarios

### 11.1 Positive

- A Steward passes every check the matrix grants for that object type.
- An Owner passes `READ`, `READ_FULL` and `UPDATE`; a self `OWNER` on an
  `AuthenticationProfile` also passes `CREATE` (the self-create rule, §10.2).
- An Affiliated principal passes `READ` and fails `READ_FULL`.
- Creation with a null identifier is permitted where the matrix allows it.
- A permitted check returns `Uni<Unit>` and changes no state.
- An individual `ORG_ORGANISATION_OWNER` role row resolves the caller to `OWNER`
  when the caller's `UserProfile` is enabled and the organisation is enabled.
- A person holding `PFM_ORGANISATION_PROVISIONING` in an enabled default
  organisation, with an enabled `UserProfile`, resolves `STEWARD` and receives
  exactly the `STEWARD` row of §10.2; a system identity passing
  `PFM_ORGANISATION_PROVISIONING` resolves `STEWARD` on any tenant it is minted
  for, with no enabled-organisation condition.
- In an enabled default organisation's context, an individual `PFM_*` row in the
  `OrganisationRole` table resolves the mapped platform role, even when the target
  object is in the platform schema (`PFM_AUTHENTICATION_PROFILE_ADMIN` governs
  `AuthenticationProfile`); a team-held row does not resolve until the team model
  exists.
- A default-organisation `PFM_AUTHENTICATION_PROFILE_ADMIN` row resolves only while
  the tenant is the default organisation and the default organisation is enabled:
  it grants `STEWARD` on the `AuthenticationProfile` there, and does not resolve in
  another organisation or in a disabled organisation.
- `AuthenticationProfileService.get` requires `READ_FULL`;
  `updatePersonalInformation` writes only the `NORMAL`-update fields and never
  `enabled`, `issuer` or `issuerSubject`.
- `OrganisationService.getSetting` and `getSettings(keys)` check `READ`; the
  `settings` hydration option requires full read, so the settings read endpoints
  check `READ_FULL`.
- The internal system identity reads the sign-in configuration in the selected
  tenant: `ORG_ORGANISATION_OWNER` for `getIdentityProviders`/`getIdentityProvider`
  (`READ_FULL`) and `ORG_ORGANISATION_MEMBER` for `getSettings(keys)` (`READ`), and is
  denied any object operation the passed role does not grant. `state()` is a
  normal `READ_FULL` check.
- The system-identity mapping matches §10.1 and the permissions match §10.2: a bare
  system identity (no role) is `NONE`, and each passed role receives exactly its
  §10.1 relationship row and §10.2 permission row.
- `createOrganisation` mints the provisioning request scope, creates the schema,
  checks the state (`READ_FULL`), and creates the organisation **and its initial
  identity providers**; the caller-entitlement check is a known, unasserted gap.
- A first sign-in creates the caller's own `AuthenticationProfile` and refreshes
  its name and email from the claims, without a user-facing form (the `OWNER`
  self-create rule, §10.2).
- A self `OWNER` on a `UserProfile` passes `READ`, `READ_FULL`, `UPDATE` and
  `DELETE` when their own profile and organisation are enabled; an organisation
  owner or an individual `ORG_USER_ADMIN` holder (`STEWARD`) passes all six. An
  individual `ORG_USER_ADMIN` holder, and a system identity passing
  `ORG_USER_ADMIN`, resolve `STEWARD` on a `UserProfile` and pass all six,
  including `UPDATE_FULL`; a team-held `ORG_USER_ADMIN` row does not resolve until
  the team model exists. An individual `ORG_USER_ADMIN` row in organisation A
  resolves `STEWARD` there.
- `OrganisationService.get` checks `READ_FULL` when any requested hydration option
  requires full read (`settings`, `identityProviders` or `roles`) and `READ`
  otherwise; `state()` requires `READ_FULL` and passes for the Steward and Owner.
- With `Organisation.enabled = false`, an Owner, Affiliated or standard-user
  Steward relationship resolves `NONE` and the check is denied. A system identity
  passing `PFM_ORGANISATION_PROVISIONING` still receives the Steward row (including
  `state()`'s `READ_FULL`); the §10.1 system-user conditions carry no
  enabled-organisation condition.
- An Affiliated principal passes `getSetting`/`getSettings(keys)` (`READ`) and
  fails `READ_FULL`.
- A person whose `UserProfile` is disabled resolves `NONE` to the organisation and to
  their own `UserProfile`, whether or not they hold an owner role row.
- The annotations record the attribute scopes; the attribute documentation is
  generated from them.
- A caller whose `AuthenticationProfile` is disabled still resolves `OWNER` on
  their own `AuthenticationProfile`, so the claim sync can refresh their personal
  information; the ban is enforced at the login endpoint, which rejects the
  sign-in.
- A `UserProfile` `AFFILIATED` relationship resolves when the caller's and the
  target's `UserProfile` are both enabled in the current enabled organisation; the
  target's disabled `AuthenticationProfile` does not remove it.
- A caller whose `UserProfile` is disabled still resolves `OWNER` on their own
  `AuthenticationProfile` (the record is platform-scoped; F14 applies to
  organisation-scoped objects).

### 11.2 Negative

- A `NONE` principal is not permitted any permission.
- An Affiliated principal is not permitted `READ_FULL`.
- A check for a permission absent from the matrix is not permitted.
- A non-creation check with a null identifier fails.
- A failed check returns a `SecurityException` (a `Uni` failure), not a
  special-cased response.
- A team-held owner row does not resolve `OWNER` until the team model expands
  membership; the authoriser does not guess membership. A team-held
  `ORG_USER_ADMIN` row does not resolve `STEWARD` until then.
- An individual `ORG_USER_ADMIN` row in organisation A confers nothing in
  organisation B; the holder resolves `NONE` there.
- A `PFM_*` row on a non-default organisation confers nothing.
- A **bare** system identity (no passed role) resolves `NONE` and is denied
  `CREATE`, `READ`, `READ_FULL`, `UPDATE`, `UPDATE_FULL` and `DELETE`; a
  privileged request that passes `PFM_ORGANISATION_PROVISIONING` may exercise all
  six on the target tenant.
- A privileged request's passed role grants in that tenant only; the same role in
  another tenant grants nothing there.
- The missing caller-entitlement check on `createOrganisation` is a known gap, not
  a passing test: the entry point does not today verify the caller.
- A `PFM_*` row on the default organisation is not read when the current tenant is
  another organisation, and the default organisation should not be disabled (F19);
  no organisation-delete operation exists (F20).
- A platform-schema (group A) request has no organisation tenant, so it does not
  read the default organisation's rows: a default-organisation
  `PFM_AUTHENTICATION_PROFILE_ADMIN` row is not honoured there.
- A default-organisation `PFM_AUTHENTICATION_PROFILE_ADMIN` row does not resolve
  `STEWARD` on an `AuthenticationProfile` when the default organisation is
  disabled; the standard Steward condition requires an enabled organisation.
- A self `OWNER` cannot create an `AuthenticationProfile` for another identity:
  `OWNER` is resolved only when the requested identifier is the caller's own.
- A `STEWARD` passes `READ`, `READ_FULL`, `UPDATE`, `UPDATE_FULL` and `DELETE` on a
  disabled member's `UserProfile`; the target's `enabled` is not a condition in the
  UserProfile Steward row (in the self `OWNER` row the caller's own profile is the
  object).
- A **person** Steward (a `PFM_ORGANISATION_PROVISIONING` row in the default
  organisation, with an enabled `UserProfile`) resolves `NONE` on the default
  organisation when it is disabled; the standard Steward condition requires an
  enabled organisation as well as the enabled `UserProfile`. A passed
  `PFM_ORGANISATION_PROVISIONING` role in a system context still resolves
  `STEWARD` on a disabled organisation.
- An `AGENT` identity gets no grant by identity kind; an `ORG_*` value on a
  **user** identity's `SecurityIdentity.roles` confers nothing.
- A system identity with `ORG_ORGANISATION_MEMBER` is denied `READ_FULL`; one with
  `ORG_ORGANISATION_OWNER` is denied `CREATE` and `DELETE`. The mapping grants only
  the matrix row it names.
- A passed `ORG_ORGANISATION_OWNER` role in a privileged request resolves `OWNER`;
  a passed `ORG_ORGANISATION_MEMBER` resolves `AFFILIATED`. They resolve only through
  the system-identity mapping, never as a user role.
- With `Organisation.enabled = false`, an Owner's or standard-user Steward's
  relationship resolves `NONE` and is denied `READ`, `READ_FULL`, `UPDATE` and the
  conditional `DELETE`. A system identity passing `PFM_ORGANISATION_PROVISIONING`
  keeps the Steward row.
- A person whose `UserProfile` is disabled resolves `NONE` even when they hold an
  individual `ORG_ORGANISATION_OWNER` row; that owner resolves `NONE` on the
  `UserProfile` relation as well.
- A `UserProfile` `AFFILIATED` relationship does not resolve when either the
  caller's or the target's `UserProfile` is disabled, when the organisation is
  disabled, or when there is no organisation tenant.
- A caller with an enabled `UserProfile` in organisation A and no (or a disabled)
  `UserProfile` in organisation B resolves `NONE` on a `UserProfile` in B.

## 12 · Risks, issues and open questions

### 12.1 Risks

| # | Risk | Impact if it occurs | Probability | Impact |
| --- | --- | --- | --- | --- |
| — | None. | | | |

### 12.2 Issues

| # | Issue | Impact | Rating |
| --- | --- | --- | --- |
| I2 | The provisioning entry point (`createOrganisation`) does not verify the caller's entitlement; it is `internal` and currently called only from the startup initialiser. When an endpoint exposes it, the check must run in the caller's own identity before the privileged request is minted. | If it is ever exposed, an unentitled caller could provision an organisation; currently unreachable. | Medium |

### 12.3 Open questions

| # | Question |
| --- | --- |
| — | None. |

### 12.4 Concerns for later features

- The version increment on the `Organisation` when its settings change.
- `UserProfile` provisioning and population; the `AFFILIATED` relationship and the `UserProfile` self `OWNER` are fixture-tested until then.
- Peer display information: a future `UserProfile` representation may carry a transient display-name field populated from the platform identity by the ADR-0066 access-checked identity read (the platform identity joined to the target's enabled `UserProfile` in the current organisation, the enabled condition enforced in the join itself), authorised by the `UserProfile` `AFFILIATED` relationship. The field must be a read-only projection populated only by that join — never persisted, never written, and never a second source of truth for name or email (ADR-0056); its `@AttributeScope` and exposure, and its relation to ADR-0059's lighter-projection option, must be settled when it is added. There is no `AuthenticationProfile` peer relationship.
- A future member list authorised by `UserProfile` `AFFILIATED` must resolve the caller-side facts (the caller's `UserProfile` and the organisation enabled) once per request, not per row, and fetch the display identity in the same query (the ADR-0066 reason for the join); the per-check query is cheap, and the cache remains out of scope.
- The Team and Project role collections and matrices; the team-held role expansion; the team model; the Team settings policy.
- The role management interfaces (role assignment, owner management, role-management operations under `/organisation/roles`) and `ORG_USER_ADMIN` assignment. Those interfaces must validate the holder (an individual holder has a `UserProfile` in the organisation; a team holder is a team of the organisation), must not write a `PFM_*` row, and must advance the organisation's `updated` when a role row changes.
- The role read endpoints (presentation; not added in this feature):
  - `GET /organisation/roles` — the specific hydration that loads only the organisation's registered role grants and returns the list (not the organisation), in the same list shape as `GET /organisation/settings`. It returns `Organisation.roles` (`FULL` read, §10.3.1); the `roles` hydration option requires full read, so it checks `READ_FULL` on `Organisation`. The main entry `GET /organisation?hydrate=roles` (multiple hydrations, returns the organisation with its roles) is delivered by this feature.
  - `GET /auth/roles` — the caller's effective roles in the organisation, from `PlatformAuthoriser.getRoles()` (presentation only; never an authorisation input). The endpoint design is settled by the future feature: it needs the organisation context and the organisation schema, which is a business (group B/C) call, so a group A `/api/auth/*` path would need an explicit ADR-0064/API-AND-DATABASE exception; alternatively it is an organisation-scoped business endpoint carrying `X-Organisation-Id`. It returns `200` only when the organisation and the caller's profile are enabled; an unauthenticated caller is `401`, while a signed-in caller with no organisation access (no non-`NONE` relationship) is a `403`. The return is a straight output from `getRoles()`, which will perform all necessary authorisation and evaluation.
- Project, Process and ProcessInstance may need a grant set (or more relationship values) if their additive team grants cannot be expressed as one relationship.
- Platform-role assignment and provisioning; the default organisation
  disable/re-enable. Provisioning services for other organisations: a real user
  can hold `PFM_ORGANISATION_PROVISIONING` only in the default organisation, while
  system use of the passed role can target any organisation (§4.6). The services
  that manage **other** organisations (add, remove, enable, disable) are intended
  to be available to a user holding the role in the default organisation only, with
  the role evaluated in the default organisation's context; the target organisation
  may be disabled. How those operations are executed against the target
  organisation is not decided by this feature. Their authorisation and execution
  are future provisioning requirements and are not added by this feature.
- The cached authorisation and its invalidation.
- The attribute documentation generated from the annotations (the technical writer's static page).

## 13 · Exceptions to the architecture

**None accepted.** The role-derived system identity is **not** an exception. The
user confirmed on 2026-12-08 that ADR-0051 concerns the `Principal` (the
authentication context), while roles and the system/person distinction are
properties of the `SecurityIdentity`; an authorisation decision taken on the
`SecurityIdentity` is consistent with the record's consequence, and no ADR change
is proposed.

No deviation from `ARCHITECTURE-DECISIONS.md` or `API-AND-DATABASE.md` was found.

### 13.1 Architecture review record

Architect feedback that was **not** taken, with the resolution, so a re-review does
not loop. Accepted feedback is not recorded.

| Architect feedback | Resolution |
| --- | --- |
| ADR-0062 and CODING-STANDARDS §18.3 say the user profile is the single source of the locale; the empty `UserProfile` settings key set contradicts that. | Declined: locales are not implemented in this feature. When they are, they follow ADR-0062. The settings structure exists; no key is defined (§6.2). |
| ADR-0023 says roles are derived at sign-in and never assigned; stored role rows and per-request resolution contradict it. | Declined: teams do not exist yet, so there is no derived-role mechanism to conflict with. The only in-scope relation is the stored organisation-owner grant; ADR-0023 applies when teams are built. |
| Restore the §14 API-AND-DATABASE items for the `organisation_role` table, the `user_profile` table and `getSettings()` `READ_FULL`, and state the keyless table exception generally. | The API items are declined: the user removed them from §14 in the Cleanups; the table shapes are in §6.2 and the permission in §6.2.4. The general keyless `@ElementCollection` exception is added to the CODING-STANDARDS item in §14. |
| Record the inherited values of `id`/`created`/`updated`/`version` in the attribute-scope section. | Declined: the user directed that unchanged inherited fields are marked `inherited/no change` and their values are not restated; the base classes in the code are the reference (§10.3). |
| Record the removed "no authorisation check per row of a list" rule in §12.4 for later list features. | Declined: the user removed the rule (it is not strictly true); row-level authorisation is out of scope (§2, §6.3). |
| Describe future cross-organisation provisioning as a two-step model: user-side authorisation in the default organisation, then a system-context privileged request minted for the target tenant. | Declined: the execution mechanism for acting on the target organisation is not decided by this feature and may or may not use a privileged system context; §4.6 and §12.4 state only that a real user holds the role in the default organisation and that the target operation's authorisation and execution are a future provisioning requirement. |

## 14 · Proposed changes to the governing documents

The design proposes; the BA applies the approved changes at the end of planning.

- **CODING-STANDARDS.md:**
  - a keyless `@ElementCollection` row has no `id`: its natural key (a settings key
    or the role grant tuple) is its identity and equality — the documented
    exception to §9 and §10;
  - the persisted role code mapping: the stable `@SerialName` code, one converter
    and one serialiser;
  - the attribute-scope annotations: `@field:` placement, and `NEVER` as the
    restriction scope: no read (or no update) is allowed on that axis (it is not a
    data permission).
- **API-AND-DATABASE.md:**
  - a rule that all entity operations and repositories are stateless: no entity
    state is held across requests (the session-operation detail is in
    `CODING-STANDARDS.md` §10).

No governing document is edited during design.
