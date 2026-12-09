# Build spec — Platform authorisation model

| Field | Value |
| --- | --- |
| Feature | `0001` — Platform authorisation model |
| Spec | `specs/0001-Platform authorisation model-spec.md` |
| State | Re-opened |
| Created | 2026-11-25 17:06 |
| Approved | 2026-12-03 09:41 |
| Approved by | Tim Hurman <tim.hurman@hamoni.ai> |
| Handed to build |  |
| Plan lead | Plan lead |
| Standards | `CODING-STANDARDS.md`, `ARCHITECTURE-DECISIONS.md`, `API-AND-DATABASE.md` |
| UI reference | `screens/` |
| Screens | none — backend and documentation only |
| Supersedes | none |

> **Re-opened 2026-12-03** for the post-approval review: baseline metadata, the
> generic role structure, cache-key references, the creation path, the governing
> type, and the platform-role direction. **Extended 2026-12-04** for the
> system-identity sign-in read escalation, the ADR-0056 email wording, and the
> `Organisation.enabled` rule. **Architect review 2026-12-08:** corrected the
> privileged-request identity wording (§4.5), the Organisation Steward row (§10.2),
> the platform-role source rule
> (§4.6), the organisation rules (§4.9), the role-row contract
> (§6.2.2) and the service consequences (§6.2.5); recorded the ADR-0051 wording
> clarification (Principal versus `SecurityIdentity`) and the system-identity role
> mapping as proposed records in §14; and flagged the remaining
> inconsistencies with the existing code in §12. No governing document was edited.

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
administrator, and the internal system identity used by the privileged requests.
The primary personas are the organisation owner and the platform administrators;
the member and peer are the least-privileged cases the matrix must keep closed.

**Screens:** none — backend and documentation only (see §7).

### 4.1 Permissions

Six data permissions: `CREATE`, `READ`, `READ_FULL`, `UPDATE`, `UPDATE_FULL`,
`DELETE` (F2). Closed-world: a permission absent from the matrix is not permitted
(F3). `READ` and `UPDATE` are the ordinary grants; `READ_FULL` and `UPDATE_FULL` are the
grants that cover the **restricted** attributes. The two axes are independent:
`READ_FULL` does **not** imply `READ`, `UPDATE_FULL` does **not** imply `UPDATE`,
and neither ordinary grant implies its full counterpart. A service that reads or
writes an attribute MUST hold the grant that attribute's scope names; a response
assembled from both `NORMAL` and `FULL` attributes MUST therefore hold the
`*_FULL` grant (the matrices grant both where a relationship may do so). The
attribute set is defined per entity by the annotations, not by this document.

### 4.2 Relationships

Four relationships: `STEWARD`, `OWNER`, `AFFILIATED`, `NONE`. The relationship is
evaluated per principal and object by §10.1; the permission is then read from
§10.2. Those tables are the authority for every grant, including the per-entity
differences; this section defines only the vocabulary.

### 4.3 Outcomes

Authorisation has exactly two outcomes: **permitted** (`Uni<Unit>`) and **not
permitted** (a `Uni` failure / `SecurityException`) (F4); HTTP handling is out of
scope.

### 4.4 Creation

Creation is the **same path** as any other check (F5); there is no separate creation
branch. The only difference is that the object identifier **may be null** (some
creations know the key, some do not). Every other check requires a non-null
identifier.

### 4.5 Organisation access

Access to the organisation is the **Organisation relationship**, not a separate
admission method (F6). The relationship is resolved by §10.1 and its grant is
§10.2.

**The privileged request identity.** `SecurityHelpers.executePrivilegedRequestForOrganisation`
is the entry point for any privileged operation, and it is only available inside
`SecurityHelpers`. A system identity has no identifier, so it never resolves to an
authentication profile or user profile (F18).

`executePrivilegedRequestForOrganisation` performs specific scoped requests
because it cannot check the caller context.

### 4.6 Roles

There is **one** role type, obtained in one of two ways: (a) a direct grant on
`SecurityIdentity.roles`; (b) evaluated through the current identity's relationship
to an object (F7). §10.1 is the detail; this section is its prelude.

A `PFM_*` role can be granted to an actual user **only in the default organisation**
(input validation on the role-assignment resources). If the user switches to a
non-default organisation, the role is not visible: it is evaluated only in the
default organisation, never across organisations (F8).

Role evaluation and permission evaluation can both be costly, so caching is needed;
caching is out of scope (F10). Permission evaluation is also expensive because the
role is fact-based (for example organisation membership) and the effective
permissions change with settings or object state: `Organisation.enabled = false`
makes the effective permissions none even though the member role still exists, so
the permission evaluation is also a database query. Team settings are another
example (§4.9).

### 4.7 Performance rules before the cache

The cost and the caching position are in §4.6 (F10). Two performance rules hold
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
validate the matrix. The service requests the permission on the type it is after
(for example `checkObjectRead<Organisation>`); there is **no runtime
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
form. Name, family name, given name and email are owned by the OIDC claims
(ADR-0056): the only writer is the sign-in sync
(`SecurityHelpers.getAndSyncAuthenticationProfile`), which refreshes them from the
id-token claims as a projection refresh. That refresh is a system projection, not a
user edit: it is not gated by a user-facing form, the annotations do not enforce it
field by field (§4.8), and it **MUST NOT** be exposed as an HTTP write in this
feature. It still runs through the authoriser as the identity's own `OWNER` with
`UPDATE` (§6.2.5); it does not require `UPDATE_FULL`. The per-field scope values are
confirmed in §10.3.

### 4.9 Facts and policy

The relationship records a durable fact — who owns or belongs. A setting, flag,
object state or deployment mode changes the **permissions** for a relationship,
never the relationship itself. The relationship changes only when the fact changes
(appointed or removed, joins or leaves, the user profile is revoked, the target no
longer belongs). This keeps the relationship cache structural.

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
- **Disabled organisation**: `Organisation.enabled` is **object state**, so by the
  rule above it changes the **effective permissions**, never the resolved
  relationship (F19). When `enabled` is false, the effective Organisation permission
  set is **empty** for `OWNER` and `AFFILIATED`; `NONE` stays empty; the platform
  `STEWARD` keeps the Steward row (§10.2) so the organisation can be re-enabled. The
  rule empties only the `OWNER` and `AFFILIATED` rows; the Steward row is kept
  deliberately. It applies to the system identity by its resolved relationship: a
  passed `ORG_ORGANISATION_OWNER`/`ORG_ORGANISATION_MEMBER` is emptied, a passed
  provisioning role keeps the Steward row. The resolved relationship is unchanged
  (`OWNER` stays `OWNER`), and a disabled organisation never silently demotes the
  relationship to `NONE`; the denial happens at the permission step. Because the
  `OWNER` set is emptied, a disabled organisation's owner also loses the conditional
  `DELETE`. The Steward exception is deliberate: without it, disabling a non-default
  organisation would be irreversible through the interface. Entry is refused at the
  next authorisation (the launch check, ADR-0044/ADR-0057) or session timeout;
  mapping the session and cache expiry events is out of scope for this spec. The
  named enable/disable update **MUST** advance the organisation's `updated` in the
  same transaction (F20), so the organisation timestamp stays a reliable cache key.
  If the effective set is cached later, an enabled-state change must invalidate it.
- **The default organisation should not be disabled.** If it is, platform roles can
  only be granted through other platform credentials (out of scope), and the default
  identity providers are not shown. There is no physical lock: this is a
  recommendation with those consequences, not an invariant (F27). No
  organisation-delete operation exists in this feature (F28); a later one must
  consider the default organisation separately.
- **Disabled owner profile**: the relationship stays `OWNER` and the matrix keeps
  `READ_FULL`; the login rejects the entry. `AuthenticationProfile.enabled` (a
  platform ban) is distinct from `UserProfile.enabled` (membership): a disabled
  member is `NONE`, while a named owner keeps `OWNER`. An existing session is left
  to timeout; that is out of scope.
- **Last owner (model invariant).** An organisation that has an owner **MUST**
  retain at least one individual `ORG_ORGANISATION_OWNER` row: removing the last one
  is refused as a domain outcome, not an authorisation outcome. The Steward's
  `UPDATE` is a platform provisioning authority, not a replacement for the
  organisation's own administration; a provisioned organisation must always have
  an owner. Seeding the first owner is part of the provisioning
  flow, which is out of scope.
- **`PFM_PLATFORM_ADMIN`**: no grant; it is reserved for process-runner
  allocation.
- **AuthenticationProfile peer**: §10.1's `AFFILIATED` row is the peer case; the
  `organisations` pointer is a pre-check, not the authority. Self is `OWNER`, the
  profile administrator is `STEWARD`, otherwise `NONE`.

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
the current `SecurityIdentity`. The identity side is invariant and only the object
side varies; there is no method that takes a holder identifier, because it would be
a security bypass (F29). The resolution is the costly part and is designed to be
cacheable; the cache is a later spec (F10).

### 6.2 Data models

- **`UserProfile`** — organisation schema; the enabled membership of an identity
  in an organisation, keyed by the identity UUID (one row per identity per
  organisation; no cross-schema foreign key, ADR-0066). It implements
  `PermissibleEntity` (F12): an organisation owner is its administrator by default,
  but in an enterprise the owner may be a business team while user administration
  is an IT team, so user administration can be delegated through a future
  `ORG_USER_ADMIN` role; a role-table grant of that role gives the holder
  `STEWARD` on the `UserProfile` (out of scope here). It also implements the settings
  interface for the per-person locale components. Its fields, annotations and
  setting keys are in the implementation plan. Its **provisioning is out of
  scope**, so the `AFFILIATED` Organisation relationship — and the `UserProfile`
  self `OWNER` case — is unreachable in a running system until the
  invitation/profile provisioning feature populates the row; this feature provides
  the table, the repository and the resolution, and its tests use fixtures.
- **The generic role structure** — two interfaces and one embeddable holder shape,
  mirrored from the settings interfaces (`SettingsEntity` /
  `SettingsHolderEntity`). It is **separate from `PermissibleEntity`** for now.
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
be able to manage the roles. If an Organisation hydration includes `roles`, it is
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
rules.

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
object's `updated` in the same transaction, so the owning object's timestamp
remains a reliable cache key (ADR-0054, later spec). The write MUST NOT rely on
Hibernate to infer an owner update from an element-collection change; the service
that performs the add/remove touches the owner explicitly (one `UPDATE` of the
organisation row, setting `updated`, and `record_version` if the owner's optimistic
lock is to cover the role change). A duplicate grant is rejected by the unique
constraint; the backend does not pre-check it and may let the database
unique-constraint error surface (F14). Removing the last individual
`ORG_ORGANISATION_OWNER` row is refused (§4.9). Because the owner's `updated` is
organisation-wide, an owner change invalidates every cached authorisation entry for
that organisation; the later cache spec must treat that granularity as the
invalidation key.

#### 6.2.3 Reconciling "one generic table" with the element collection

The earlier text said "one generic **entity-roles** table". That is corrected: the
*structure* is generic, not the physical table. An `@ElementCollection` belongs to
its owner, so Hibernate maps **one collection table per owning entity**. What this
feature builds, shares and defers is:

| Aspect | This feature |
| --- | --- |
| Shared | the `RoleEntity` / `RoleHolderEntity` interfaces, the `RoleHolderType` enum and the row shape (`role`, `holderId`, `holderType`, `created`, `updated`) |
| Built | `organisation_role`, the collection table for `Organisation` |
| Deferred | a `Team` collection and a `Project` collection (and their tables); team-membership expansion; any other owning object |

There is **no** single physical table shared across owners: a shared table would
need an object-type discriminator and polymorphic rows, the same edge case the
holder shape avoids. Each owning object gets its own collection table with the
same shape.

#### 6.2.4 Attribute scopes

The attribute-scope tables and the notes that qualify them are consolidated in
§10.3. This section does not repeat them; §10.3 is the single attribute-scope
section, and the documentor validates the values there.

#### 6.2.5 Service consequences of the attribute scopes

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
  owner is `STEWARD`; a future delegated user-profile admin role is `STEWARD` too
  (out of scope; F30, F31).
- `Organisation.settings` is `READ`/`UPDATE`: `OrganisationService.getSetting`,
  `getSettings(keys)` **and** `getSettings()` all check `READ`; `READ_FULL` is
  **not** required for `getSettings()`.
- `OrganisationService.state` checks `READ_FULL` (`enabled` is returned in the
  state). Its callers are the sign-in path (passed `ORG_ORGANISATION_OWNER` →
  `OWNER`) and `createOrganisation` (passed `PFM_ORGANISATION_PROVISIONING` →
  `STEWARD`); both rows carry `READ_FULL` in §10.2.
- `OrganisationService.get` checks `READ`; when the request hydrates
  `identityProviders` (`FULL` read) it **MUST** also establish `READ_FULL`.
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
  `Organisation.enabled` is applied at the effective-permission step (§4.9), not to
  the relationship.
- **Self-scoped records** (AuthenticationProfile): evaluate the caller's
  relationship to the record itself from §10.1 and read the permission from §10.2.
- **`UserProfile`**: resolve the caller's relationship to the profile itself from
  §10.1 — self (the requested identifier equals the caller's identity) is `OWNER`;
  an individual owner of the current organisation, or a holder of a future
  user-profile admin role, is `STEWARD`; otherwise `NONE` — then read the
  permission from §10.2.3. The `OWNER` grant includes `DELETE`, which is the self
  leave-organisation action (F30, F31). The provisioning create is out of scope and
  has no system-identity mapping.
- **Platform roles** reach the check through the two ways in §4.6; the mapping and
  the default-organisation condition are in §10.1, and the grant is §10.2. A check
  never escapes the tenant, and an `ORG_*` value on a **user** identity grants
  nothing.
- **The privileged request identity** is the internal system identity; its
  relationship is the §10.1 row for the passed role (a bare identity resolves
  `NONE`) and its permissions are §10.2 (F17). It never resolves the user facts
  (owner row, `UserProfile`, default-organisation rows), and the `enabled` rule
  applies to its resolved relationship as it does to any other (§4.9).

Row-level authorisation is not part of this framework.

### 6.4 API contracts

No new APIs. Services that perform operations must call the authoriser; the exact
service changes are in the implementation plan.

## 7 · Screens

none. Backend and documentation only.

## 8 · Requirements

Requirements use RFC 2119 keywords.

### 8.1 Functional requirements

The facts are numbered `F1`, `F2`, … and stated once. The rest of the spec
references the number instead of restating the fact.

- **F1** The system **MUST** provide one centralised authoriser; every object check
  **MUST** go through it.
- **F2** The permission vocabulary **MUST** be `CREATE`, `READ`, `READ_FULL`,
  `UPDATE`, `UPDATE_FULL`, `DELETE`; the relationship vocabulary **MUST** be
  `STEWARD`, `OWNER`, `AFFILIATED`, `NONE`.
- **F3** Permissions **MUST** be closed-world and read from the explicit matrix; the
  implementation **MUST NOT** derive one grant from another.
- **F4** The authoriser **MUST** return permitted (`Uni<Unit>`) or not permitted
  (`SecurityException`); HTTP handling is out of scope.
- **F5** Creation **MUST** allow a null identifier; every other check **MUST**
  require a non-null identifier.
- **F6** Organisation access **MUST** be the Organisation relationship; there
  **MUST NOT** be a separate admission method.
- **F7** A role is obtained in one of two ways: (a) a direct grant on
  `SecurityIdentity.roles`; (b) evaluated through the current identity's
  relationship to an object. §10.1 is the detail.
- **F8** A `PFM_*` role can be granted to an actual user **only in the default
  organisation** (input validation on the role-assignment resources). A user who
  switches to a non-default organisation does not see the role: it is evaluated only
  in the default organisation, never across organisations.
- **F9** Platform roles **MUST** be evaluated per request; a role **MUST NOT** be
  written into the credential or held for the session's life.
- **F10** Role evaluation and permission evaluation can be costly, so caching is
  needed; caching is out of scope.
- **F11** The role structure **MUST** be the interface pair `RoleEntity` /
  `RoleHolderEntity` with one embeddable holder shape and a `RoleHolderType` enum;
  it **MUST NOT** use entity polymorphism or a discriminator, and it **MUST** stay
  separate from `PermissibleEntity`.
- **F12** `UserProfile` **MUST** implement `PermissibleEntity`.
- **F13** `OrganisationRole` **MUST** be `@Serializable`; `Organisation.roles`
  **MUST** be read `FULL` and update `NORMAL`.
- **F14** Adding or removing a role row **MUST** advance the owning object's
  `updated` in the same transaction. A duplicate grant is rejected by the unique
  constraint; the backend **MUST NOT** pre-check it.
- **F15** A role add **MUST** name a holder that is a member of the current
  organisation, and this feature **MUST NOT** write a `PFM_*` row.
- **F16** An organisation that has an owner **MUST** retain at least one individual
  owner; removing the last one **MUST** be refused as a domain outcome.
- **F17** The privileged request **MUST** be the internal system identity, and its
  authority **MUST** be exactly the roles passed into
  `executePrivilegedRequestForOrganisation`; a bare identity resolves `NONE`. It
  **MUST NOT** resolve the user facts and **MUST NOT** be reachable by an external
  caller. The role grants only in the tenant the identity was minted for.
- **F18** A system identity has no identifier, so it never resolves to an
  authentication profile or user profile.
- **F19** `Organisation.enabled = false` **MUST NOT** change the resolved
  relationship; it **MUST** empty the effective permissions for `OWNER` and
  `AFFILIATED` while leaving the Steward row (§10.2).
- **F20** The named enable/disable update **MUST** advance the organisation's
  `updated`.
- **F21** `OrganisationService.state` **MUST** check `READ_FULL`.
- **F22** An authorisation check **MUST NOT** be performed once per row of a list;
  a list is gated once.
- **F23** The `update` attribute scope **MUST** record the permission axis, not
  editability in the database; there **MUST NOT** be a user-facing form to change
  name or email, and the claim sync **MUST NOT** be exposed as an HTTP write.
- **F24** The relationship resolution **MUST** be separable so it can be cached
  later, and the `enabled` state **MUST** be part of the same authorisation fact set.
- **F25** The attribute-scope annotations **MUST** be available and applied to the
  in-scope entities; the documentor **MUST** be able to generate the attribute
  documentation from them, treating `NONE` as "not a permission" and the public
  sign-in projection as not an attribute read.
- **F26** No new APIs; services **MUST** call the authoriser before an operation.
- **F27** The default organisation **SHOULD NOT** be disabled. If it is, platform
  roles can only be granted through other platform credentials (out of scope), and
  the default identity providers are not shown.
- **F28** No organisation-delete operation exists in this feature.
- **F29** The relationship is always resolved for the current `SecurityIdentity`;
  the identity side is invariant and only the object varies. There **MUST NOT** be a
  method that takes a holder identifier (a security bypass).
- **F30** A `UserProfile` is administered by an individual organisation owner as
  `STEWARD`; the person themselves is `OWNER` on their own profile; a future
  user-profile admin role (for example `ORG_USER_ADMIN`) maps to `STEWARD` (out of
  scope). No peer/AFFILIATED relationship is defined in this feature.
- **F31** The `UserProfile` `OWNER` grant includes `DELETE`: the self `DELETE` is
  the leave-organisation action, and the `STEWARD` admin can remove a member.
  `UserProfile.enabled` is `NORMAL`/`FULL`, so `OWNER` cannot change it; only
  `STEWARD` (`UPDATE_FULL`) can.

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
| Organisation | Steward | `SecurityIdentity.roles` contains `PFM_ORGANISATION_PROVISIONING` | `PFM_ORGANISATION_PROVISIONING` in the default organisation's role table, only when the current tenant is the default organisation | — |
| Organisation | Owner | `SecurityIdentity.roles` contains `ORG_ORGANISATION_OWNER` | Owner in the organisation's role table | `organisation_owner` |
| Organisation | Affiliated | `SecurityIdentity.roles` contains `ORG_ORGANISATION_MEMBER` | An active entry in the organisation user profile table | `organisation_member` |
| Team — out of scope, design evidence | Steward | — | Owner in the organisation's role table | — |
| Team — out of scope, design evidence | Owner | — | Owner in the team's role table | `team_manager` (`ORG_TEAM_MANAGER`) |
| Team — out of scope, design evidence | Affiliated | — | Member in the team's role table | — |
| AuthenticationProfile | Steward | `SecurityIdentity.roles` contains `PFM_AUTHENTICATION_PROFILE_ADMIN` | `PFM_AUTHENTICATION_PROFILE_ADMIN` in the default organisation's role table, only when the current tenant is the default organisation | — |
| AuthenticationProfile | Owner | — | The record's OIDC issuer and subject match the caller | — |
| AuthenticationProfile | Affiliated | — | A linked `UserProfile` in the same organisation | — |
| UserProfile | Steward | — | An individual owner of the current organisation, or a holder of a future user-profile admin role (for example `ORG_USER_ADMIN`; out of scope) | — |
| UserProfile | Owner | — | Self (the requested identifier equals the caller's identity) | — |

The `UserProfile` self case is `OWNER`; no peer/`AFFILIATED` relationship is
defined in this feature (F30).

- **System user** is the internal identity minted by a privileged request
  (`IdType.SYSTEM`). Its `SecurityIdentity.roles` are exactly the roles passed into
  `executePrivilegedRequestForOrganisation`; it has no identity UUID, no
  `UserProfile` and no owner row, so it never resolves the standard-user conditions
  and has **no permission attached to the identity kind** (F17, F18). **Standard user**
  is a person or service identity resolved in the request's tenant. The two columns
  are alternative routes to the same relationship, not an ordering.
- The **effective role** column is the `getRoles()` presentation projection; it is
  never an authorisation input, is not a stored grant and does not change this
  table. The names are the `Role` serial codes (`@SerialName`); the enum constants
  are `ORG_ORGANISATION_OWNER`, `ORG_ORGANISATION_MEMBER` and `ORG_TEAM_MANAGER`.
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

- When `Organisation.enabled` is false, the `OWNER` and `AFFILIATED` rows become
  empty (the relationship is unchanged); the Steward row is unchanged. The rule is
  in §4.9.
- The default organisation should not be disabled (F27).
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
`STEWARD` (`UPDATE_FULL`) can (F31). A future user-profile admin role maps to
`STEWARD`, so it can remove a member and enable/disable it (out of scope).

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
collection (§6.2.2).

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
`OrganisationIdentityProvider` is on the `Organisation` scope (§6.2.5).

#### 10.3.3 IdentityProviderIndex

* managed by "Organisation"

`organisationId` is `FULL` / `NORMAL`; `id` is `NORMAL` / `NONE`.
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
a future delegated user-profile admin role are `STEWARD` (`UPDATE_FULL`) and can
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
identity's own `OWNER` with `UPDATE` (§6.2.5); it does not require `UPDATE_FULL`.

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
- An individual `ORG_ORGANISATION_OWNER` role row resolves the caller to `OWNER`;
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
  `AuthenticationProfile` there, and does not resolve in another organisation. An
  identity-carried `PFM_AUTHENTICATION_PROFILE_ADMIN` resolves in either tenant; the
  screen hides the admin options outside the default organisation, but the screen is
  presentation and the API remains the authority.
- `AuthenticationProfileService.get` requires `READ_FULL`;
  `updatePersonalInformation` writes only the `NORMAL`-update fields and never
  `enabled`, `issuer` or `issuerSubject`.
- `OrganisationService.getSettings()` checks `READ`.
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
  `DELETE` (leave); an organisation owner (`STEWARD`) passes all six; the self
  `OWNER` cannot change `enabled` (F30, F31).
- Adding a second individual owner does not alter the first; removing the last
  owner is refused; a duplicate add is a no-op that does not advance `updated`.
- `OrganisationService.get` requires `READ_FULL` only when it hydrates the identity
  providers; `state()` requires `READ_FULL` and passes for the Steward and Owner.
- With `Organisation.enabled = false`, an Owner or Affiliated check is denied while
  the relationship remains `OWNER`/`AFFILIATED`, the Steward still receives its
  §10.2 row (including `state()`'s `READ_FULL`), and the system identity's `state()`
  check passes under the Steward role.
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
  membership; the authoriser does not guess membership.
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
  `PFM_AUTHENTICATION_PROFILE_ADMIN` row is not honoured there, while an
  identity-carried role is.
- A self `OWNER` cannot create an `AuthenticationProfile` for another identity:
  `OWNER` is resolved only when the requested identifier is the caller's own.
- A self `OWNER` cannot change `UserProfile.enabled`; a `STEWARD` can (F31).
- An `AGENT` identity gets no grant by identity kind; an `ORG_*` value on a
  **user** identity's `SecurityIdentity.roles` confers nothing.
- A system identity with `ORG_ORGANISATION_MEMBER` is denied `READ_FULL`; one with
  `ORG_ORGANISATION_OWNER` is denied `CREATE` and `DELETE`. The mapping grants only
  the matrix row it names.
- A passed `ORG_ORGANISATION_OWNER` role in a privileged request resolves `OWNER`;
  a passed `ORG_ORGANISATION_MEMBER` resolves `AFFILIATED`. They resolve only through
  the system-identity mapping, never as a user role.
- With `Organisation.enabled = false`, an Owner is denied `READ`, `READ_FULL`,
  `UPDATE` and the conditional `DELETE`; the denial does not silently demote the
  relationship to `NONE`. A system identity passing `ORG_ORGANISATION_OWNER` or
  `ORG_ORGANISATION_MEMBER` is emptied in the same way; one passing
  `PFM_ORGANISATION_PROVISIONING` keeps the Steward row.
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
  tenant is the default organisation (F8); in any other tenant only
  `SecurityIdentity.roles` is honoured for a user identity. A privileged
  provisioning request is not a counter-example: it passes
  `PFM_ORGANISATION_PROVISIONING` into its own request (§4.5), so
  `createOrganisation` does not require the caller's identity to carry the role.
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
- **Disabled organisation (confirmed):** `enabled` is object state, so it changes
  the effective permissions, not the relationship (§4.9). It empties the `OWNER`
  and `AFFILIATED` rows only — not the Steward row (§10.2) — and it also
  removes the Owner's conditional `DELETE`. It applies to the system identity by
  its resolved relationship too. The
  Steward keeps its §10.2 row so a non-default organisation can be
  re-enabled; the default organisation should not be disabled (F27), and no
  organisation-delete operation exists (F28). If the default organisation were
  disabled, platform roles could only be granted through other platform credentials
  (out of scope) and the default identity providers would not be shown. The
  enable/disable update advances the organisation's `updated`.
- **Steward permissions:** the Organisation Provisioning Steward has exactly the
  `STEWARD` row of §10.2. The read grants let the provisioning request perform
  `OrganisationService.state()` (`READ_FULL`) and read the organisation it
  provisions; `UPDATE_FULL` lets it enable or disable a non-default organisation.
  The sign-in reads are carried by the passed `ORG_ORGANISATION_OWNER` /
  `ORG_ORGANISATION_MEMBER` roles (through the system-identity mapping), and the
  provisioning create by the passed Steward role. The organisation-delete operation
  refuses the default organisation.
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
  `organisation_role` element collection with no surrogate id); it makes
  `getSettings()` `READ_FULL` (the spec makes it `READ`); it adds a
  `UserProfileService`; if present, it reads and updates the caller's own profile as
  `OWNER` (§6.2.5); it defers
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
  until the invitation/profile feature lands. The tests use fixtures. Do not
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
  update); the organisation owner and a future delegated user-profile admin role are
  `STEWARD` (`UPDATE_FULL`) and can. The provisioning create of `UserProfile` rows
  is out of scope; no system-identity mapping is defined for it — flag it if the
  create path needs one.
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

## 14 · Proposed changes to the governing documents

The design proposes; the implementation plan carries these; they are applied with
the build.

- **ARCHITECTURE-DECISIONS.md:**
  - a record for the six data permissions and the four relationships
    (`READ`/`READ_FULL` and `UPDATE`/`UPDATE_FULL`, which are independent; and
    `STEWARD` / `OWNER` / `AFFILIATED` / `NONE`), closing the world and naming the
    matrix as the authority;
  - a record for the generic role structure (the `RoleEntity` / `RoleHolderEntity`
    interfaces, one embeddable holder shape, no polymorphism, one collection table
    per owner, equality on the grant tuple);
  - a record that a platform role for a **user** identity is evaluated per request
    from `SecurityIdentity.roles` and from individual
    `OrganisationRole` rows on the default organisation whenever the tenant is
    exactly that organisation, regardless of the target object's schema — with no
    cross-schema read, so the row source is unavailable only in a request that has
    no organisation tenant (a group A request); that the default organisation is the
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
  edit); the `organisation_role` collection table and its shape (no surrogate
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
