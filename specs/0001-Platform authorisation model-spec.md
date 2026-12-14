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
- the organisation-scoped `UserProfile` membership entity and its permission model
  (§6.2, §10);
- the user-profile administrator role, `ORG_USER_ADMIN`, and its `UserProfile`
  permission check (an individual holder and the system passed role; a team-held
  grant is deferred with the team model);
- the organisation and platform-role rules (§4.9);
- the Organisation, AuthenticationProfile and UserProfile matrices, as annotation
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
- assignment and management of `ORG_USER_ADMIN`;
- the `/organisation/roles` endpoint;
- SCIM, API keys, and the platform-role bootstrap;
- the audit framework;
- the Project, Process and ProcessInstance matrices;
- the owner-delegate team model;
- organisation isolation (ADR-0052, ADR-0066; already implemented);
- row-level authorisation.

## 3 · Relevant ADRs

ADR-0022 (OIDC identity), ADR-0023 (groups and derived roles), ADR-0024
(permission and ownership), ADR-0041 and ADR-0043 (authentication, authorisation
and organisation access), ADR-0047 (stateless backend), ADR-0051 (a principal is
the authentication context only), ADR-0052 (schema isolation), ADR-0054 (admission
cache), ADR-0056 (identity claims), ADR-0058 (additive migrations), ADR-0064
(organisation header), ADR-0066 (access-checked identity read), ADR-0067
(migrations generated from the model). Module placement follows ADR-0003 and
`common/AGENTS.md`. These are referenced, not restated. The new and changed
decisions are proposed in §14.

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
resolves no user facts, and it is not reachable by an external caller (F17).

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

Role evaluation and permission evaluation can both be costly, so caching is needed;
caching is out of scope. Permission evaluation is also expensive because the
relationship is fact-based (for example organisation membership) and is resolved from
the conditions in §10.1, so the resolution is a database query. Team settings are a
separate policy example (§4.9).

### 4.7 Performance rules before the cache

The cost and the caching position are in §4.6. Two performance rules hold
now, before the cache:

- An authorisation check **MUST NOT** be performed once per row of a list. A list
  is gated once, at the object or organisation level; any row narrowing is a query
  predicate, not a per-row authorisation check (row-level authorisation is out of
  scope).
- The unauthenticated sign-in path performs several privileged requests per call
  (the default organisation's providers, the current organisation's settings and
  providers, and the per-provider lookup). It is on the highest-traffic,
  unauthenticated path, so its cache is a **requirement** for the later cache
  spec, not an optimisation. Until then it is an enumeration/DoS surface already
  recorded in the code (ADR-0045, ADR-0057); this feature does not widen it.

### 4.8 Attribute-scope annotations

Two build-time annotations record the attribute sets. They are not enforcement:
once implemented, **the code is authoritative**, and this spec is reference
history. The documentor reads them to generate the attribute documentation and
validate the matrix (F25). The service requests the permission on the type it is
after (for example `checkObjectRead<Organisation>`); there is **no runtime
entity-to-governing-type map** — the `@PermissionScope` mapping is documentation
only.

- `@PermissionScope(governedBy = <PermissibleEntity>)` — class level, optional.
  Names the `PermissibleEntity` that governs the entity (the surrogate case, for
  example `OrganisationIdentityProvider` → `Organisation`). Absent = the entity
  governs itself when it implements `PermissibleEntity`.
- `@AttributeScope(read = ..., update = ...)` — field level (`@field:`),
  optional. `AccessScope` is `NORMAL` (the `READ`/`UPDATE` grant), `FULL` (the
  `READ_FULL`/`UPDATE_FULL` grant) or `NONE` (never on that axis). Both default to
  `NORMAL`.

The **`update` scope is the permission axis, not an edit surface.** It records the
axis on which a caller's permission is checked when a write path exists; it does
not mean the database column is immutable, and it does not create a user-facing
form (F23). Name, family name, given name and email are owned by the OIDC claims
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
- **Disabled organisation**: a disabled organisation can be read and re-enabled by
  the Steward (F19). Entry is refused at the next authorisation (the launch check,
  ADR-0044/ADR-0057) or session timeout; mapping the session and cache expiry events
  is out of scope for this spec. The named enable/disable update **MUST** advance the
  organisation's `updated` in the same transaction, so the organisation timestamp
  stays a reliable cache key. If the relationship is cached later, an enabled-state
  change must invalidate it.
- **The default organisation should not be disabled.** If it is, platform roles can
  only be granted through other platform credentials (out of scope), and the default
  identity providers are not shown. There is no physical lock: this is a
  recommendation with those consequences, not an invariant (F27). No
  organisation-delete operation exists in this feature (F28); a later one must
  consider the default organisation separately.
- **Disabled user profile**: a disabled member's profile remains administrable by a
  `STEWARD` (the target's `enabled` is not a condition in the Steward row), otherwise
  the flag would be irreversible. `AuthenticationProfile.enabled` (a platform ban) is
  distinct from `UserProfile.enabled` (membership): a banned profile cannot sign in,
  so the per-call check need not join the authentication profile and the sign-in
  rejects the entry; an `AuthenticationProfile` self check runs in a group A request
  with no organisation tenant, so it does not look up a `UserProfile`. An existing
  session is left to timeout; that is out of scope.
- **Last active owner (model invariant).** An organisation that has at least one
  individual `ORG_ORGANISATION_OWNER` row **MUST** retain at least one whose
  `UserProfile` is enabled (F16). "Active" is the profile's `enabled` only; the
  organisation's own `enabled` state is not part of it. The invariant applies to
  **every** path that removes an owner row or disables a profile: `removeOwner`, the
  profile enable/disable operation, the owner's own leave, an administrator removing
  a member's profile, and a later directory-sync disable (ADR-0043). The check and
  the write are one transaction that serialises the organisation's owner set (a row
  lock or a conditional write), not a read-then-write pre-check. The Steward's
  `UPDATE` is a platform provisioning authority, not a replacement for the
  organisation's own administration; a provisioned organisation must always have
  an active owner. `UserProfile` is unpopulated in this feature, so the invariant is
  exercised with fixtures until provisioning lands; seeding the first owner is part
  of the provisioning flow, which is out of scope.
- **`PFM_PLATFORM_ADMIN`**: no grant; it is reserved for process-runner
  allocation.
- **AuthenticationProfile peer**: the `organisations` pointer is a cache, not
  the authority; the peer read is the ADR-0066 access-checked identity read
  (§10.2.2).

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
because it would be a security bypass (F29). The §10.1 conditions are resolved from
the current identity in the request's tenant and from the object; a `UserProfile`
can be enabled in one organisation and disabled in another, so the identity side is
per tenant.
The resolution is the costly part and is designed to be separable so it can be
cached later; the `enabled` state is part of the same authorisation fact set. The
relationship cache key includes the caller's identity and the tenant, and a
`UserProfile` enable/disable must invalidate that identity's entries in that
organisation (ADR-0054). Caching itself is a later spec.

### 6.2 Data models

- **`UserProfile`** — organisation schema; the enabled membership of an identity
  in an organisation, keyed by the identity UUID (one row per identity per
  organisation; no cross-schema foreign key, ADR-0066). It implements
  `PermissibleEntity` (F12): an organisation owner is its administrator by default,
  but in an enterprise the owner may be a business team while user administration
  is an IT team, so user administration can be delegated through the `ORG_USER_ADMIN`
  role; an individual role-table grant of that role gives the holder `STEWARD` on
  the `UserProfile`, and a team-held grant is deferred with the team model. Its
  fields, annotations and setting keys are in the implementation plan. Its **provisioning is out of
  scope**, so the `AFFILIATED` Organisation relationship — and the `UserProfile`
  self `OWNER` case — is unreachable in a running system until the
  invitation/profile provisioning feature populates the row; this feature provides
  the table, the repository and the resolution, and its tests use fixtures.
- **The generic role structure** — two interfaces and one embeddable holder shape,
  mirrored from the settings interfaces (`SettingsEntity` /
  `SettingsHolderEntity`) (F11). It is built for `Organisation`
  (`organisation_role`); the `Team` and `Project` collections are deferred. It is
  **separate from `PermissibleEntity`** for now.
- **`AuthenticationProfile`** — existing, no change.

No new APIs.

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
`@Embeddable` implementing `RoleHolderEntity`:

| Field | Type | Mapping |
| --- | --- | --- |
| `role` | `Role` | constrained string carrying the role's **stable code** (its `@SerialName` value, for example `organisation_owner`), never the Kotlin enum name; a JPA converter and a serialiser map it, mirroring a settings key (CODING-STANDARDS §9); not null |
| `holderId` | `UUID` | the individual identity UUID or the delegate team UUID; not null; no database foreign key (an individual lives in the platform schema, ADR-0066, and a shared embeddable cannot carry a conditional team key) |
| `holderType` | `RoleHolderType` | constrained string (`individual` / `team`), declared as the enum's stable codes and mapped by a converter, mirroring `role`; not null |
| `created`, `updated` | `Instant` | inherited from `CommonCollection` |

`OrganisationRole` is `@Serializable`: it is passed to the UI for management, and
any `@Entity` should be `@Serializable`. It defines `equals`/`hashCode` on the
**full grant tuple** (`role`, `holderId`, `holderType`), not on a technical
identifier: a keyless `@ElementCollection` row's identity is its grant tuple. This
is the one documented exception to "equality uses the technical identifier"
(CODING-STANDARDS §9, §14). If equivalence is needed, add `isSameRoleAs`; there is
no stated need: the unique constraint prevents duplicates, the frontend controls
the set, and the backend may let the database unique-constraint error surface — no
pre-insert check.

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

`Organisation.roles` is read `FULL` and update `NORMAL` (§10.3.1): the owner must
be able to manage the roles (F13). If an Organisation hydration includes `roles`, it is
returned; the read permission upgrades to `FULL` for that hydration (note the
complexity). An `/organisation/roles` endpoint will exist for management; it is
out of scope here and is context only.

An organisation's **owners** are individual rows:
`(role = ORG_ORGANISATION_OWNER, holderType = INDIVIDUAL, holderId = <identity>)`.
A **delegate team** is a team-type row in the same collection:
`(role = ORG_ORGANISATION_OWNER, holderType = TEAM, holderId = <team>)`. The same
shape stores every other grant. In this feature the authoriser resolves
**individual** holders; a team row is stored but its expansion into the team's
members is deferred with the team model (§12). A role row on a non-default
organisation grants only that organisation's business role; it never grants a
platform role (§4.6). An individual `PFM_*` row on the **default** organisation is
a platform-role grant, read only when the current tenant is the default
organisation; a `PFM_*` row on any other organisation confers nothing, and a
team-held `PFM_*` row is deferred with the team model.

**Write rules.** The role collection has no interface in this feature; an
`/organisation/roles` endpoint will exist for management but is out of scope
(context only). Its only writers here are internal service paths (owner management
in the implementation approach, and test fixtures), and they are subject to these
rules (F15).

- A role add **MUST** name a holder that is known in the current organisation: an
  individual holder **MUST** have a `UserProfile` row in the current tenant. A grant
  to an arbitrary UUID must not be accepted, because it would pre-position a grant
  for an identity that is not a member (and could be claimed later). This feature
  has no team model, so its write path **MUST NOT** create a team holder; when the
  team model exists, a team holder **MUST** be a team of the current organisation.
- This feature **MUST NOT** write a `PFM_*` row: platform-role assignment is out of
  scope, and a generic role-write path must not be able to create a platform-role
  grant.
- The write is a **direct row insert/delete** in the stateless transaction, the same
  pattern the settings rows use; it does not load and mutate the collection.

**Version advance.** Adding or removing a role row MUST advance the owning
object's `updated` in the same transaction (F14), so the owning object's timestamp
remains a reliable cache key (ADR-0054, later spec). The write MUST NOT rely on
Hibernate to infer an owner update from an element-collection change; the service
that performs the add/remove touches the owner explicitly (one `UPDATE` of the
organisation row, setting `updated`, and `record_version` if the owner's optimistic
lock is to cover the role change). A duplicate grant is rejected by the unique
constraint; the backend does not pre-check it and may let the database
unique-constraint error surface (F14). Removing the last active individual
`ORG_ORGANISATION_OWNER` row, or disabling the profile of the last active one, is
refused (§4.9). Because the owner's `updated` is
organisation-wide, an owner change invalidates every cached authorisation entry for
that organisation; the later cache spec must treat that granularity as the
invalidation key.

#### 6.2.3 Attribute scopes

The attribute-scope tables and the notes that qualify them are consolidated in
§10.3. This section does not repeat them; §10.3 is the single attribute-scope
section, and the documentor validates the values there.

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
  **MUST NOT** write `enabled` (`FULL`) or `issuer`/`issuerSubject` (`NONE`). Its
  only caller is the claim sync; it **MUST NOT** be exposed as an HTTP write
  (§4.8).
- `AuthenticationProfileService.create` is reached by the first sign-in sync. It
  pre-assigns the identity's own UUID and checks `CREATE`; the `OWNER` grant is the
  self-create rule in §10.2.
- A self-service `UserProfileService` (when present) reads and updates the caller's
  own profile as `OWNER`; its delete/leave is `DELETE` as `OWNER`. The organisation
  owner and an individual `ORG_USER_ADMIN` holder are `STEWARD` (F30, F31); a
  team-held grant is deferred with the team model.
- `Organisation.settings` is `READ`/`UPDATE`: `OrganisationService.getSetting` and
  `getSettings(keys)` check `READ`. `getSettings()` checks `READ_FULL`, because it
  returns the collection rows including the `FULL` `created`/`updated` timestamps
  (§4.1).
- `OrganisationService.state` checks `READ_FULL`, because `enabled` is returned in
  the state (F21). Its callers are the sign-in path (passed `ORG_ORGANISATION_OWNER` →
  `OWNER`) and `createOrganisation` (passed `PFM_ORGANISATION_PROVISIONING` →
  `STEWARD`); both rows carry `READ_FULL` in §10.2. The passed `ORG_*` role resolves
  `NONE` when the organisation is disabled, so the sign-in `state()` read fails on a
  disabled organisation; the provisioning Steward's condition requires only
  existence, so it still passes.
- `OrganisationService.get` checks `READ`; when the request hydrates
  `identityProviders` or `roles` (both `FULL` reads) it **MUST** also establish
  `READ_FULL`.
- `OrganisationService.getIdentityProviders` and `getIdentityProvider` check
  `READ_FULL` (they return `identityProviders` and its `FULL` fields).
- `OrganisationService.addIdentityProvider` checks `UPDATE` (the `identityProviders`
  update axis is `NORMAL`).
- `OrganisationService.create` checks `CREATE` on the new organisation. The
  identity providers created with it go through `addIdentityProvider`, which checks
  `UPDATE`; the provisioning Steward holds it, so the create path works.
- The owner-management add/remove checks `UPDATE` on `Organisation`, writes the
  single row, touches the organisation and applies the invariants in §4.9/§6.2.2.

### 6.3 State flows

The flow depends on the object and service being checked, not on the API group:

- **Organisation-scoped objects** (Organisation, Team, Project,
  `IdentityProviderIndex`): establish the caller's Organisation relationship from
  §10.1, then resolve the object's relationship and read its permission from §10.2.
- **Self-scoped records** (AuthenticationProfile): evaluate the caller's
  relationship to the record itself from §10.1 and read the permission from §10.2.
- **`UserProfile`**: resolve the caller's relationship to the profile from §10.1 and
  read the permission from §10.2.3. The self `DELETE` removes the membership
  record (leave the organisation): referential integrity may require a soft delete /
  membership removal rather than a physical row delete, while the authorisation
  semantics remain `DELETE` (§12). The provisioning create is out of scope and has
  no system-identity mapping.
- **Platform roles** reach the check through the two ways in §4.6; the mapping and
  the default-organisation condition are in §10.1, and the grant is §10.2. A check
  never escapes the tenant, and an `ORG_*` value on a **user** identity grants
  nothing.
- **The privileged request identity** is the internal system identity; its
  relationship is the §10.1 row for the passed role (a bare identity resolves
  `NONE`) and its permissions are §10.2 (F17). It has no identifier and no
  `UserProfile`. The identity is minted only inside
  `SecurityHelpers.executePrivilegedRequestForOrganisation`, is never
  caller-controlled, and its role grants only in the tenant it was minted for.

Row-level authorisation is not part of this framework.

### 6.4 API contracts

No new APIs. Services that perform operations must call the authoriser; the exact
service changes are in the implementation plan.

## 7 · Screens

none. Backend and documentation only.

## 8 · Requirements

Requirements use RFC 2119 keywords.

### 8.1 Functional requirements

The business facts are numbered `F1`, `F2`, …; the numbering is stable, and a gap
marks a technical fact moved to the prose section that explains it. The rest of the
spec references the number instead of restating the fact.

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
- **F8** A `PFM_*` role can be granted to an actual user **only in the default
  organisation**; a user who switches to a non-default organisation does not see it.
- **F9** Platform roles **MUST** be evaluated per request and **MUST NOT** be held
  for the session's life.
- **F11** Roles are stored as grants on the object they belong to.
- **F12** A `UserProfile` is an authorisation-checked object.
- **F13** The organisation owner can read and manage the role assignments.
- **F14** A role change **MUST** invalidate cached authorisation for the
  organisation.
- **F15** A role grant **MUST** name a holder that belongs to the organisation, and
  this feature **MUST NOT** assign platform roles.
- **F16** An organisation that has at least one individual owner **MUST** retain at
  least one active owner: an owner row whose user profile is enabled. The
  organisation's own enabled state is not part of "active".
- **F17** A privileged operation **MUST** use only the authority it needs, scoped to
  one organisation.
- **F19** A disabled organisation **MUST** deny every person a relationship to it;
  the platform Steward remains able to re-enable it. A person whose user profile is
  disabled **MUST** have no relationship to any organisation-scoped object.
- **F21** Reading the organisation state **MUST** require full read permission.
- **F23** A person's name and email **MUST NOT** be editable by a user in Hamoni.
- **F25** The attribute documentation **MUST** be generated from the code and
  validated against the matrix.
- **F26** No new APIs; services **MUST** call the authoriser before an operation.
- **F27** The default organisation **SHOULD NOT** be disabled.
- **F28** No organisation-delete operation exists in this feature.
- **F29** The authoriser **MUST NOT** accept a caller-supplied identity or holder;
  it always evaluates the current identity.
- **F30** A profile is administered by the organisation owner or an individual
  `ORG_USER_ADMIN` holder; the person manages and leaves their own.
- **F31** A self owner **MUST NOT** be able to enable or disable the profile; only
  the administrator can.

### 8.2 Non-functional requirements

- An authorisation check **MUST** not block or slow a request (ADR-0032, ADR-0033).
- An authorisation check **MUST** be stateless: the credential identifies the caller
  only (ADR-0047).
- An authorisation check **MUST** be confined to the current organisation; isolation
  is by schema (ADR-0052, ADR-0064, ADR-0066).
- An authorisation check **MUST** use the platform's existing persistence and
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
| Organisation | Steward | `SecurityIdentity.roles` contains `PFM_ORGANISATION_PROVISIONING` | `PFM_ORGANISATION_PROVISIONING` in the default organisation's role table, only when the current tenant is the default organisation, with an enabled `UserProfile` in the default organisation | — |
| Organisation | Owner | `SecurityIdentity.roles` contains `ORG_ORGANISATION_OWNER` | An individual owner in the organisation's role table, with an enabled `UserProfile`, in an enabled organisation | `organisation_owner` |
| Organisation | Affiliated | `SecurityIdentity.roles` contains `ORG_ORGANISATION_MEMBER` | An enabled `UserProfile` entry, in an enabled organisation | `organisation_member` |
| Team — out of scope, design evidence | Steward | — | Owner in the organisation's role table, in an enabled organisation, with an enabled `UserProfile` | — |
| Team — out of scope, design evidence | Owner | — | Owner in the team's role table, team is enabled, in an enabled organisation, with an enabled `UserProfile` | `team_manager` (`ORG_TEAM_MANAGER`) |
| Team — out of scope, design evidence | Affiliated | — | Member in the team's role table, team is enabled, in an enabled organisation, with an enabled `UserProfile` | — |
| AuthenticationProfile | Steward | `SecurityIdentity.roles` contains `PFM_AUTHENTICATION_PROFILE_ADMIN` | `PFM_AUTHENTICATION_PROFILE_ADMIN` in the default organisation's role table, only when the current tenant is the default organisation, with an enabled `UserProfile` in the default organisation | — |
| AuthenticationProfile | Owner | — | The record's OIDC issuer and subject match the caller, with an enabled `AuthenticationProfile` | — |
| AuthenticationProfile | Affiliated | — | A linked **enabled** `UserProfile` in the same enabled organisation, with an enabled caller `UserProfile` in the current organisation | — |
| UserProfile | Steward | `SecurityIdentity.roles` contains `ORG_USER_ADMIN` | An individual owner or an individual `ORG_USER_ADMIN` holder in the same organisation (with an enabled `UserProfile`, in an enabled organisation) | — |
| UserProfile | Owner | — | Self (the requested identifier equals the caller's identity), with an enabled `UserProfile`, in an enabled organisation | — |

- **System user** is the internal identity minted by a privileged request
  (`IdType.SYSTEM`); its `SecurityIdentity.roles` are exactly the roles passed into
  `executePrivilegedRequestForOrganisation`; it has no identifier and no user facts.
  **Standard user** is a person resolved in the request's tenant. The **System user**
  column is the internal `IdType.SYSTEM` identity only; a standard user's role comes
  from the role table, never from `SecurityIdentity.roles`. The two columns are
  alternative routes, not an ordering.
- The **effective role** column is the `getRoles()` presentation projection; it is
  never an authorisation input, is not a stored grant and does not change this
  table. The names are the `Role` serial codes (`@SerialName`); the presentation
  constants are `ORG_ORGANISATION_OWNER`, `ORG_ORGANISATION_MEMBER` and
  `ORG_TEAM_MANAGER`. `ORG_USER_ADMIN` is an **input grant**, not a presentation
  value: it is not returned from `getRoles()`. The `Role` enum gains
  `ORG_USER_ADMIN` with the stable serial code `organisation_user_admin`, and a role
  row stores that code (§6.2.2).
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

- The default organisation should not be disabled (F27).
- No organisation-delete operation exists (F28); a later one must consider the
  default organisation separately.
- `OrganisationService.state` checks `READ_FULL`; the Steward and Owner rows both
  carry it.

#### 10.2.2 AuthenticationProfile

* managed by "AuthenticationProfile"

| Permission \ Role | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| Create | Yes | Yes¹ | — | — |
| Delete | Yes | — | — | — |
| Read | Yes | Yes | Yes | — |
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

The peer read **MUST** be the ADR-0066 access-checked identity read: the platform
identity joined to the current organisation's enabled `UserProfile`. A platform row
selected by identity UUID alone **MUST NOT** be returned. The self-read is
authorised by `OWNER` (the requested identifier equals the caller's own). In this
feature the peer case is reachable only from a future organisation-scoped profile
endpoint, because the group A profile calls run in the platform schema where the
tenant is not an organisation.

#### 10.2.3 UserProfile

* managed by "UserProfile"

| Permission \ Role | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| Create | Yes | — | — | — |
| Delete | Yes | Yes¹ | — | — |
| Read | Yes | Yes | — | — |
| Read Full | Yes | Yes | — | — |
| Update | Yes | Yes | — | — |
| Update Full | Yes | — | — | — |

¹ The `OWNER` `DELETE` is the self leave-organisation action on the person's own
profile. `UserProfile.enabled` is `NORMAL`/`FULL`, so `OWNER` cannot change it; only
`STEWARD` (`UPDATE_FULL`) can (F31). An individual `ORG_USER_ADMIN` holder maps to
`STEWARD`; the team-held grant is deferred with the team model. If a caller is both
an organisation owner and the self, `STEWARD` applies. A disabled member's profile
remains administrable by a `STEWARD`. The deletion
removes the membership record: referential integrity may require a soft delete /
membership removal rather than a physical row delete, while the authorisation
semantics remain `DELETE` (§12).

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
value of every in-scope field — `NORMAL`, `FULL` or `NONE` on each axis — in one
subsection per table, each naming the `PermissibleEntity` that controls access. The
annotations are not enforcement: once implemented, the code is authoritative
(§4.8). `NORMAL` maps to `READ`/`UPDATE` in the matrix, `FULL` to
`READ_FULL`/`UPDATE_FULL`, and `NONE` means the attribute is not on that axis. The
`update` scope is the permission axis, not an edit surface.

#### 10.3.1 Organisation

* managed by "Organisation"

| Field | Read | Update |
| --- | --- | --- |
| `name` | `NORMAL` | `NORMAL` |
| `enabled` | `NORMAL` | `FULL` (named update only) |
| `settings` | `NORMAL` | `NORMAL` |
| `identityProviders` | `FULL` | `NORMAL` |
| `roles` | `FULL` | `NORMAL` |

`id`, `created`, `updated` and `version` are inherited from `KeyedEntity`: `id` is
`NORMAL` / `NONE`, `created` and `updated` are `FULL` / `NONE`, and `version` is
`NONE` / `NONE`. `roles` is `FULL`/`NORMAL` because the owner manages the role
collection (§6.2.2). The `OrganisationSetting` row's `key` and `value` are
`NORMAL`/`NORMAL`; `created` and `updated` are inherited `FULL`/`NONE` from
`CommonCollection`. `getSettings()` returns the `settings` rows including those
`FULL` timestamps, so it checks `READ_FULL`; `getSetting` and `getSettings(keys)`
return values only and check `READ` (§6.2.4).

#### 10.3.2 OrganisationIdentityProvider

* managed by "Organisation"

| Field | Read | Update |
| --- | --- | --- |
| `name` | `NORMAL` | `NORMAL` |
| `url` | `FULL` | `NORMAL` |
| `clientId` | `FULL` | `NORMAL` |
| `clientSecret` | `NONE` | `NORMAL` |
| `enabled` | `FULL` | `NORMAL` |
| `order` | `FULL` | `NORMAL` |

**`clientSecret` is write-only, not unreadable.** Its read scope `NONE` describes
what an authorisation-controlled read path may return; it is enforced structurally
— the field is not persisted (`jakarta.persistence.Transient`) and the entity's
serialiser marks it write-only. It is not a "no code may read it" rule: the tenant
resolver must obtain the client secret from the credential store (a separate,
undecided mechanism), never from an attribute read of the persisted entity. `NONE`
on a read axis is therefore not a permission and needs no matrix row; the documentor
**MUST** treat `NONE` that way, and report only a `FULL` attribute whose governing
matrix has no matching `READ_FULL` / `UPDATE_FULL` row.

**The public sign-in projection is not an attribute read.** The unauthenticated
login page is served by `OrganisationIdentityProviderHeaderWithDisplayPreference`
(`id`, `name`, default/highlight flags) — a deliberate public projection
(ADR-0045). It is not an authorisation-controlled read of the entity, and the
documentor **MUST NOT** count it as one. Every other read of an
`OrganisationIdentityProvider` is on the `Organisation` scope (§6.2.4).

#### 10.3.3 IdentityProviderIndex

* managed by "Organisation"

| Field | Read | Update |
| --- | --- | --- |
| `organisationId` | `FULL` | `NORMAL` |
| `id` | `NORMAL` | `NONE` |

`AutoKeyedEntity.id` currently carries no `@AttributeScope`, so it defaults to
`NORMAL`/`NORMAL`; the annotation **MUST** be added (`read = NORMAL, update = NONE`)
to match `KeyedEntity.id` — an identifier is generated and never updated. It is
**not** a `PermissibleEntity` and does not need to be, because every check is
requested on `Organisation`, never on the row.

The index lookup itself is **not** an authorisation-controlled read:
`IdentityProviderIndexService.get` is called before authentication to map a
provider identifier the caller already holds to the organisation that owns it,
scoped to the default organisation and the current tenant only. It returns the row
to internal code, never to the interface. The `organisationId` `FULL` scope records
the value's sensitivity if it were ever exposed; it is not a check on this internal
lookup, and the documentor **MUST NOT** report it as an unchecked read.

#### 10.3.4 UserProfile

* managed by "UserProfile"

| Field | Read | Update |
| --- | --- | --- |
| `enabled` | `NORMAL` | `FULL` |
| `settings` | `NORMAL` | `NORMAL` |

The self `OWNER` cannot change `enabled` (`FULL` update); the organisation owner and
an individual `ORG_USER_ADMIN` holder are `STEWARD` (`UPDATE_FULL`) and can
(F31). The provisioning create of `UserProfile` rows is out of scope; no
system-identity mapping is defined for it (see §12).

#### 10.3.5 OrganisationRole

* managed by "Organisation"

| Field | Read | Update |
| --- | --- | --- |
| `role` | `NORMAL` | `NONE` |
| `holderId` | `NORMAL` | `NONE` |
| `holderType` | `NORMAL` | `NONE` |
| `created`, `updated` | `FULL` | `NONE` (from `CommonCollection`) |

The role row is part of the `Organisation` aggregate; the governing type is
`Organisation` (§4.8). The collection's `FULL` read governs access (§10.3.1); the
row fields are the payload and are read `NORMAL` so the UI can show them. They are
not individually updatable (`NONE`): the collection is the write unit — the
`/organisation/roles` endpoint replaces the set (out of scope, context only). This
is consistent with the documentor: `NONE` on a read axis is not a permission, and a
`FULL` attribute (the collection, and `created`/`updated`) needs a matching
`READ_FULL` row — the collection's `FULL` read has one in §10.2.1.

#### 10.3.6 AuthenticationProfile

* managed by "AuthenticationProfile"

**`AuthenticationProfile`** (governs itself):

| Field | Read | Update |
| --- | --- | --- |
| `name` | `NORMAL` | `NORMAL` |
| `familyName` | `NORMAL` | `NORMAL` |
| `givenName` | `NORMAL` | `NORMAL` |
| `email` | `FULL` | `NORMAL` |
| `issuer` | `FULL` | `NONE` |
| `issuerSubject` | `FULL` | `NONE` |
| `enabled` | `FULL` | `FULL` |
| `organisations` | `FULL` | `NORMAL` |
| `id` | `NORMAL` | `NONE` (from `KeyedEntity`) |
| `created`, `updated` | `FULL` | `NONE` |
| `version` | `NONE` | `NONE` |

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
  when the caller's `UserProfile` is enabled and the organisation is enabled;
  adding or removing a row advances the owning organisation's `updated` in the
  same transaction.
- A held `PFM_ORGANISATION_PROVISIONING` role resolves `STEWARD` and receives
  exactly the `STEWARD` row of §10.2 on the Organisation.
- In the default organisation's context, an individual `PFM_*` row in the
  `OrganisationRole` table resolves the mapped platform role, even when the target
  object is in the platform schema (`PFM_AUTHENTICATION_PROFILE_ADMIN` governs
  `AuthenticationProfile`); a team-held row does not resolve until the team model
  exists.
- A default-organisation `PFM_AUTHENTICATION_PROFILE_ADMIN` row resolves only while
  the tenant is the default organisation: it grants `STEWARD` on the
  `AuthenticationProfile` there, and does not resolve in another organisation.
- `AuthenticationProfileService.get` requires `READ_FULL`;
  `updatePersonalInformation` writes only the `NORMAL`-update fields and never
  `enabled`, `issuer` or `issuerSubject`.
- `OrganisationService.getSettings()` checks `READ_FULL`; `getSetting` and
  `getSettings(keys)` check `READ`.
- The internal system identity reads the sign-in configuration in the selected
  tenant: `ORG_ORGANISATION_OWNER` for `getIdentityProviders`/`getIdentityProvider`
  (`READ_FULL`) and `ORG_ORGANISATION_MEMBER` for `getSettings(keys)` (`READ`), and is
  denied any object operation the passed role does not grant. `state()` is a
  normal `READ_FULL` check. On a disabled organisation those passed `ORG_*` roles
  resolve `NONE`, so the sign-in reads are denied; the provisioning Steward's
  `state()` check (§11.2) is a different caller and still passes.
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
  `DELETE` (leave) when their own profile and organisation are enabled; an
  organisation owner (`STEWARD`) passes all six; the self `OWNER` cannot change
  `enabled` (F30, F31). A `STEWARD` can read, enable, disable and remove a disabled
  member's profile. An individual `ORG_USER_ADMIN` holder, and a system identity
  passing `ORG_USER_ADMIN`, resolve `STEWARD` on a `UserProfile` and pass all six,
  including `UPDATE_FULL`; a team-held `ORG_USER_ADMIN` row does not resolve until
  the team model exists. An individual `ORG_USER_ADMIN` row in organisation A
  resolves `STEWARD` there.
- Adding a second individual owner does not alter the first. Removing the last
  active owner is refused; disabling the profile of the last active owner is
  refused; disabling a non-last owner's profile is allowed; removing a disabled
  owner's row while an active owner remains is allowed; the last active owner's
  self leave is refused. A duplicate add is rejected by the unique constraint and
  does not advance `updated`.
- `OrganisationService.get` requires `READ_FULL` only when it hydrates the identity
  providers **or roles**; `state()` requires `READ_FULL` and passes for the Steward
  and Owner.
- With `Organisation.enabled = false`, an Owner or Affiliated relationship resolves
  `NONE` and the check is denied. A system identity passing
  `PFM_ORGANISATION_PROVISIONING` still receives the Steward row (including
  `state()`'s `READ_FULL`); one passing `ORG_ORGANISATION_OWNER` or
  `ORG_ORGANISATION_MEMBER` resolves `NONE`.
- An Affiliated principal is denied `getSettings()` (`READ_FULL`) and passes
  `getSetting`/`getSettings(keys)` (`READ`).
- A person whose `UserProfile` is disabled resolves `NONE` to the organisation and to
  their own `UserProfile`, whether or not they hold an owner role row.
- The annotations document the attribute scopes, and the documentor generates the
  attribute documentation and validates the matrix.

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
  another organisation, and the default organisation should not be disabled (F27);
  no organisation-delete operation exists (F28).
- A platform-schema (group A) request has no organisation tenant, so it does not
  read the default organisation's rows: a default-organisation
  `PFM_AUTHENTICATION_PROFILE_ADMIN` row is not honoured there.
- A self `OWNER` cannot create an `AuthenticationProfile` for another identity:
  `OWNER` is resolved only when the requested identifier is the caller's own.
- A self `OWNER` cannot change `UserProfile.enabled`; a `STEWARD` can (F31). A
  `STEWARD` reads, enables, disables and removes a disabled member's `UserProfile`;
  the target's `enabled` is not a condition in the UserProfile Steward row (in the
  self `OWNER` row the caller's own profile is the object).
- A **person** Steward (a `PFM_ORGANISATION_PROVISIONING` row in the default
  organisation, with an enabled `UserProfile`) resolves `STEWARD` on the default
  organisation, including when it is disabled, because its condition requires only
  existence; its enabled `UserProfile` condition still applies.
- An `AGENT` identity gets no grant by identity kind; an `ORG_*` value on a
  **user** identity's `SecurityIdentity.roles` confers nothing.
- A system identity with `ORG_ORGANISATION_MEMBER` is denied `READ_FULL`; one with
  `ORG_ORGANISATION_OWNER` is denied `CREATE` and `DELETE`. The mapping grants only
  the matrix row it names.
- A passed `ORG_ORGANISATION_OWNER` role in a privileged request resolves `OWNER`;
  a passed `ORG_ORGANISATION_MEMBER` resolves `AFFILIATED`. They resolve only through
  the system-identity mapping, never as a user role.
- With `Organisation.enabled = false`, an Owner's relationship resolves `NONE` and
  is denied `READ`, `READ_FULL`, `UPDATE` and the conditional `DELETE`. A system
  identity passing `ORG_ORGANISATION_OWNER` or `ORG_ORGANISATION_MEMBER` resolves
  `NONE` in the same way; one passing `PFM_ORGANISATION_PROVISIONING` keeps the
  Steward row.
- A person whose `UserProfile` is disabled resolves `NONE` even when they hold an
  individual `ORG_ORGANISATION_OWNER` row; that owner cannot administer user
  profiles in the organisation.
- A role grant to a holder that is not a member of the current organisation is
  refused; a `PFM_*` row cannot be written by the role-management path.
- A non-permissible entity without `@PermissionScope` is reported by the
  documentor; a `FULL` attribute without a matching matrix row is reported; a
  `NONE` read and the public sign-in projection are not reported.

## 12 · Risks, edge cases and assumptions

- **Model change:** Project, Process and ProcessInstance may need a grant set (or
  more relationship values) if their additive team grants cannot be expressed as
  one relationship. Accepted; refine when those matrices are specified.
- **Role structure (settled, with deferred parts):** the role model is the
  `RoleEntity` / `RoleHolderEntity` interface pair and one embeddable holder shape
  (role, holder id, holder type), with no polymorphism or discriminator (§6.2).
  Built for `Organisation` only. Deferred: the `Team` and `Project` collections,
  and the expansion of a team-held row into the team's members. Until the team
  model exists a team row is stored but does not resolve; the authoriser must not
  guess membership. What would resolve it: the team design supplying the
  membership relation.
- **Platform-role runtime source (settled):** a runtime-assigned platform role is
  an `OrganisationRole` row on the default organisation, read only when the current
  tenant is the default organisation (F8); in any other tenant that row is not read.
  The system identity's passed `SecurityIdentity.roles` are separate and are
  honoured in its minted tenant (§4.5). A privileged provisioning request is not a
  counter-example: it passes `PFM_ORGANISATION_PROVISIONING` into its own request,
  so `createOrganisation` does not require the caller's identity to carry the role.
  A team-held `PFM_*` row is deferred with the team model, and no `PFM_*` row is
  written by this feature.
- **Trust of `SecurityIdentity.roles` (assumption):** a platform role in
  `SecurityIdentity.roles` is trusted because it is deployment configuration. The
  deployment **MUST NOT** configure a Quarkus role mapping that lets a
  customer-controlled identity provider assert a platform role name; no such
  mapping exists today, and adding one is a platform-role assignment decision (out
  of scope). For a user identity, the two ways in F7 mean an `ORG_*` value there is
  inert; the system identity's passed roles are handled by F17 (§10.1).
- **Caller entitlement on `createOrganisation` (known gap):** the preferred
  provisioning entry point coordinates schema creation but does not today check
  that the caller is entitled to invoke it. The intended rule — a real
  authenticated user under multi-organisation self-provisioning, or a caller
  already holding `PFM_ORGANISATION_PROVISIONING` — is recorded in the code's
  `TODO`; startup calls the entry point with an anonymous context, which makes the
  check non-trivial. It is out of scope for this feature and is not designed here.
  It is **currently unreachable** (the method is `internal`; the only caller is the
  startup initialiser), so deferral is acceptable **provided** no endpoint exposes
  it. When one is added, the check **MUST** run in the caller's own identity before
  the privileged request is minted (§4.5); inside the request the caller is already
  a Steward.
- **Privileged request identity (settled 2026-12-08):** the sign-in reads and
  provisioning setup run through the internal system identity (`IdType.SYSTEM`),
  which has no identity UUID, user profile or owner row. Its authority is **exactly
  the roles passed into `executePrivilegedRequestForOrganisation`**, resolved
  through the §10.1 system-identity mapping; a bare identity, or any role not in
  that mapping, resolves `NONE`. There is no permission attached to the identity
  kind. The `ORG_*` roles the sign-in calls pass are the mechanism and must be kept.
  The user confirmed this is not an ADR-0051 deviation: the `Principal` is the
  authentication context, while roles and the system/person distinction are
  properties of the `SecurityIdentity`, so an authorisation decision on the
  `SecurityIdentity` is consistent with ADR-0051's consequence; its wording is
  clarified in §14. The role grants only in the tenant the identity was minted for.
  An `AGENT` identity gets nothing by kind.
- **Disabled organisation (re-opened 2026-12-14):** the default organisation should
  not be disabled (F27), and no organisation-delete operation exists (F28). If the
  default organisation were disabled, platform roles could only be granted through
  other platform credentials (out of scope) and the default identity providers would
  not be shown. The enable/disable update advances the organisation's `updated`.
- **Disabled user profile (re-opened 2026-12-14):** the enable/disable operation must
  not disable the last active owner; `UserProfile` is unpopulated, so this is
  fixture-tested until provisioning lands. A banned `AuthenticationProfile` is
  enforced at sign-in, not per call.
- **Steward permissions:** the Organisation Provisioning Steward has exactly the
  `STEWARD` row of §10.2. The read grants let the provisioning request perform
  `OrganisationService.state()` (`READ_FULL`) and read the organisation it
  provisions; `UPDATE_FULL` lets it enable or disable a non-default organisation.
  The sign-in reads are carried by the passed `ORG_ORGANISATION_OWNER` /
  `ORG_ORGANISATION_MEMBER` roles (through the system-identity mapping), which
  resolve `NONE` in a disabled organisation (§4.9), and the
  provisioning create by the passed Steward role. No organisation-delete operation
  exists (F28); a later one must consider the default organisation separately.
- **AuthenticationProfile self-create (confirmed):** the first sign-in
  (`getAndSyncAuthenticationProfile` → `AuthenticationProfileService.create`)
  creates the caller's own profile and needs `CREATE`. The `OWNER` set therefore
  carries `CREATE`, and `OWNER` is resolved for an `AuthenticationProfile` only when
  the requested identifier equals the caller's identity, so the grant is
  self-creation only. This matches the current `PlatformAuthoriser` matrix and its
  recorded rationale (§10.2).
- **Implementation approach to rewrite:** the approach is a Draft and
  predates several settled decisions. It must be rewritten after sign-off to match
  the spec. Specific contradictions to resolve: it states there is "no claim sync"
  (the code has one, and the spec keeps it); it sets `name` update `NONE`,
  `issuer`/`issuerSubject` read `NONE` and `organisations` update `NONE` (the spec
  has `NORMAL`, `FULL`, `NORMAL`); it uses a generic `entity_role` table with a
  surrogate `id` and pending columns (the spec has the
  `organisation_role` element collection with no surrogate id); it applies the
  disabled rule at the effective-permission step rather than in the relationship
  resolution; it treats `removeOwner` and `leave` as the last owner **row** rather
  than the last **active** owner; it calls `ORG_USER_ADMIN` out of scope and does
  not add the `Role` enum value (it is now in scope); it adds a
  `UserProfileService`; if present, it reads and updates the caller's own profile as
  `OWNER` (§6.2.4); it defers
  the system-identity role mapping (the spec settles it); it says the platform-role
  sources are "pending the BA" (they are settled in §4.6). The planner owns that
  rewrite.
- **Implementation correction — `AutoKeyedEntity.id`:** the spec's
  `IdentityProviderIndex.id` scope requires `update = NONE`, but `AutoKeyedEntity.id`
  has no `@AttributeScope` and defaults to `NORMAL`/`NORMAL`. The annotation must
  be added (§10.3.3), or the scope changed; it is not optional.
- **`UserProfile` is unpopulated in this feature:** its provisioning flow is out of
  scope, so the `AFFILIATED` Organisation relationship, the `UserProfile` self
  `OWNER` case, and the delegated admin cannot be exercised in a running system
  until the invitation/profile feature lands. The tests use fixtures, including the
  last-active-owner invariant. Do not
  describe organisation access or self-service as working end to end.
- **Role-row serialisation (settled):** `OrganisationRole` is `@Serializable` and
  `Organisation.roles` is read `FULL`/update `NORMAL`; the owner manages the role
  collection. An `/organisation/roles` endpoint is out of scope (context only).
  Do not hide the rows (§6.2.2).
- **Role-row integrity:** the holder is not validated by a foreign key (ADR-0066
  forbids the cross-schema key), so the write path must validate that an individual
  holder has a `UserProfile` in the current tenant and a team holder is a team of
  the organisation. Without it, a grant can be pre-positioned for a non-member, and
  a `PFM_*` row could be written by the owner-management path.
- **Role code representation:** `Role` has a stable `@SerialName` code and a Kotlin
  enum name; the stored value is the code, the `SecurityIdentity.roles` value is
  the enum name, and exactly one mapping function converts between them. Storing
  the enum name would make the table depend on Kotlin identifiers and diverge from
  the settings precedent.
- **Relationship-resolution naming:** the method is
  `PlatformAuthoriser.getObjectRelationship`; it takes the current identity
  implicitly and only the object varies. It must not take a holder identifier (a
  security bypass), and it must not be confused with the presentation `getRoles()`.
- **Duplicate grant (settled):** the unique constraint rejects it; the backend does
  not pre-check it and may let the database unique-constraint error surface.
- **`UserProfile.enabled` (settled):** the self `OWNER` cannot change it (`FULL`
  update); the organisation owner and an individual `ORG_USER_ADMIN` holder are
  `STEWARD` (`UPDATE_FULL`) and can. The team-held `ORG_USER_ADMIN` grant is deferred
  with the team model. The provisioning create of `UserProfile` rows
  is out of scope; no system-identity mapping is defined for it — flag it if the
  create path needs one.
- **`UserProfile` self leave (implementation concern):** the self `DELETE` removes
  the membership record (leave the organisation). Referential integrity may require
  mapping it to a soft delete / membership removal rather than a physical row
  delete; the authorisation semantics remain `DELETE`.
- **Email wording:** ADR-0056 stands as written. The `update` scope is the
  permission axis, not an edit surface; the claim sync is the only writer; there is
  no user-facing form, and the write path is not exposed (§4.8, §10.2). The
  implementation approach contradicts this and must be aligned.
- **Element-collection mapping:** the role row is an `@ElementCollection`, so it
  has no independent identity and no polymorphism; a query or a later cache must
  read it through `getObjectRelationship`, never by treating the row as an entity.
  Equality is on the grant tuple, the documented exception to "equality uses the
  technical identifier".
- **Role location:** `Role` and the role interfaces stay in the Control Room;
  `common-core` cannot import the Control Room. Moving `Role` to `common-core`
  later is a deliberate change with an ADR, not a silent move. What would resolve
  it: a second application area needing the role vocabulary.
- **Owner-delegate team:** the delegate-team membership is out of scope (team
  model). Accepted; refine with the Team model.
- **`team_member` (decided):** a `team_member` role could exist for completeness,
  but it is **not** added to the `Role` enum and is **not** returned from
  `getRoles()`; almost everyone holds it and it has no frontend effect. The team
  design may add it later as a completeness role, but not as a presentation role.
  The Team permission block in §10.2.4 is design evidence only and is not
  implemented by this feature.
- **Out-of-scope dependencies:** caching, provisioning, platform-role assignment,
  SCIM, the audit framework, and the disabled/removed-identity name policy are
  recorded and deferred.
- **Annotations:** the in-scope entities must be annotated; the current
  implementation is partial. The attribute scopes are confirmed in §10.3.
- **Session expiry:** a disabled organisation or profile is left to the next
  authorisation (ADR-0044, ADR-0057) or session timeout; an existing session
  survives until then. Mapping the session and cache expiry events is out of scope.
- **Team settings:** the team settings are multiple; they can adjust the effective
  Team permission set (for example, granting `READ_FULL` to a `NONE` relationship
  when organisation access exists). The exact settings, their scope and the policy
  version are deferred to the team design.
- **Configuration:** `ConfigurationService` now exposes the self-provisioning flag
  needed for the owner `DELETE` composition; `defaultOrganisationId` identifies the
  default organisation that alone may assign platform roles at runtime. The
  composition is made once at startup, so a flag change takes effect on the next
  start.

## 13 · Exceptions to the architecture

**None accepted.** The role-derived system identity is **not** an exception. The
user confirmed on 2026-12-08 that ADR-0051 concerns the `Principal` (the
authentication context), while roles and the system/person distinction are
properties of the `SecurityIdentity`; an authorisation decision taken on the
`SecurityIdentity` is consistent with the record's consequence. ADR-0051's wording
is clarified, not overridden, in §14.

No deviation from `ARCHITECTURE-DECISIONS.md` or `API-AND-DATABASE.md` was found.

### 13.1 Architecture review record

Architect feedback that was **not** taken, with the resolution, so a re-review does
not loop. Accepted feedback is not recorded.

| Architect feedback | Resolution |
| --- | --- |
| ADR-0062 and CODING-STANDARDS §18.3 say the user profile is the single source of the locale; the empty `UserProfile` settings key set contradicts that. | Declined: locales are not implemented in this feature. When they are, they follow ADR-0062. The settings structure exists; no key is defined (§6.2, §12). |
| ADR-0023 says roles are derived at sign-in and never assigned; stored role rows and per-request resolution contradict it. | Declined: teams do not exist yet, so there is no derived-role mechanism to conflict with. The only in-scope relation is the stored organisation-owner grant; ADR-0023 applies when teams are built. |
| ADR-0026 requires audit; the authorisation-administration writes (`updateEnabled`, `addOwner`, `removeOwner`, `setEnabled`, `leave`) are unaudited. | Declined: no audit framework exists in the tree, and the spec excludes it (§2). The writes must be audited when the framework lands. |

## 14 · Proposed changes to the governing documents

The design proposes; the implementation plan carries these; they are applied with
the build.

- **ARCHITECTURE-DECISIONS.md:**
  - a record for the six data permissions and the four relationships
    (`READ`/`READ_FULL` and `UPDATE`/`UPDATE_FULL`, which are independent; and
    `STEWARD` / `OWNER` / `AFFILIATED` / `NONE`), closing the world and naming the
    matrix as the authority;
  - a record that a relationship is the evaluation of the §10.1 condition set: the
    conditions are the identity kind, the role row or passed role, the caller's
    enabled `UserProfile`, and the object's existence and enabled state where the
    relationship states it; the Steward's condition requires existence, so a
    disabled organisation can be re-enabled; a `UserProfile` target's `enabled` is
    not a condition, so a `STEWARD` can administer it; and the last active owner
    invariant;
  - a record for the generic role structure (the `RoleEntity` / `RoleHolderEntity`
    interfaces, one embeddable holder shape, no polymorphism, one collection table
    per owner, equality on the grant tuple);
  - a record that platform roles are evaluated per request: the **system user**
    (`IdType.SYSTEM`) resolves only the roles passed into its privileged request;
    a **standard user** resolves only the runtime `OrganisationRole` rows on the
    default organisation, whenever the tenant is exactly that organisation,
    regardless of the target object's schema — a standard user's
    `SecurityIdentity.roles` is not a platform-role source; with no cross-schema
    read, so the row source is unavailable only in a request that has no
    organisation tenant (a group A request); that the default organisation is the
    only runtime assigner of platform roles; and that it should not be disabled (no
    organisation-delete operation exists);
  - a record for the **system-identity role mapping**: the internal identity kind
    (`IdType.SYSTEM`) is minted only by
    `executePrivilegedRequestForOrganisation`, for the selected tenant, with the
    roles passed; its relationship is the closed mapping recorded in §10.1 (no role
    → `NONE`), not the user facts; its permissions are the §10.2 row for that
    relationship and apply only in the minted tenant; and the Steward's Organisation
    row includes `READ_FULL`, so the provisioning `state()` check is a normal
    `READ_FULL` check;
  - a **clarification, not a change,** of ADR-0051: the inbound OIDC context is
    resolved to a `Principal`, which is the authentication context; roles and the
    `system` / `person` / `agent` distinction are properties of the
    `SecurityIdentity`, not the `Principal`. The consequence — the principal never
    carries the organisation or the authorisation context — is unchanged;
  - a record for the stateless persistence/session style using `SessionOperations`
    (not `@Transactional`);
  - a **clarification, not a change,** of ADR-0056: the `email`/name `update` scope
    is the permission axis, the OIDC claim sync is the only writer, and there is no
    user-facing edit.
- **CODING-STANDARDS.md:** the data-permission vocabulary and its independent
  axes; the attribute-scope annotations and their `NONE` meaning; the
  `SessionOperations` session style; the rule that an `@ElementCollection` role row
  uses a single embeddable holder shape, never polymorphism or a discriminator,
  and that a keyless collection row implements equality on its grant tuple (the
  documented exception to §9); the persisted role code mapping (stable code, one
  converter, one serializer); the `getObjectRelationship` naming (no holder-id
  parameter) so it is never confused with the presentation `getRoles()`; the rule
  that an authorisation check is never
  performed per row of a list; and the rule that a write-only secret's `NONE` read
  scope is enforced by serialisation, not by a permission.
- **API-AND-DATABASE.md:** the identity-attribute wording (the `update` scope is
  the permission axis; the claim sync is a projection refresh; no user-facing
  edit); the relationship condition-set rule (§10.1, the Steward's condition being
  existence, the disabled `UserProfile` target still administrable, and the last
  active owner invariant) and the `getSettings()`
  `READ_FULL` permission; the `organisation_role` collection table and its shape (no surrogate
  identifier, the unique key and the holder index); the `user_profile`
  table and its out-of-scope provisioning; the privileged request identity (the
  system-identity role mapping and the roles passed for the sign-in reads and
  provisioning setup, including that `state()` is a normal `READ_FULL` check
  satisfied by the Steward); the platform-role source rule and its no-cross-schema-read
  consequence (the row source is unavailable only in a request with no organisation
  tenant; the target object's schema does not matter); the default organisation
  should not be disabled (no organisation-delete operation exists); and the role
  rows are serialisable and managed through the out-of-scope `/organisation/roles`
  endpoint. No change to isolation.

No governing document is edited during design.
