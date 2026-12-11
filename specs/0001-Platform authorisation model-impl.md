# Implementation approach — Platform authorisation model

| Field | Value |
| --- | --- |
| Feature | `0001` — Platform authorisation model |
| Spec | `specs/0001-Platform authorisation model-spec.md` |
| Approach | `specs/0001-Platform authorisation model-impl.md` |
| Baseline | `dba1113ed5b53adeeedc588a40c42a92c99426bf` |
| Screens | none — backend and documentation only |
| State | Draft |
| Updated | 2026-12-09 |
| Author | Technical planner |

This approach is written against the approved, sealing spec (2026-12-09 12:53).
The spec is authoritative: this plan adds no requirement and removes none. Where
the spec delegates a detail to the implementation plan, the choice is recorded
here and in §1's *decisions* list. Caching, HTTP exception rendering,
provisioning, platform-role assignment, SCIM, the audit framework, the
Team/Project matrices and the `/organisation/roles` endpoint are out of scope and
are not designed here.

## 1 · Approach summary

Authorisation is **one `PlatformAuthoriser`** that resolves the principal's
relationship to the object by §10.1's **named conditions**:

- the **system user** is the internal `IdType.SYSTEM` identity minted by a
  privileged request. Its `SecurityIdentity.roles` are *exactly* the roles passed
  into `executePrivilegedRequestForOrganisation`; it has no identifier and no user
  facts. It resolves only that closed mapping (a bare identity is `NONE`) and
  carries no permission of its own.
- the **standard user** is a person resolved in the request's tenant. Its role
  comes from the organisation's role table (and the user-profile table for
  `AFFILIATED`) — **never** from `SecurityIdentity.roles`. A `PFM_*` role for a
  person lives only in the default organisation's role table, and a person who
  switches to a non-default organisation does not see it (F8).

`PlatformAuthoriser.getObjectRelationship` is the one seam: it takes the current
identity implicitly and only the object varies (F29), and it returns a fact set
(relationship + `Organisation.enabled`) resolved once and left separable for the
later cache. Per-entity permissions come from the explicit, closed-world matrix
(§10.2).

The role *structure* is the `RoleEntity` / `RoleHolderEntity` interface pair with
one `@Embeddable` holder shape (`Role`, `holderId`, `RoleHolderType`), no
polymorphism and no discriminator, one collection table per owner — for this
feature, `organisation_role` on `Organisation`. `UserProfile` is a new
`PermissibleEntity` with its own matrix: an organisation owner (or a future
user-profile admin) is `STEWARD` (all six, including `UPDATE_FULL`); self is
`OWNER` (`READ`, `READ_FULL`, `UPDATE`, `DELETE`); if both apply, `STEWARD`
applies. Attribute scopes are recorded with the existing build-time annotations,
services are moved to the axis each attribute needs, and the attribute
documentation is generated from the annotations by a build-time documentor that
also validates the matrix.

**Phases.** Three sequential phases, each closed by a stage gate (§8):

1. **Phase 1 — authoriser, role structure, data model and annotations.** The
   role interfaces and `OrganisationRole`, `UserProfile` and its settings, the
   migrations, the rewritten authoriser (the system/standard conditions, the fact
   set, the three matrices, the disabled rule, the helpers, `getRoles`), and the
   field annotations. It lands and is reviewable on its own; no service behaviour
   changes and no endpoint regresses.
2. **Phase 2 — service checkpoints and new operations.** `getSettings()` at
   `READ`, the `roles` hydration and its `READ_FULL` upgrade, the partial
   `updatePersonalInformation`, the named `enabled` update, owner management, and
   the internal `UserProfileService` with the effective-settings precedence and
   the self leave, with their tests.
3. **Phase 3 — documentation.** The build-time documentor, the authorisation
   page, the security documentation, and the spec §14 governing-document changes
   applied with the build.

**Decisions this plan makes where the spec delegates.** These are plan choices,
not new requirements:

- `UserProfile`'s fields, setting keys and converters (§2.3, §5) — the spec
  delegates these.
- The documentor's placement, class-file reader and generated output (§2.10).
- A small injected `java.time.Clock` for the new timestamp writes and a
  test-identity extension for person identities (§2.11).
- `executePrivilegedRequestForOrganisation` keeps its existing `vararg` shape;
  every current caller passes exactly one role. If a future caller passes several,
  each role resolves through the system mapping and the strongest relationship
  wins; the implemented matrices make `STEWARD` ⊇ `OWNER` ⊇ `AFFILIATED`, so no
  grant is lost. A caller needing anything else must raise it (§2.6).
- The `UserProfileService` is an **internal service**, not an API: no resource
  and no endpoint (§2.9). Spec §6.4 adds no API; the service is what gives the
  self-profile and locale settings a consumer.
- The `enabled` fact is resolved with the relationship in one facts call, as two
  named reads (the organisation row and the membership row) rather than one SQL
  statement, because the two facts live on unassociated entities and the spec
  requires one resolution, not one statement (§2.1.3).
- The self leave removes the membership record (a physical delete is safe today;
  if a later reference appears, a soft delete / membership removal is substituted)
  and the caller's individual role rows, applying the last-owner invariant (§2.8).

## 2 · Backend changes

All code is in `control-room/control-room` unless stated. No `common` project
changes: `@PermissionScope`, `AccessScope` and `@AttributeScope` already exist in
`common/common-core/.../annotation/Security.kt` with `BINARY` retention and are
used unchanged.

### 2.1 `PlatformAuthoriser` and the permission model

Files: `Security.kt` (rewrite the authoriser and its stale class KDoc), new
`PermissionMatrix.kt`, `Constants.kt` (`Role`).

#### 2.1.1 Vocabulary and outcomes

- `Permission`: exactly `CREATE`, `READ`, `READ_FULL`, `UPDATE`, `UPDATE_FULL`,
  `DELETE`. Keep the existing enum. No implication between any two grants (F2,
  F3).
- `Relationship`: exactly `STEWARD`, `OWNER`, `AFFILIATED`, `NONE`. Keep the
  existing enum; never derive a permission from its order.
- Outcome: permitted is `Uni<Unit>`; a permission denial is a failed `Uni`
  carrying `ai.hamoni.common.core.exception.SecurityException` (F4). An
  unauthenticated request may fail with `NotAuthorisedException` (a
  `SecurityException` subtype).
- A **programming defect** (an unsupported requested type, a missing matrix
  entry) fails with `ServiceException`. That is still closed-world (the check
  never returns `Unit`); it is not a permission decision.
- Creation is the same path (F5): the identifier may be null; every other check
  requires a non-null identifier.

#### 2.1.2 Identity kinds

- Keep the inline guard at the top of `checkObjectPermission`: accepted when the
  identity is non-anonymous **and** carries `ID_ATTRIBUTE_ID_TYPE` as an
  `IdType`. Do not add a second system path.
- `getAuthenticationProfileId(): UUID?` reads `ID_ATTRIBUTE_ID` (already correct
  at baseline; keep the regression test).
- `isCurrentUserSystem()`: `ID_ATTRIBUTE_ID_TYPE == IdType.SYSTEM` **and**
  `ID_ATTRIBUTE_ON_BEHALF_OF` is a `Principal`. There is no
  `ID_ATTRIBUTE_SYSTEM` attribute.
- The system user is the only identity whose `SecurityIdentity.roles` is read.
  The standard user's role comes from the role table only (§10.1). An `AGENT`
  identity is not the system user; it follows the standard condition, and with no
  id, profile or role row it resolves `NONE`.

#### 2.1.3 `getObjectRelationship` — the single seam and the fact set

```kotlin
internal data class ObjectRelationship(
    val relationship: Relationship,
    /** The current organisation's `enabled`; null when the request has no
     *  organisation tenant or the organisation row does not exist. */
    val organisationEnabled: Boolean?,
)

internal fun getObjectRelationship(
    clazz: KClass<out PermissibleEntity>,
    id: UUID?,
): Uni<ObjectRelationship>
```

- It takes the current identity implicitly and only the object varies. It
  **MUST NOT** take a holder or identity identifier (F29); a caller-supplied
  subject would be a bypass. It must not be confused with the presentation
  `getRoles()`.
- It is the **only** costly, cacheable seam; a later cache wraps it without
  changing the checks. `checkObjectPermission` calls it exactly once.
- It dispatches on the requested type — `Organisation`, `AuthenticationProfile`,
  `UserProfile` — and fails closed (`ServiceException`) for any other type.
- It branches **first** on `isCurrentUserSystem()`:
  - the system user resolves only `SecurityIdentity.roles` through the closed
    system mapping (§2.1.4) and reads `Organisation.findEnabled(tenantId)` for
    the fact set; it never reads the role table or the user profile;
  - the standard user resolves only the current tenant's role table and the user
    profile (§2.1.5–§2.1.7) and never reads `SecurityIdentity.roles`.
- The request tenant is the **only** scope. A non-null `Organisation` id that is
  not the tenant is `NONE`; a request with no organisation tenant (a group A
  request addressing `PLATFORM_SCHEMA`) skips the role-table and
  user-profile reads, so a default-organisation `PFM_*` row is not honoured
  there.

The fact set is resolved in one call:

- a **system** role from `SecurityIdentity.roles` (in memory), or a **standard**
  role from the current tenant's role table via one named query
  (`Organisation.findRolesByHolder`, §5);
- the caller's `UserProfile.enabled` via one primary-key read
  (`UserProfile.findEnabled`) — only when the standard relationship needs the
  membership fact;
- `Organisation.findEnabled(tenantId)` via one primary-key read — in the same
  fact set, never a separate per-operation check, and it never changes the
  relationship.

The authoriser injects `ConfigurationService` (the flags and the default
organisation id), `Organisation.Repo` and `UserProfile.Repo` besides the existing
`SecurityIdentity` and `TenantResolver`. It holds no request state.

#### 2.1.4 The system user's closed mapping

The system user's authority is **exactly** the roles passed into
`executePrivilegedRequestForOrganisation`; there is no identity-kind grant. The
mapping is per requested type (spec §10.1 "System user condition"):

| Passed role | Requested type | Relationship |
| --- | --- | --- |
| `PFM_ORGANISATION_PROVISIONING` | `Organisation` | `STEWARD` |
| `ORG_ORGANISATION_OWNER` | `Organisation` | `OWNER` |
| `ORG_ORGANISATION_MEMBER` | `Organisation` | `AFFILIATED` |
| `PFM_AUTHENTICATION_PROFILE_ADMIN` | `AuthenticationProfile` | `STEWARD` |
| any role | `UserProfile` | `NONE` (no system condition) |
| none, or anything else | any | `NONE` |

- A role on the wrong type is `NONE` (`ORG_ORGANISATION_OWNER` on an
  `AuthenticationProfile`; `PFM_AUTHENTICATION_PROFILE_ADMIN` on an
  `Organisation`).
- The tenant guard applies: a non-null `Organisation` id must equal the current
  tenant, so a role minted for one tenant grants nothing in another.
- The `Organisation.enabled` rule applies to the mapped relationship: a passed
  `ORG_ORGANISATION_OWNER`/`ORG_ORGANISATION_MEMBER` is emptied on a disabled
  organisation, while a passed provisioning role keeps the Steward row.
- The system user never reads the role table or the user profile, even if a row
  with the same holder exists (it has no holder id).

#### 2.1.5 Organisation relationship — standard user

For a **standard user**, resolve these conditions (the strongest wins when
more than one applies; the §10.1 "Standard user condition" column):

1. **Tenant guard.** For a non-null `id`, if `id.toString() != tenantId`, the
   relationship is `NONE`. There is no cross-tenant read.
2. **Role-table provisioning row.** `PFM_ORGANISATION_PROVISIONING` in the current
   tenant's role table → `STEWARD`, only when the tenant is exactly the default
   organisation.
3. **Role-table owner row.** The caller's individual `ORG_ORGANISATION_OWNER` row in
   the current organisation's role table → `OWNER`, whether or not the caller's
   `UserProfile` is enabled.
4. **Role-table membership.** The caller's `UserProfile.enabled == true` in the
   current organisation → `AFFILIATED`.
5. Otherwise `NONE`.

The strongest relationship wins when more than one applies (the implemented
matrices are nested `STEWARD` ⊇ `OWNER` ⊇ `AFFILIATED`). `SecurityIdentity.roles`
is **not** consulted. A team-held row never resolves (`RoleHolderType.INDIVIDUAL`
is fixed by the query); the authoriser does not guess membership.

`id == null` is reachable only from `CREATE`; it skips the tenant guard and
resolves the role-table facts as above. The `NONE` `CREATE` footnote (multi-
organisation and self-provisioning) is composed into the matrix (§2.1.8).

#### 2.1.6 AuthenticationProfile relationship — standard user

For a **standard user** (§10.1):

1. **Role-table provisioning row.** `PFM_AUTHENTICATION_PROFILE_ADMIN` in the default
   organisation's role table → `STEWARD`, only when the tenant is exactly the
   default organisation, even though the target lives in the platform schema.
2. **Self.** `id != null && id == getAuthenticationProfileId()` → `OWNER`. The id
   is the UUIDv5 of the caller's `issuer|subject`, so this is the §10.1
   "issuer and subject match the caller" condition; the self-create rule follows.
3. **Peer.** The current tenant is an organisation, the caller's Organisation
   relationship is non-`NONE`, and the target has `UserProfile.enabled == true`
   in that organisation → `AFFILIATED`. The `organisations` pointer is not
   consulted: the enabled `UserProfile` is the authority (the ADR-0066 access
   check). In this feature no peer-profile endpoint exists; only the relationship
   is resolved.
4. Otherwise `NONE`. A null id without the administrator role is `NONE`.

The strongest relationship wins (`STEWARD` ⊇ `OWNER` ⊇ `AFFILIATED`).

#### 2.1.7 UserProfile relationship — standard user

`UserProfile` is a `PermissibleEntity` (F12). For a **standard user** (§10.1):

1. **Administrator.** The caller's individual `ORG_ORGANISATION_OWNER` row in the
   current organisation's role table → `STEWARD` (all six, including
   `UPDATE_FULL`). A future user-profile admin role (for example `ORG_USER_ADMIN`,
   out of scope) extends this rule; it is not added to the `Role` enum here.
2. **Self.** `id != null && id == getAuthenticationProfileId()` → `OWNER`
   (`READ`, `READ_FULL`, `UPDATE`, `DELETE`).
3. Otherwise `NONE`.

**When both the administrator and the self apply, `STEWARD` applies** (all six);
there is no `OWNER` precedence (spec §10.1, §10.2.3). A plain self (`OWNER`) has
no `UPDATE_FULL`, so cannot enable or disable the profile, but can leave via
`DELETE`. An organisation owner acting on their own profile is `STEWARD` and can.

For a **system user**: `NONE` (no identifier and no user facts; the
`UserProfile` provisioning create is out of scope and has no system-identity
mapping).

#### 2.1.8 The effective permissions, the matrices and the disabled rule

`PermissionMatrix.of(...)` returns the matrices **exactly** as spec §10.2, with
the two conditional footnotes composed once at startup:

**Organisation** (§10.2.1)

| Permission | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| `CREATE` | yes | — | — | only with multi-organisation **and** self-provisioning¹ |
| `DELETE` | yes | only with both flags² | — | — |
| `READ` | yes | yes | yes | — |
| `READ_FULL` | yes | yes | — | — |
| `UPDATE` | yes | yes | — | — |
| `UPDATE_FULL` | yes | — | — | — |

¹ ² composed into the map once when the authoriser bean is constructed, from
`ConfigurationService.isMultiOrganisation` and
`ConfigurationService.isMultiOrganisationSelfProvisioning`; not a runtime check.

**AuthenticationProfile** (§10.2.2)

| Permission | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| `CREATE` | yes | yes (self-create only) | — | — |
| `DELETE` | yes | — | — | — |
| `READ` | yes | yes | yes | — |
| `READ_FULL` | yes | yes | — | — |
| `UPDATE` | yes | yes | — | — |
| `UPDATE_FULL` | yes | — | — | — |

**UserProfile** (§10.2.3)

| Permission | Steward | Owner | Affiliated | None |
| --- | --- | --- | --- | --- |
| `CREATE` | yes | — | — | — |
| `DELETE` | yes | yes (self leave) | — | — |
| `READ` | yes | yes | — | — |
| `READ_FULL` | yes | yes | — | — |
| `UPDATE` | yes | yes | — | — |
| `UPDATE_FULL` | yes | — | — | — |

The Team block (§10.2.4) is design evidence only and is **not** added.

Effective-permission step:

- look up `relationshipToPermissionMapping[clazz]` and the relationship's row; an
  unknown type or absent relationship is not permitted (closed-world, F3);
- apply the **disabled-organisation rule** only to the `Organisation` matrix, to
  every identity by its resolved relationship: if `organisationEnabled == false`
  and the relationship is `OWNER` or `AFFILIATED`, the row becomes empty (so the
  Owner also loses the conditional `DELETE`); the `STEWARD` row is kept; a
  disabled organisation does not affect the `AuthenticationProfile` or
  `UserProfile` matrices; the relationship is unchanged (F19).

#### 2.1.9 `getRoles()` — presentation only

- Resolve the Organisation relationship once. If it is non-`NONE`, return
  `ORG_ORGANISATION_MEMBER`; if it is `OWNER`, return `ORG_ORGANISATION_OWNER`.
  These are the §10.1 *Effective role* values (`organisation_member`,
  `organisation_owner`).
- Do not return `PFM_*` roles, Project/Process roles, or a `team_member` role
  (not added to the enum).
- For the system user, return the empty set (no presentation projection).
- `getRoles()` is not an authorisation input and is never called by a check. It
  is not exposed by an endpoint in this feature.

#### 2.1.10 Helper family

Keep the six top-level `inline` helpers and their object overloads:

`checkObjectCreate(id: UUID? = null)`, `checkObjectCreate(obj)`,
`checkObjectRead(id|obj)`, `checkObjectReadFull(id|obj)`,
`checkObjectUpdate(id|obj)`, `checkObjectUpdateFull(id|obj)`,
`checkObjectDelete(id|obj)`.

Every helper passes the supplied identifier (the `checkObjectDelete(id)` defect is
already fixed at baseline; keep the regression test). No helper passes `null`.
Object overloads throw `IllegalArgumentException` when the identifier is missing.

#### 2.1.11 Removed / not added

- `checkOrganisationAccess()` — there is no separate admission method (F6).
- The stale authoriser class KDoc describing the abandoned "getEffectivePermissions
  by SQL" design; replace it with the system/standard conditions,
  `getObjectRelationship`, the fact set and the matrices.
- **No `RoleResolver` and no `EntityRoleStore`.** The seam is
  `PlatformAuthoriser.getObjectRelationship`; it reads the role rows through
  `Organisation.Repo` and never exposes a holder-identifier method.
- No identity-kind permission table; no permission is attached to the identity
  kind.
- Do **not** remove the `ORG_*` roles from the privileged requests; they are the
  system user's mechanism (§2.6).
- Do **not** consult `SecurityIdentity.roles` for a standard user (the current
  non-system path does; remove that check).

### 2.2 Role structure

Files: new `data/Role.kt`; `data/Organisation.kt`; `Constants.kt`.

- `data/Role.kt` (package `ai.hamoni.control_room.data`) declares:
  - `interface RoleEntity<T : RoleHolderEntity> { var roles: MutableSet<T> }`
  - `interface RoleHolderEntity { var role: Role; var holderId: UUID; var holderType: RoleHolderType }`
  - `@Serializable enum class RoleHolderType { @SerialName("individual") INDIVIDUAL,
    @SerialName("team") TEAM }`
  - `@Embeddable @Serializable @PermissionScope(Organisation::class)
    class OrganisationRole(override var role: Role, override var holderId: UUID,
    override var holderType: RoleHolderType) : CommonCollection(), RoleHolderEntity`
    with `@Column(name = "role", nullable = false, updatable = false)` and
    `@Convert(converter = RoleConverter::class)`; `@Column(name = "holder_id",
    nullable = false, updatable = false)` with
    `@Serializable(with = UUIDSerializer::class)`; `@Column(name = "holder_type",
    nullable = false, updatable = false)` with
    `@Convert(converter = RoleHolderTypeConverter::class)`.
  - `equals`/`hashCode` on the **grant tuple** `(role, holderId, holderType)` —
    the documented exception to "equality uses the technical identifier"
    (CODING-STANDARDS §9/§14). No `isSameRoleAs` unless a need appears.
  - `RoleConverter` / `RoleHolderTypeConverter` using one code map each, derived
    from the enum's own serialisation descriptor
    (`Role.serializer().descriptor.getElementName(ordinal)`), so the stored value
    is the `@SerialName` code (for example `organisation_owner`) and cannot
    drift. `Role` and `RoleHolderType` are `@Serializable`, so their generated
    serialisers are the wire mapping; no second serializer is added.
- `Constants.kt`: add `@Serializable` to `Role` (its `@SerialName` codes stay; the
  code already uses `ORG_ORGANISATION_MEMBER` with code `organisation_member`).
  The enum name is what `SecurityIdentity.roles` carries (the system user only);
  the code is the persisted/wire form.
- `Organisation` implements `RoleEntity<OrganisationRole>` and declares:

```kotlin
@field:AttributeScope(read = AccessScope.FULL, update = AccessScope.NORMAL)
@ElementCollection
@CollectionTable(
    name = "organisation_role",
    joinColumns = [JoinColumn(name = "organisation_id")],
    foreignKey = ForeignKey(name = "fk_organisation_role"),
    uniqueConstraints = [UniqueConstraint(
        name = "uk_organisation_role",
        columnNames = ["role", "holder_type", "holder_id"],
    )],
    indexes = [Index(name = "idx_organisation_role_holder", columnList = "holder_type, holder_id")],
)
override var roles: MutableSet<OrganisationRole> = mutableSetOf()
```

  - **`OrganisationRole` is `@Serializable` and `Organisation.roles` is returned
    by hydration** — it is passed to the UI for management (§6.2.2, F13). Do not
    hide the rows and do not add a surrogate `id`.
  - The unique key is `(role, holder_type, holder_id)` (no `organisation_id`:
    the table is per organisation). The holder lookup uses the separate
    `(holder_type, holder_id)` index; do not fold the two.
  - No cascade on the foreign key. No organisation-delete operation exists
    (F28); a later one must remove the role rows or add `ON DELETE CASCADE`.
  - `Organisation.roles` read `FULL` / update `NORMAL`: the owner can manage the
    roles, and a `roles` hydration upgrades the read to `FULL` (§2.7).
  - The `/organisation/roles` endpoint is out of scope; an internal owner
    management path writes the rows (§2.8).

### 2.3 `UserProfile` and its settings

File: new `data/UserProfile.kt` (plus the existing data files for annotations).

- `UserProfile` (`@Entity`, `@Table(name = "user_profile")`, organisation
  schema): extends `KeyedEntity` (assigned identity UUID, `created`, `updated`,
  `record_version`), implements **`PermissibleEntity`** (F12) and
  `SettingsEntity<UserProfileSetting>`, and is `@Serializable`. It governs itself
  (no `@PermissionScope` is needed; absent = itself).
  - `var enabled: Boolean` — `@field:AttributeScope(read = NORMAL, update = FULL)`.
  - `override var settings: MutableSet<UserProfileSetting>` — NORMAL/NORMAL
    (absent annotation).
  - No name, email or organisation id: those stay on the platform profile / the
    schema.
  - A future user-profile admin role maps to `STEWARD`; it is not added now.
- `UserProfileSetting` (`@Embeddable`, `@Serializable`, `CommonCollection`,
  `SettingsHolderEntity<UserProfileSettingKey<*>>`): `key` (converted), `value`
  (`TEXT`, nullable), `@CollectionTable(name = "user_profile_setting",
  joinColumns = [JoinColumn(name = "user_profile_id")],
  foreignKey = ForeignKey(name = "fk_user_profile_setting"))`, unique
  `(user_profile_id, key)`.
- `UserProfileSettingKey`: a closed sealed hierarchy mirroring
  `OrganisationSettingKey`'s locale keys — `Country` (`country`, `HK`),
  `Language` (`language`, `en`), `Timezone` (`timezone`, `utc`) — with `code`,
  `default`, `decode`, `encode`, `fromCode`, a JPA converter and a serializer.
  Do not include the organisation sign-in keys.
- `UserProfile.Repo : RecordRepository.Reactive.CustomId<UserProfile, UUID>` with
  the named queries in §5.

The provisioning of `UserProfile` rows is **out of scope**, and there is no
system-identity mapping for it. Do not describe the `AFFILIATED` relationship,
the `UserProfile` self case or the delegated admin as working end to end; tests
use fixtures.

### 2.4 Attribute scopes

The single attribute-scope section is spec §10.3. Apply exactly:

| Entity / field | Read | Update | Change |
| --- | --- | --- | --- |
| `Organisation.name`, `settings` | `NORMAL` | `NORMAL` | none (default) |
| `Organisation.enabled` | `NORMAL` | `FULL` (named update only) | **add** `@field:AttributeScope(read = NORMAL, update = FULL)` |
| `Organisation.identityProviders` | `FULL` | `NORMAL` | none (present) |
| `Organisation.roles` | `FULL` | `NORMAL` | **add** (with the serialisable collection, §2.2) |
| `OrganisationIdentityProvider.name` | `NORMAL` | `NORMAL` | none (default) |
| `OrganisationIdentityProvider.url`, `clientId`, `enabled`, `order` | `FULL` | `NORMAL` | **add** `@field:AttributeScope(read = FULL)` |
| `OrganisationIdentityProvider.clientSecret` | `NONE` | `NORMAL` | **add** `@field:AttributeScope(read = NONE, update = NORMAL)`; read is serialisation-enforced (transient + write-only) |
| `IdentityProviderIndex.organisationId` | `FULL` | `NORMAL` | none (present) |
| `IdentityProviderIndex.id` | `NORMAL` | `NONE` | **add** `@AttributeScope(read = NORMAL, update = NONE)` to `AutoKeyedEntity.id` |
| `UserProfile.enabled` | `NORMAL` | `FULL` | **add** |
| `UserProfile.settings` | `NORMAL` | `NORMAL` | none (default) |
| `OrganisationRole.role`, `holderId`, `holderType` | `NORMAL` | `NONE` | **add** `@field:AttributeScope(read = NORMAL, update = NONE)` |
| `OrganisationRole.created`, `updated` | `FULL` | `NONE` | none (from `CommonCollection`) |
| `AuthenticationProfile.*` | as §10.3.6 | as §10.3.6 | verify only (already correct at baseline) |

`@PermissionScope`: `Organisation`, `AuthenticationProfile` and `UserProfile`
govern themselves (they implement `PermissibleEntity`);
`OrganisationIdentityProvider` and `IdentityProviderIndex` already name
`Organisation`; `OrganisationRole` gains `@PermissionScope(Organisation::class)`
so the documentor generates the §10.3.5 table. `UserProfileSetting` is an
embeddable without a §10.3 table and is skipped. Do **not** make
`OrganisationIdentityProvider` a `PermissibleEntity`.

The annotations are documentation metadata only. `@PermissionScope` never drives
a runtime lookup; a service requests the check on the type it is after. The code
is authoritative once implemented; the documentor validates the annotations
against the matrix. `clientSecret`'s `NONE` read is not a permission; the
documentor treats `NONE` that way, and does not count the public sign-in
projection or the internal `IdentityProviderIndex` lookup as an attribute read.

### 2.5 Repositories, named queries and mutations

Declare the queries on the owning entity (JPA `@NamedQuery`) and execute them
from the repository; do not build JPQL inline in a service (CODING-STANDARDS
§10). Use JPA `@NamedQuery` rather than the `jakarta.data.repository.Query`
annotation, which cannot register custom types (the existing startup-registration
note in `Organisation.Repo` explains why).

On `Organisation`:

- `Organisation.findEnabled` — `SELECT o.enabled FROM Organisation o WHERE o.id = :id`
  (`Uni<Boolean?>`, `singleResultOrNull`).
- `Organisation.findRolesByHolder` — `SELECT r.role FROM Organisation o JOIN o.roles r WHERE o.id = :organisationId AND r.holderType = :holderType AND r.holderId = :holderId`.
- `Organisation.countRoleHolders` — `SELECT COUNT(r) FROM Organisation o JOIN o.roles r WHERE o.id = :organisationId AND r.holderType = :holderType AND r.role = :role`.
- `Organisation.updateEnabled` — `UPDATE Organisation o SET o.enabled = :enabled, o.updated = :updated WHERE o.id = :id`.
- `Organisation.touch` — `UPDATE Organisation o SET o.updated = :updated, o.version = o.version + 1 WHERE o.id = :id`.

Native mutations built once at startup in `Organisation.Repo.registerQueries`
(alongside `insertSettingSql`, using the `{h-schema}` placeholder and dialect
quoting):

- `insertOrganisationRoleSql` — insert `(organisation_id, role, holder_id,
  holder_type, created, updated)`.
- `deleteOrganisationRoleSql` — delete by `(organisation_id, role, holder_id,
  holder_type)`, and a variant by `(organisation_id, holder_type, holder_id)` for
  the leave clean-up.

On `UserProfile`:

- `UserProfile.findEnabled` — `SELECT u.enabled FROM UserProfile u WHERE u.id = :id` (`Uni<Boolean?>`).
- `UserProfile.getSettings(keys)` — `SELECT s.key, s.value FROM UserProfile u JOIN u.settings s ON s.key IN :keys WHERE u.id = :id` (returns `Tuple`; the service decodes).
- Native `insertUserProfileSettingSql`, `updateUserProfileSettingSql`.
- `UserProfile.deleteById` / the repository's delete for the leave.

On `AuthenticationProfile`:

- `AuthenticationProfile.updatePersonalInformation` — `UPDATE AuthenticationProfile p SET p.name = :name, p.familyName = :familyName, p.givenName = :givenName, p.email = :email, p.updated = :updated WHERE p.id = :id`.

`Organisation.Repo.registerQueries` gains the role and user-profile-setting
native SQL; it already runs at startup from `SecurityHelpers.databaseWarmup`.

### 2.6 Privileged-request identity — `SecurityHelpers`

File: `Security.kt` (the `SecurityHelpers` class).

- `executePrivilegedRequestForOrganisation` keeps its existing shape: it mints a
  fresh request scope, sets the tenant fallback, and installs a
  `QuarkusSecurityIdentity` with `IdType.SYSTEM`, `ID_ATTRIBUTE_ON_BEHALF_OF` and
  the passed roles. Update the KDoc: the passed roles **are the identity's
  authority**, resolved through §10.1's system mapping; a bare identity resolves
  `NONE`; a null/unknown role is permitted nothing; the role grants only in the
  minted tenant.
- **Keep the `ORG_*` roles at every sign-in call site.** They are the mechanism;
  do not replace them and do not remove them:
  - `getIdentityProviderById`: `ORG_ORGANISATION_OWNER` (`getIdentityProvider`
    needs `READ_FULL`).
  - `listIdentityProviders`, default providers: `ORG_ORGANISATION_OWNER`
    (`getIdentityProviders` needs `READ_FULL`).
  - `listIdentityProviders`, default highlight setting:
    `ORG_ORGANISATION_MEMBER` (`getSetting` needs `READ`).
  - `listIdentityProviders`, non-default organisation: `ORG_ORGANISATION_OWNER`
    (the request calls `state()` at `READ_FULL`, `getSettings(keys)` at `READ`
    and `getIdentityProviders` at `READ_FULL`; the Owner row carries all three).
  - `createOrganisation`: `PFM_ORGANISATION_PROVISIONING` (`CREATE`, and its
    providers through `addIdentityProvider` at `UPDATE`; the Steward row has all
    six).
  - `databaseWarmup`: none (it calls no checked service).
- Every caller passes one role; the mapping is per role. A future multi-role
  caller is a deliberate decision (see §1's decisions list).
- Note on the spec's §11.1 bullet that names `ORG_ORGANISATION_MEMBER` for the
  settings read: the non-default sign-in request passes `ORG_ORGANISATION_OWNER`
  because the same request also reads the providers at `READ_FULL` and calls
  `state()` at `READ_FULL`; the Owner row carries `READ` too. The
  default-organisation highlight setting is the `ORG_ORGANISATION_MEMBER` request.
  Both mappings are covered by tests; no service changes.
- `createOrganisation` stays the **preferred provisioning entry point**: it
  checks `state()` (`READ_FULL`), calls `DatabaseUpdater.updateOrganisation`,
  then `organisationService.create` (`CREATE`, with its providers through
  `addIdentityProvider` at `UPDATE`). Keep the existing caller-entitlement `TODO`
  and do **not** design the check; it is out of scope and currently unreachable
  (the method is `internal`; the only caller is the startup initialiser). No
  endpoint exposes it.
- `getAndSyncAuthenticationProfile` keeps the claim sync. It writes `name`,
  `familyName`, `givenName` and `email` as a projection refresh through
  `updatePersonalInformation` (`OWNER`/`UPDATE`); it needs no `UPDATE_FULL`, is
  not an HTTP write, and adds no form. Do not touch the issuer/subject mismatch
  guard (it is correct at baseline).

### 2.7 Service checkpoints

All services keep the `SessionOperations` style: `withStatelessSession` for
reads, `withStatelessTransaction` for writes, never `@Transactional`. The
authoriser is called inside the service's session and opens nothing of its own.

| Service / method | Required check | Change |
| --- | --- | --- |
| `OrganisationService.create` | `CREATE` on `Organisation` (the id is pre-assigned from the tenant) | none: the providers go through `addIdentityProvider` (`UPDATE`), which the provisioning Steward holds. Add a test. |
| `OrganisationService.state()` | `READ_FULL` on `Organisation` | keep (F21); do not wrap a `SecurityException` in the generic `ServiceException`. |
| `OrganisationService.getSettings()` | `READ` | **Phase 2**: from `READ_FULL`. |
| `OrganisationService.getSetting` / `getSettings(keys)` | `READ` | none (already). |
| `OrganisationService.get(hydrate)` | `READ`, **plus** `READ_FULL` when `IDENTITY_PROVIDERS` **or** `ROLES` is in the hydrate set | Phase 2. |
| `OrganisationService.getIdentityProviders` / `getIdentityProvider` | `READ_FULL` | none (already). |
| `OrganisationService.addIdentityProvider` | `UPDATE` | none (already). |
| `OrganisationService.updateEnabled(enabled)` (new) | `UPDATE_FULL` | Phase 2 (§2.8). |
| `OrganisationService.addOwner` / `removeOwner` (new) | `UPDATE`; invariants | Phase 2 (§2.8). |
| `AuthenticationProfileService.get` | `READ_FULL` | none (already). |
| `AuthenticationProfileService.create` | `CREATE` (self, pre-assigned id) | none. |
| `AuthenticationProfileService.updatePersonalInformation` | `UPDATE`; writes only `name`, `familyName`, `givenName`, `email` | Phase 2 — named partial update (§2.8). |
| `UserProfileService.get` / `getEffectiveSetting(s)` (new) | `READ` on the target `UserProfile` (self `OWNER`, administrator `STEWARD`) | Phase 2 (§2.9). |
| `UserProfileService.updateSetting` / `update` (new) | `UPDATE` on the target `UserProfile` | Phase 2 (§2.9). |
| `UserProfileService.setEnabled` (new) | `UPDATE_FULL` on the target `UserProfile` | Phase 2 (§2.9). |
| `UserProfileService.leave` (new) | `DELETE` on the caller's own `UserProfile` | Phase 2 (§2.9). |

A list is gated once; no service performs a per-row check. `state()` is a normal
`READ_FULL` check: the Steward (provisioning) and the Owner (sign-in) rows both
carry it, so it is satisfied by the passed role.

### 2.8 Named updates, owner management and the enable/disable update

File: `service/Organisation.kt`.

- **`updateEnabled(enabled: Boolean)`**:
  - `checkObjectUpdateFull<Organisation>(tenantId)`.
  - One `withStatelessTransaction` executing the named update
    `Organisation.updateEnabled`, which sets `enabled` **and** `updated` in the
    same transaction. Keep `Organisation.enabled` `updatable = false`; the named
    update is the only writer and advances the timestamp (the cache key).
  - **No default-organisation guard.** F27 is `SHOULD NOT`, not a physical lock:
    the update is allowed, and the consequences (platform roles only through
    other platform credentials; the default identity providers not shown) are
    documented in the authorisation page. Do not add a rejection.
  - No resource is added.
- **`addOwner(holderId)` / `removeOwner(holderId)`**:
  - `checkObjectUpdate<Organisation>(tenantId)`.
  - One `withStatelessTransaction`. `addOwner`: validate the holder has a
    `UserProfile` **row** in the current tenant (existence, not `enabled`) —
    otherwise refuse (`InvalidParameterException`); insert the individual
    `ORG_ORGANISATION_OWNER` row directly; **do not pre-check for a duplicate**
    (the unique constraint rejects it and the database error surfaces, F14, §12).
    Then run `Organisation.touch` (sets `updated`, increments `record_version`)
    in the same transaction. `removeOwner`: if the caller is removing the last
    individual `ORG_ORGANISATION_OWNER` row, refuse as a domain outcome (the
    last-owner invariant, F16, not authorisation); otherwise delete the row and
    `touch`. A duplicate grant never reaches `touch` (the insert fails first).
  - No `PFM_*` row and no `TEAM` holder can be written by this path.
- **`AuthenticationProfileService.updatePersonalInformation`**:
  - `checkObjectUpdate(profile)` (OWNER/self, `UPDATE`).
  - One transaction executing the named update
    `AuthenticationProfile.updatePersonalInformation`, which sets only `name`,
    `familyName`, `givenName`, `email` and `updated`. It cannot write `enabled`
    (`FULL`), `issuer` or `issuerSubject` (`NONE`).
  - It is not exposed as an HTTP write.
- **Clock**: inject `java.time.Clock` into the writing services (new
  `ClockProducer.kt` producing `Clock.systemUTC()`), use `Instant.now(clock)` for
  the new `updated` values, and switch `OrganisationService.create`'s existing
  `Instant.now()`. Tests override it with a fixed clock where they assert a
  timestamp; otherwise assert that it advanced.

### 2.9 `UserProfileService`, effective settings and the self leave

New file `service/UserProfile.kt` (internal service; **no resource, no
endpoint**):

- `get(profileId: UUID? = null)` — self when null, otherwise the administrator
  target; `checkObjectRead<UserProfile>(id)`. The self is `OWNER` (or `STEWARD` if
  the caller is also an organisation owner); another profile is `STEWARD` for an
  organisation owner.
- `getEffectiveSetting(key)` / `getEffectiveSettings(keys)` — the target profile;
  resolve **user setting → organisation setting → key default**. The membership
  gate is the `UserProfile` `OWNER`/`STEWARD` check; the organisation settings
  read is the caller's ordinary `READ` on `Organisation` where an administrator
  target is used.
- `updateSetting(key, value)` / `update(profile)` — `checkObjectUpdate<UserProfile>(id)`.
  The `enabled` attribute is not writable here (it is `FULL` update and the self
  `OWNER` has no `UPDATE_FULL`); it is not silently written.
- `setEnabled(profileId, enabled)` — `checkObjectUpdateFull<UserProfile>(profileId)`;
  the `STEWARD` (organisation owner, or a future delegated user-profile admin)
  passes (F31). A plain self `OWNER` is denied.
- `leave()` — `checkObjectDelete<UserProfile>(callerId)`; one transaction that
  removes the caller's membership record and settings, removes the caller's
  individual role rows, and applies the last-owner invariant (an owner who is
  the last owner cannot leave). A physical delete is safe today because nothing
  references `user_profile`; if a later reference appears, substitute a soft
  delete / membership removal while keeping the `DELETE` semantics (§12).
- No HTTP resource.

### 2.10 Documentor (Phase 3)

New file `command/AuthorisationDocument.kt`; `build.gradle.kts` task.

- A plain `main` (not a Quarkus command) run by a `JavaExec` task
  `authorisationDocumentation`, with the compiled main classes on the classpath
  and their directories passed as a system property. It must not start a
  database.
- It reads **class files** with the JDK Class-File API (`java.lang.classfile`,
  available on the Java 25 target) because `@PermissionScope`/`@AttributeScope`
  are `BINARY` retention (invisible to runtime reflection). For each `@Entity`
  and each `@Embeddable` carrying `@PermissionScope`:
  - resolve the governing type — `@PermissionScope.governedBy`, else the type
    itself when it implements `PermissibleEntity`;
  - build the base/full read/update sets from `@AttributeScope` (absent =
    `NORMAL`/`NORMAL`);
  - validate against `PermissionMatrix.of(true, true)`: a `FULL` read attribute
    whose governing matrix has no `READ_FULL` row fails; a `FULL` update
    attribute with no `UPDATE_FULL` row fails; a non-permissible entity with no
    `@PermissionScope` fails. Embeddables without `@PermissionScope` (for
    example `UserProfileSetting`) and projections are skipped. `NONE` on read is
    "not a permission" and is never reported.
  - never report `IdentityProviderIndex.organisationId` (internal lookup) or the
    public sign-in projection as unchecked reads.
- Output: an AsciiDoc partial with one attribute table per entity, the three
  implemented matrices (from `PermissionMatrix`), the §10.1 system/standard
  relationship table and the system-identity mapping, written to the build
  directory. A `docs` Gradle task copies it into
  `docs/modules/ROOT/partials/` before `antora`, mirroring the SQL copy-back
  pipeline (ADR-0067). A validation failure exits non-zero and fails the build.
  Generated output is never hand-edited.

### 2.11 Test support

`control-room/control-room/src/test/kotlin/ai/hamoni/control_room/Base.kt`:

- Extend `@TestSecurityRoles` with `val id: String = ""`; when non-blank, add
  `ID_ATTRIBUTE_ID = UUID.fromString(id)` to the built identity. Person tests use
  `type = IdType.USER, id = "<profile uuid>"`; agent tests `type = IdType.AGENT`.
  The default stays `SYSTEM` (no id), which is the system-user fixture.
- Add a fixed-clock producer for the tests that assert a timestamp.
- Add helpers to insert the `UserProfile` and `OrganisationRole` fixtures the
  relationship tests need (the `UserProfile` provisioning is out of scope).

## 3 · Screens

None. The spec records **none — backend and documentation only**, and there is
no `specs/0001-Platform authorisation model-screens/` directory, so no screen
design was required or produced.

| Screen | File | What to implement |
| --- | --- | --- |
| none | — | — |

## 4 · Frontend changes

None. No component, service, route or state changes. `Organisation.roles` is now
returned when the `roles` hydration is requested; that is a response-shape change
for an out-of-scope management screen, not UI work in this feature. The role
codes are the `@SerialName` values (`organisation_owner`, `organisation_member`).
A failed check is still a `SecurityException` rendered by the existing
(out-of-scope) mapping.

## 5 · Data model and migrations

All new tables are in the **organisation schema** (the tenant schema, no explicit
qualifier). There is no global-schema change; `AuthenticationProfile`,
`IdentityProviderIndex` and `Organisation.enabled` already exist.

### 5.1 `organisation_role` (new, element collection on `Organisation`)

| Column | Type | Notes |
| --- | --- | --- |
| `organisation_id` | UUID | FK `fk_organisation_role` → `organisation.id`, no cascade |
| `role` | string | converted stable `Role` code, not null, not updatable |
| `holder_id` | UUID | identity or team UUID; not null, not updatable; no database FK (ADR-0066) |
| `holder_type` | string | converted `individual` / `team`; not null, not updatable |
| `created`, `updated` | timestamp (UTC) | from `CommonCollection` |

No primary key / surrogate `id`. Unique `uk_organisation_role` on
`(role, holder_type, holder_id)`. Index `idx_organisation_role_holder` on
`(holder_type, holder_id)` — the holder lookup. The unique key deliberately omits
`organisation_id` (the table is per organisation).

### 5.2 `user_profile` (new)

| Column | Type | Notes |
| --- | --- | --- |
| `id` | UUID, primary key | the identity UUID; assigned, not generated; no cross-schema FK |
| `enabled` | boolean, not null | authoritative membership |
| `created`, `updated` | timestamp (UTC) | |
| `record_version` | bigint, not null | from `KeyedEntity` optimistic locking |

### 5.3 `user_profile_setting` (new, element collection on `UserProfile`)

| Column | Type | Notes |
| --- | --- | --- |
| `user_profile_id` | UUID | join column; FK `fk_user_profile_setting` |
| `key` | string | converted `UserProfileSettingKey` code |
| `value` | text | nullable; absent means inherit |
| `created`, `updated` | timestamp (UTC) | |

Unique `(user_profile_id, key)`; no global uniqueness on `key`.

### 5.4 `OrganisationHydration`

Add `@SerialName("roles") ROLES` to `OrganisationHydration` so the existing
`dynamicScopeFind` entity graph can load the collection. `OrganisationService.get`
upgrades the read to `READ_FULL` for `ROLES` as well as `IDENTITY_PROVIDERS`
(§2.7). The generated `Organisation` serializer already includes the field;
follow the existing hydration/serialisation pattern for `settings` and
`identityProviders`, and if an uninitialised collection is a problem add a
lazy-aware serializer for `roles` (mirroring
`AuthenticationProfileOrganisationsSerializer`).

### 5.5 Migration rules

- Generated from the JPA model by the existing schema exporter (ADR-0067), for
  **both** variants: `./gradlew :control-room:control-room:sqlSchemaExport`
  produces `build/generated/schema/{h2,mariadb}/organisation`. Inspect both; the
  MariaDB variant is produced in H2 MariaDB-compatibility mode.
- Forward-only and additive (ADR-0058): three new tables and their constraints;
  no destructive change; an applied migration is never edited. The application
  version must move forward so a new generated migration is distinguishable from
  the deployed one.
- Applied to every organisation schema by the existing split; there is no global
  migration. The release pipeline owns copying the generated SQL into
  `src/main/resources/db/migration/organisation/`.
- The provisioning flow that populates `user_profile` is out of scope.

## 6 · API changes

**None.** No new resource, path, method, payload or error type; the OpenAPI
description and the generated client are unchanged in shape. HTTP rendering of a
`SecurityException` remains out of scope, and so is the error mapping of a
duplicate-role constraint violation (see §9).

The changed behaviour of existing endpoints is:

| Endpoint | Effective permission |
| --- | --- |
| `GET /api/organisation?hydrate=identityProviders` | `READ` + `READ_FULL` |
| `GET /api/organisation?hydrate=roles` | `READ` + `READ_FULL` |
| `GET /api/organisation?hydrate=settings` | `READ` |
| `GET /api/organisation/settings` | `READ` (was `READ_FULL`) |
| `GET /api/organisation/identityProviders` | `READ_FULL` (unchanged) |
| `GET /api/auth/profile`, `/profile/organisations` | `READ_FULL` (unchanged) |
| group C sign-in endpoints | unchanged; the internal requests carry the `ORG_*` roles through §10.1 |

`OrganisationService.updateEnabled`, `addOwner`, `removeOwner` and the
`UserProfileService` have no resource in this feature; they are internal service
operations exercised directly by tests and available to a later management,
profile or provisioning flow.

## 7 · Tests to implement

### 7.1 Conventions

CODING-STANDARDS §16: `@QuarkusTest` with `@RunOnVertxContext`/`UniAsserter` and
AssertJ; `@TestSecurity` always, plus `@TestSecurityRoles` (with the new `id`
where a person identity is needed); `@DisplayName("<method>/<state or condition>: <objective>")`
and `<authorised|unauthorised>` for access tests; Given/When/Then sections; an
injected fixed clock where a timestamp is asserted; RestAssured only where the
endpoint itself is under test. Repositories/services are tested at their layer;
the authoriser is unit-tested with mocked collaborators, and its DB facts are
integration-tested. No test is added for the known caller-entitlement gap.

### 7.2 New and rewritten test classes

| Class | Layer | Covers |
| --- | --- | --- |
| `PlatformAuthoriserTest` (new) | plain JUnit + Mockk, same package | vocabulary, the three matrices, closed world, null-id rules, outcomes, the system-user and standard-user conditions, the fact set, unsupported type, `getRoles` |
| `PermissionMatrixTest` (new) | plain JUnit | the two conditional footnotes compose only with both flags; the Steward rows are all six; the UserProfile matrix |
| `OrganisationRoleTest` (new) | plain JUnit | converters/serializers persist the `@SerialName` codes; the `@Serializable` JSON shape; grant-tuple equality; the unique key ordering |
| `PlatformAuthoriserIntegrationTest` (new) | `@QuarkusTest` + `WithDatabaseProfile` | role rows → `OWNER`; `UserProfile.enabled` → `AFFILIATED`; disabled profile → `NONE`; the disabled organisation for a user and a system user; tenant isolation; default-organisation role-table `PFM_*` (including a platform-schema target); team-held row; `PFM_*` row on a non-default organisation; `ORG_*` on a user identity is inert; `UserProfile` self/`STEWARD` precedence |
| `OrganisationServiceTest` (existing) | `@QuarkusTest` + `WithDatabaseProfile` | `state()` at `READ_FULL` (Steward/Owner pass, bare/MEMBER fail); `getSettings` at `READ`; `get` hydrate (providers and roles); create with providers under `CREATE` + `UPDATE`; no tenant escape |
| `OrganisationOwnerServiceTest` (new) | `@QuarkusTest` + `WithDatabaseProfile` | `addOwner`/`removeOwner` invariants, the version advance, the last-owner refusal, the duplicate constraint, the holder-membership rule, `updateEnabled` and `updated` |
| `AuthenticationProfileServiceTest` (new) | `@QuarkusTest` + `WithDatabaseProfile` | `get` at `READ_FULL`; self `create`; `updatePersonalInformation` writes only the four `NORMAL` fields |
| `UserProfileServiceTest` (new) | `@QuarkusTest` + `WithDatabaseProfile` | self `OWNER` read/update; administrator `STEWARD` read; `setEnabled` Steward-only; effective setting precedence; removal reverts; `leave` and the last-owner guard |
| `SecurityHelpersTest` / `SecurityHelpersIdentityProviderTest` (existing) | `@QuarkusTest` | the read paths still resolve; each privileged request carries its role |
| `PrivilegedRequestIntegrationTest` (new) | `@QuarkusTest` + `WithDatabaseProfile` | the sign-in reads under `ORG_ORGANISATION_OWNER`/`ORG_ORGANISATION_MEMBER`; a bare system user is denied; `state()` passes with the Steward/Owner rows; the same role grants nothing in another tenant |
| `SecurityHelpersProvisioningTest` (new) | `@QuarkusTest` + Mockk | `createOrganisation` mints `PFM_ORGANISATION_PROVISIONING`, checks `state()`, updates the schema, then creates; the caller-entitlement gap is not asserted |
| `OrganisationInitialiserTest` (existing) | `@QuarkusTest` + `WithDatabaseProfile` | the startup initialiser calls the provisioning entry point only when the state requires it |
| `OrganisationSerializationTest` (new) | plain JUnit | `roles` appears in the `Organisation` JSON when hydrated; the role codes are `organisation_owner` / `organisation_member` |
| `AuthorisationDocumentTest` (new) | plain JUnit | the class-file scan, the governing-scope resolution, the FULL-without-matrix-row failure, the unscoped non-permissible failure, `NONE`/public-projection exclusions |
| `AuthResourcesTest` (existing) | RestAssured | unchanged shape; the resource services are mocked |

### 7.3 Defect regressions (explicit)

- `PlatformAuthoriser.getAuthenticationProfileId()` reads `ID_ATTRIBUTE_ID`; it
  never reads a system attribute (there is none).
- `checkObjectDelete(id)` passes the supplied id; a delete with a null id is a
  caller defect, not a permission outcome.
- An unsupported requested type fails closed: the check fails and never returns
  `Unit`, and it never defaults to `STEWARD`.
- `getObjectRelationship` takes no holder identifier; a check is always the
  current identity (F29).
- An individual `ORG_ORGANISATION_OWNER` row resolves `OWNER`; add/remove
  advances the organisation's `updated` in one transaction; a duplicate is
  rejected by the unique constraint and does not advance it.
- The two conditions: a standard user's `SecurityIdentity.roles` is never read
  (an `ORG_*`/`PFM_*` value there is inert); the system user's passed roles
  resolve; a stored `PFM_*` row is honoured only in the default tenant.
- `Organisation.enabled = false` empties the `OWNER`/`AFFILIATED` rows without
  demoting the relationship, keeps the Steward row, and applies to the system
  user by its resolved relationship.
- `OrganisationService.state()` is a normal `READ_FULL` check satisfied by the
  Steward and Owner rows; a bare system user and an `AFFILIATED` are denied.
- A plain self `OWNER` on a `UserProfile` cannot change `enabled`; an
  organisation owner (`STEWARD`) can; when both apply, `STEWARD` applies.
- The claim sync writes only `name`, `familyName`, `givenName`, `email`; the
  end-to-end `getAndSyncAuthenticationProfile` path needs the OIDC `@IdToken` and
  is covered at the service boundary, with the login endpoint's shape covered by
  `AuthResourcesTest`.
- `OrganisationService.create` stores the organisation and its initial identity
  providers under `CREATE`/`UPDATE` with the Steward role.

### 7.4 Traceability — spec §11.1 (positive)

| Spec bullet | Test |
| --- | --- |
| Steward passes every granted check | `PlatformAuthoriserTest` `checkObjectPermission/steward: ...` (parameterised over the three matrices) |
| Owner passes `READ`/`READ_FULL`/`UPDATE`; self `OWNER` AuthenticationProfile `CREATE` | `PlatformAuthoriserTest` `.../owner:` and `.../self-owner-create:` |
| Affiliated passes `READ`, fails `READ_FULL` | `PlatformAuthoriserTest` `.../affiliated:` |
| Creation with a null id | `PlatformAuthoriserTest` `.../create-null-id:` |
| A permitted check changes no state | `PlatformAuthoriserTest` `.../permitted:` (no write on the mocked repositories) |
| Owner row resolves `OWNER`; add/remove advances `updated` | `PlatformAuthoriserIntegrationTest`, `OrganisationOwnerServiceTest` |
| Provisioning role → `STEWARD` and exactly the `STEWARD` row | `PlatformAuthoriserTest` `.../provisioning-steward:` |
| Default-organisation role-table `PFM_*` row, even for a platform-schema target; team row does not | `PlatformAuthoriserIntegrationTest` `.../default-organisation-row:` |
| Default-tenant role-table row only; no other tenant | `PlatformAuthoriserIntegrationTest` `.../tenant-scope:` |
| Profile `get` `READ_FULL`; partial personal update | `AuthenticationProfileServiceTest` |
| `getSettings()` at `READ` | `OrganisationServiceTest` |
| The system user reads the sign-in config (`OWNER`/`MEMBER`) and is denied what the role does not grant; `state()` is `READ_FULL` | `PrivilegedRequestIntegrationTest`, `PlatformAuthoriserTest` `.../system-user:` |
| The system mapping matches §10.1/§10.2 | `PlatformAuthoriserTest` `.../system-mapping:` (parameterised) |
| `createOrganisation` scope, schema, `state()` and the create with providers; caller-entitlement gap | `SecurityHelpersProvisioningTest`, `OrganisationServiceTest` |
| First sign-in creates the own profile and refreshes claims | `AuthenticationProfileServiceTest`, `AuthResourcesTest` login path |
| Self `OWNER` on `UserProfile` passes read/full/update/delete; owner `STEWARD` all six; plain self cannot change `enabled` | `PlatformAuthoriserTest` `.../userprofile:` and `UserProfileServiceTest` |
| Second owner, last-owner refusal, duplicate constraint, no `updated` advance | `OrganisationOwnerServiceTest` |
| `get` `READ_FULL` only with providers/roles; `state()` `READ_FULL` for Steward and Owner | `OrganisationServiceTest` |
| Disabled organisation: owner/affiliated denied, relationship kept, Steward keeps its row, system `state()` passes | `PlatformAuthoriserIntegrationTest`, `OrganisationServiceTest` |
| Annotations document scopes; documentor generates and validates | `AuthorisationDocumentTest` |

### 7.5 Traceability — spec §11.2 (negative)

| Spec bullet | Test |
| --- | --- |
| `NONE` principal denied everything | `PlatformAuthoriserTest` `.../none:` |
| Affiliated denied `READ_FULL` | `PlatformAuthoriserTest` `.../affiliated:` |
| Permission absent from the matrix denied | `PlatformAuthoriserTest` `.../closed-world:` |
| Non-create check with a null id fails | `PlatformAuthoriserTest` `.../null-id:` |
| Denial is a `SecurityException` | `PlatformAuthoriserTest` `.../denied:` |
| Team-held owner row does not resolve | `PlatformAuthoriserIntegrationTest` `.../team-row:` |
| `PFM_*` row on a non-default organisation confers nothing | `PlatformAuthoriserIntegrationTest` `.../non-default-platform-row:` |
| Bare system user resolves `NONE` and is denied all six; the provisioning role may exercise all six on the target tenant | `PlatformAuthoriserTest` `.../system-bare:` and `.../system-mapping:` |
| A passed role grants in its tenant only | `PlatformAuthoriserTest` `.../system-tenant:` |
| Caller-entitlement gap is not asserted | none (deliberate) |
| Default-organisation row not read in another tenant; the default organisation should not be disabled (F27); no delete operation (F28) | `PlatformAuthoriserIntegrationTest`, `OrganisationOwnerServiceTest` |
| Group A request does not read default rows (the default `PFM_AUTHENTICATION_PROFILE_ADMIN` row is not honoured there) | `PlatformAuthoriserIntegrationTest` `.../group-a:` |
| Self `OWNER` cannot create another identity's profile | `AuthenticationProfileServiceTest` |
| A plain self `OWNER` cannot change `UserProfile.enabled`; `STEWARD` can | `PlatformAuthoriserTest` `.../userprofile:` and `UserProfileServiceTest` |
| `AGENT` gets nothing; an `ORG_*` value on a user identity's `SecurityIdentity.roles` confers nothing | `PlatformAuthoriserTest` `.../agent:` and `.../org-role-inert:` |
| A system user with `ORG_ORGANISATION_MEMBER` is denied `READ_FULL`; with `ORG_ORGANISATION_OWNER` denied `CREATE`/`DELETE` | `PlatformAuthoriserTest` `.../system-mapping:` (parameterised) |
| A passed `ORG_ORGANISATION_OWNER` resolves `OWNER` and `ORG_ORGANISATION_MEMBER` resolves `AFFILIATED`, only through the system mapping | `PlatformAuthoriserTest`, `PrivilegedRequestIntegrationTest` |
| Disabled organisation: owner denied `READ`/`READ_FULL`/`UPDATE`/conditional `DELETE`, no demotion; a system user with `ORG_*` is emptied, with the provisioning role keeps the Steward row | `PlatformAuthoriserIntegrationTest` `.../disabled-organisation:` |
| Non-member grant refused; `PFM_*` row cannot be written | `OrganisationOwnerServiceTest` |
| Unscoped non-permissible entity and FULL-without-matrix reported; `NONE`/public projection not | `AuthorisationDocumentTest` |

### 7.6 Not tested here

Caching, provisioning flows, platform-role assignment, SCIM, audit, HTTP error
rendering (including a duplicate-role constraint violation), row-level
authorisation and the Team/Project matrices are out of scope; no tests are added
for them. Session-expiry behaviour is not mapped.

## 8 · Sequencing

Each phase is a hard hand-off: the build team completes it, runs its tests and
review, and only then does the next start. The phases land back to back; the gate
is the review, not a delay.

### Phase 1 — authoriser, role structure, data model and annotations

1. `data/Role.kt` (interfaces, `RoleHolderType`, `OrganisationRole`, converters,
   code mapping, `@Serializable`), `@Serializable` on `Role`,
   `Organisation.roles` and its scope; `UserProfile`, `UserProfileSetting`,
   `UserProfileSettingKey`; the `AutoKeyedEntity.id` and remaining entity
   annotations (§2.4).
2. Generate and inspect the migrations for H2 and MariaDB; regenerate after
   every model change.
3. The repository queries and native role/setting mutations (§2.5).
4. `PermissionMatrix.kt`, the rewritten `PlatformAuthoriser`
   (`getObjectRelationship`, the system/standard conditions, the three matrices,
   the disabled rule, `getRoles`, helpers) and the removal of
   `checkOrganisationAccess` and the standard-user `SecurityIdentity.roles` check.
5. `SecurityHelpers`: keep the `ORG_*` roles, correct the KDoc; `state()` stays a
   normal `READ_FULL` check.
6. Test support (`@TestSecurityRoles.id`, the fixed clock, the fixtures) and the
   Phase 1 tests.

**Stage gate:** the full control-room test suite passes; the review confirms the
system/standard conditions, the `getObjectRelationship` seam (no holder
identifier), the three matrices, the role structure, the `UserProfile` model and
the generated schema; the reviewer agrees no existing endpoint regressed. No
phase-2 work has started.

### Phase 2 — service checkpoints and new operations

1. `OrganisationService.getSettings()` at `READ`; `get(hydrate)` with the `roles`
   hydration and the `READ_FULL` upgrade; `OrganisationHydration.ROLES`.
2. `updateEnabled` (the named update, `updated`, no default-organisation guard)
   and the `addOwner`/`removeOwner` invariants.
3. The named `AuthenticationProfile.updatePersonalInformation` and its use.
4. `service/UserProfile.kt` (self and administrator read/update, `setEnabled`,
   the effective settings, `leave`) and its named queries.
5. The Phase 2 tests (service, persistence, RestAssured where the endpoint is
   the subject).

**Stage gate:** every in-scope object operation calls the authoriser before the
operation; the `SessionOperations` style holds; owner management, the
enable/disable update, the leave and the `UserProfile` service meet the spec's
rules; the suite passes.

### Phase 3 — documentation

1. The documentor (`command/AuthorisationDocument.kt`, the Gradle task, the docs
   copy) and its test; fix any annotation gap it surfaces (in the annotations, not
   in the validator).
2. The authorisation page (the three matrices, the system/standard relationship
   table, the system-identity mapping, the disabled and default-organisation
   consequences), the security page update and the nav entry.
3. Apply the spec §14 changes to `ARCHITECTURE-DECISIONS.md` (the next free
   numbers after ADR-0068, plus the ADR-0051 and ADR-0056 wording
   clarifications), `CODING-STANDARDS.md` and `API-AND-DATABASE.md`, exactly as
   listed. Do not edit them before this phase.

**Stage gate:** the documentor validation and the docs build pass without
warnings; the generated page matches the implemented matrices and mappings; the
plan lead agrees the feature is ready to close.

## 9 · Risks and uncertainties

- **Caller entitlement on `createOrganisation` (known gap).** The entry point does
  not verify the caller. It is out of scope and currently unreachable
  (`internal`; only the startup initialiser calls it). Do not add an endpoint
  that exposes it; when one is added, the check must run in the caller's own
  identity before the privileged request is minted. No test asserts the gap.
- **The system user is role-derived.** A privileged caller must pass the role its
  operations need; a bare identity is `NONE` and fails closed. The `ORG_*` roles
  are the mechanism (do not remove them). The mapping is per role; every current
  caller passes one. A future multi-role caller is a deliberate decision.
- **A standard user never reads `SecurityIdentity.roles`.** The current
  non-system authoriser path checks a `PFM_*` value there; that must be removed.
  A person's platform role is the default organisation's role table only (F8),
  so it is invisible in another tenant and in a group A request. The screen that
  hides the admin options outside the default organisation is presentation only.
- **UserProfile precedence.** When a caller is both an organisation owner and the
  self, `STEWARD` applies (all six, including `UPDATE_FULL`); there is no `OWNER`
  precedence. A plain self is `OWNER` and cannot enable/disable the profile but
  can leave. Do not reintroduce the earlier `OWNER` precedence.
- **The default organisation SHOULD NOT be disabled.** There is no physical
  lock: `updateEnabled` allows it. The consequences (platform roles only through
  other platform credentials; the default identity providers not shown) are
  documented. No organisation-delete operation exists.
- **Duplicate role grant.** The backend does not pre-check; the unique constraint
  rejects the duplicate and the database error surfaces. The HTTP error mapping
  (500 versus a domain 4xx) is out of scope; a raw constraint error could surface
  as a server error. Record it for the API layer.
- **Role collection exposure.** `OrganisationRole` is `@Serializable` and
  `Organisation.roles` is returned by the `roles` hydration; the row carries the
  holder identity UUID. That is intended (owner management, F13). The
  `/organisation/roles` endpoint is out of scope; a consumer must request the
  hydration.
- **No cache.** The fact resolution runs per check. The authoriser is the single
  seam, so a later cache can wrap it. The sign-in path's cache is a requirement
  for the later spec; do not pre-build it here.
- **Team deferral.** `TEAM` rows are stored but never resolved; the write path
  refuses them. Until the team model expands membership, a team-held grant does
  nothing. Do not guess membership. No `team_member` role is added.
- **`UserProfile` is unpopulated.** The `AFFILIATED` Organisation relationship, the
  `UserProfile` self `OWNER` case and the delegated admin cannot be exercised in
  a running system until the invitation/profile feature lands. Tests use
  fixtures; do not describe organisation access or self-service as working end to
  end.
- **The future user-profile admin role.** A delegated `ORG_USER_ADMIN` (mapping to
  `STEWARD` on `UserProfile`) is out of scope and is not added to the `Role`
  enum. The resolution has a single extension point; the plan implements only the
  organisation-owner `STEWARD`.
- **`UserProfile` self leave.** The `OWNER` `DELETE` removes the membership record;
  the plan removes the profile row and the caller's individual role rows and
  applies the last-owner invariant. If referential integrity later requires it,
  substitute a soft delete / membership removal while keeping the `DELETE`
  semantics. The full leave/provisioning flow is out of scope.
- **Documentor extraction.** `BINARY` retention forces a class-file scan; the JDK
  Class-File API is used to avoid a new dependency. The generated partial and the
  docs copy-back are build wiring, not hand-edited source. The validator may
  surface an annotation gap; the fix is the annotation, never weakening the
  validator.
- **Stale tests and names.** The existing suite runs as the system identity; the
  organisation Steward row already matches the spec, but the standard-user path,
  the `UserProfile` matrix, the new hydration and the `ORG_ORGANISATION_MEMBER`
  code (replacing `organisation_user`) must be reflected. Rewrite the stale
  expectations; do not preserve them as evidence.
- **Role code mapping.** The stored code is derived from the generated
  serialisation descriptor. A test asserts each `Role`'s persisted code; if the
  descriptor does not yield the `@SerialName` values in the build's Kotlin
  version, fall back to an explicit `code` property on the enum (still one
  mapping), never to the enum name.
- **Query portability.** The role and settings mutations are native SQL with the
  `{h-schema}` placeholder and dialect quoting, as the existing settings insert
  is. Verify both generated variants; test on H2 and review the MariaDB output.
- **`Organisation.enabled` write path.** The column stays `updatable = false`; the
  named update is the only writer. A future generic update must not bypass it.
- **Clock.** CODING-STANDARDS §16 asks for an injected clock; the codebase has
  none today. This feature adds a small producer and uses it for the new writes;
  tests that assert a timestamp use a fixed clock or assert that it advanced.
- **`getRoles()` is unused today.** It stays a presentation projection and is
  tested; it must never become an authorisation input.
- **Spec §14 wording.** The §14 platform-role record's sentence is applied as
  §10.1 defines it: a standard user's role comes from the role table only, and
  `SecurityIdentity.roles` is the system user's passed roles. The §10.1 table is
  the authority.

## 10 · Open questions

None. The spec settles every requirement in scope, and its delegated details
(the `UserProfile` fields and setting keys, the documentor placement) are decided
in §§2.3, 2.10 and 5. The interpretation notes — the strongest-relationship rule,
the two reads for the fact set, the internal `UserProfileService`, the leave
implementation and the §14 wording read through §10.1 — are recorded as risks,
not as spec gaps. If the plan lead considers any of them a requirement question,
it should be raised with the solution architect rather than resolved silently
here.
