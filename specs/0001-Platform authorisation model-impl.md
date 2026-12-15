# Implementation approach — Platform authorisation model

| Field | Value |
| --- | --- |
| Feature | `0001` — Platform authorisation model |
| Spec | `specs/0001-Platform authorisation model-spec.md` |
| Baseline | `c1b230eed2efc5a6a52729b96db7d2deaddeccda` |
| State | Architect review complete |
| Updated | 2026-12-14 |
| Author | Technical planner |

**Status log.** One row per status change; the last row is the current state. The
plan team's states are the same as the spec: `Draft`, `Ready for review`,
`Architect review complete` and `Approved`. `Approved` is the hand-off; the build
lead then sets `Not built`. The build states are `Phase N built`, `Phase N
approved` and `Complete`; a phase number replaces `N`, and each phase adds a
`Phase N built` and a `Phase N approved` row. The reason for a change is in the
git history, not here.

| Date/time | Status | Who |
| --- | --- | --- |
| 2026-12-14 17:48 | Draft | Technical planner |
| 2026-12-14 18:49 | Ready for review | Technical Business Analyst |
| 2026-12-14 20:23 | Architect review complete | Solution Architect |

This approach is written only from an **Approved** spec. The spec's last
status-log row is **Approved 2026-12-14 17:39** by Tim Hurman
<tim.hurman@hamoni.ai>; it is sealed. This plan adds no requirement and removes
none. Where the spec delegates a detail to the implementation plan, the choice is
recorded in §1's *decisions* list; where the spec is genuinely silent, the gap is
in §10.

The baseline is `c1b230eed2efc5a6a52729b96db7d2deaddeccda` (current HEAD). The
Control Room code is unchanged since 2026-12-09, so the current tree is the code
this plan describes. The feature is a **complete rewrite**, not a patch: the
pre-feature `PlatformAuthoriser` (with its private relationship resolver, stale
"getEffectivePermissions by SQL" class KDoc and `checkOrganisationAccess`
placeholder) is replaced. The rest of the Control Room is unchanged except for
the service checkpoints, the new internal operations and the annotations listed
in §2.

Caching, HTTP exception rendering, provisioning, platform-role assignment, SCIM,
the audit framework, the Team/Project matrices and the `/organisation/roles`
endpoint are out of scope (spec §2) and are not designed here. Feature 0002 is
held until this feature is built; §9 records only the seams this feature leaves,
never a design for 0002.

## 1 · Approach summary

Authorisation is one `PlatformAuthoriser`. A service calls
`checkObjectPermission(permission, type, id)`; the authoriser resolves the
caller's relationship to the object once, reads the permission from a
closed-world matrix, and returns permitted (`Uni<Unit>`) or a failed `Uni`
carrying `ai.hamoni.common.core.exception.SecurityException` (spec §4.3, F4).

`getObjectRelationship` is the single costly seam. It takes the requested type
and identifier only — never a caller-supplied holder or identity (F29) — and
returns `Uni<Relationship>`. It branches first on the identity kind: the internal
`IdType.SYSTEM` identity resolves through the System user condition column of
spec §10.1; a standard user resolves through the Standard user condition column
of spec §10.1 from **one repository relationship call per check** in the
request's tenant. The authoriser loads the caller's `UserProfile` and passes it
to the repository; the repository evaluates the conditions and returns only the
strongest relationship. It is not a schema probe and does not call
`OrganisationService.state` or the `INFORMATION_SCHEMA` check. The conditions
are applied **inside** the repository, so there is no post-resolution "disabled
organisation" or "disabled profile" adjustment: the relationship returned is
already the effective one (spec §4.9). A later cache wraps this method without
changing the checks (spec §6.1).

The role *structure* is the `RoleEntity` / `RoleHolderEntity` interface pair with
one `@Embeddable` holder shape, no polymorphism and no discriminator (spec §6.2,
F11). It is built for `Organisation` only (`organisation_role`); the `Team` and
`Project` collections are deferred. `UserProfile` is a new
`PermissibleEntity` in the organisation schema with its own matrix (spec
§10.2.3), an `enabled` flag and an empty settings-key hierarchy. `ORG_USER_ADMIN`
is added to the `Role` enum as the individual-holder grant that makes a holder
`STEWARD` on a `UserProfile`; it is an input grant, not a presentation value.

Services are moved to the permission axis each attribute needs (spec §6.2.4),
the attribute-scope annotations are applied from spec §10.3, and a build-time
documentor generates the attribute documentation from the class files and
validates it against the matrix (F25). The generated AsciiDoc is published in the
new top-level Security section's entity/attribute security subsection; the
technical writer owns the documentation restructure.

**Phases.** Three sequential phases, each closed by a stage gate (§8):

1. **Phase 1 — role structure, data model, annotations, migrations.** `Role` and
   `ORG_USER_ADMIN`, the role interfaces and `OrganisationRole`, `UserProfile`
   and its settings, `Organisation.roles`, the attribute annotations, the test
   fixtures, and the regenerated H2/MariaDB migrations at the advanced version.
   No service behaviour changes.
2. **Phase 2 — the authoriser and the service checkpoints.** `PermissionMatrix`,
   the rewritten `PlatformAuthoriser` (identity-kind branch, the per-entity
   condition queries, the helpers, `getRoles`), the service checkpoint changes,
   the named partial updates, owner management, the enable/disable update and the
   internal `UserProfileService` with its leave. This is the behaviour-changing
   phase.
3. **Phase 3 — the documentor and the documentation.** The build-time
   `AuthorisationDocument`, the Gradle task and its validation gate, the generated
   attribute tables, and the publication in the new Security section. Governing-
   document changes (spec §14) are **not** a build phase: the BA applies them at
   the end of planning with the user's approval.

**Decisions this plan makes where the spec delegates.** These are plan choices,
not new requirements:

- `UserProfile`'s settings key hierarchy is **empty**: no `locale`, language,
  country or timezone key is defined (spec §6.2, §13.1). `UserProfileSettingKey`
  is a sealed class with no concrete key and a hand-written converter/serialiser,
  mirroring `OrganisationSettingKey`; no row can exist until a key is added.
- `UserProfileSetting`'s collection table carries a `(user_profile_id, key)`
  unique constraint; `UserProfile.enabled` is `updatable = false` with a named
  update as its only writer, so a general merge cannot change it.
- `getRoles()` is a separate presentation projection, not the relationship call:
  it uses `Organisation.Repo.findPresentationRoles` and presents only the roles
  whose §10.1 conditions hold. A disabled organisation or a disabled caller
  profile yields the empty set; no Team/Project presentation role is returned;
  `ORG_USER_ADMIN` is never presented (Q1 resolved).
- The organisation count, schema existence and `ERROR` stay in
  `OrganisationService.state()`/`Organisation.Repo.getOrganisationState`; the
  relationship queries read the organisation row's `enabled`/existence only.
  `getOrganisationState` is not called by the authoriser; the provisioning
  `createOrganisation`/`state()` path is the one caller whose tenant may be
  `NOT_CREATED`.
- A system identity passing `ORG_USER_ADMIN` resolves `STEWARD` on a `UserProfile`
  from the passed role alone, in the minted tenant, with no organisation or
  profile condition; no current caller passes it and it is covered by tests only
  (Q5 resolved).
- The last-active-owner invariant uses the per-holder
  `isActiveIndividualOwner` predicate plus the organisation-wide active-owner
  count: removing or disabling an **active** owner is refused when it is the last
  active one. A disabled owner's row may be removed while an active owner remains.
  The organisation-wide count stays as the invariant's check (spec §4.9, F16).
- The self leave removes the caller's individual role rows as well as the
  membership and its setting rows; when a role row is removed it touches the
  organisation's `updated` in the same transaction (spec §6.2.2, F14).

## 2 · Backend changes

All code is in `control-room/control-room` unless stated. No `common` project
change: `@PermissionScope`, `AccessScope` and `@AttributeScope` exist in
`common/common-core/.../annotation/Security.kt` with `BINARY` retention and are
used unchanged. `Role` and the role interfaces stay in the Control Room
(common/AGENTS.md; spec §6.2.1); `common-core` cannot import the Control Room.

### 2.1 Files to add or change

| File | Change |
| --- | --- |
| `Security.kt` | Rewrite `PlatformAuthoriser`; update the `SecurityHelpers` KDoc; keep the tenant resolver, OIDC resolver, challenge and augmentor unchanged. |
| `PermissionMatrix.kt` | New. The closed-world matrix factory and lookup. |
| `PermissibleRepository.kt` | New. The top-level `internal` `Permission` and `Relationship` enums and the shared repository contract with `getRelationshipToUserProfile`; implemented by the three `Repo` interfaces. |
| `Constants.kt` | Add `@Serializable` to `Role`; add `ORG_USER_ADMIN` with serial code `organisation_user_admin`. |
| `data/Role.kt` | New. `RoleEntity`, `RoleHolderEntity`, `RoleHolderType`, `OrganisationRole`, `RoleConverter`, `RoleHolderTypeConverter`. |
| `data/UserProfile.kt` | New. `UserProfile`, `UserProfileSetting`, `UserProfileSettingKey`, its converter and serialiser, `UserProfileSerializer`, `UserProfile.Repo` implementing `PermissibleRepository`. |
| `data/Organisation.kt` | `Organisation` implements `RoleEntity<OrganisationRole>` and declares `roles`; add `OrganisationHydration.ROLES`; add the missing annotations; implement `getRelationshipToUserProfile`, `findEnabled` and `findPresentationRoles` on `Repo`; add the role mutations. |
| `data/Platform.kt` | `AuthenticationProfile.Repo` implements `getRelationshipToUserProfile` and the named partial update; verify the annotations against spec §10.3.6. |
| `data/Entity.kt` | Add `@AttributeScope(read = NORMAL, update = NONE)` to `AutoKeyedEntity.id` (spec §10.3.3). |
| `service/Organisation.kt` | The `get` hydrate upgrade, the `state()` failure mapping, `updateEnabled`, `addOwner`, `removeOwner`. |
| `service/Platform.kt` | `AuthenticationProfileService.updatePersonalInformation` uses the named partial update. |
| `service/UserProfile.kt` | New. The internal `UserProfileService` (`get`, `setEnabled`, `leave`); no resource. |
| `command/AuthorisationDocument.kt` | New. The build-time documentor and its validation. |
| `build.gradle.kts` (project) | The `authorisationDocumentation` `JavaExec` task and its `check` wiring. |
| `build.gradle.kts` (root) | Advance the application version for the generated migration (ADR-0067). |
| `src/test/...` | Test-support extensions, fixtures and the tests of §7. |

### 2.2 `PlatformAuthoriser` — call flow

`Security.kt` keeps the six top-level `inline` helpers. `Permission` and
`Relationship` are top-level `internal` enums in `PermissibleRepository.kt`: the
repository contract returns `Relationship`, and `PermissionMatrix` uses both, so
neither is nested in the authoriser and there is no authoriser→matrix→authoriser
cycle. The class body is rewritten:

```kotlin
@Authenticated
@ApplicationScoped
class PlatformAuthoriser @Inject internal constructor(
    private val securityIdentity: SecurityIdentity,
    @param:PersistenceUnitExtension private val tenantResolver: TenantResolver,
    private val configurationService: ConfigurationService,
    private val organisationRepository: Organisation.Repo,
    private val userProfileRepository: UserProfile.Repo,
    private val authenticationProfileRepository: AuthenticationProfile.Repo,
) {
    private val matrix = PermissionMatrix.create(
        configurationService.isMultiOrganisation &&
            configurationService.isMultiOrganisationSelfProvisioning,
    )

    fun checkObjectPermission(
        permission: Permission,
        clazz: KClass<out PermissibleEntity>,
        id: UUID?,
    ): Uni<Unit>

    internal fun getObjectRelationship(
        clazz: KClass<out PermissibleEntity>,
        id: UUID?,
    ): Uni<Relationship>

    fun getAuthenticationProfileId(): UUID?
    fun getRoles(): Uni<Set<Role>>
}
```

`checkObjectPermission` is the only outcome path:

1. Guard the identity: anonymous, or no `IdType` attribute, fails with
   `NotAuthorisedException` (spec §8.2, ADR-0047).
2. A null identifier is legal only for `CREATE`; any other null identifier is a
   caller defect (`IllegalArgumentException`).
3. Call `getObjectRelationship(clazz, id)` **once**.
4. Look the relationship up in `matrix.permissions(clazz, relationship)`. An
   unknown type is a programming defect (`ServiceException`); an absent permission
   is a permission decision (`SecurityException`), which is closed-world (F3).
5. A permitted check returns `Uni.createFrom().item(Unit)` and changes no state.

`getObjectRelationship` is `internal` so the later cache can wrap it and the
tests can drive it; it is not a public API. It dispatches:

```kotlin
if (isCurrentUserSystem()) systemRelationship(clazz, id)
else standardRelationship(clazz, id)
```

`isCurrentUserSystem()` is unchanged:
`ID_ATTRIBUTE_ID_TYPE == IdType.SYSTEM && ID_ATTRIBUTE_ON_BEHALF_OF is Principal`.
An `AGENT` identity is not the system user; it follows the standard path and,
with no identifier, profile or role row, resolves `NONE` (spec §11.2 #17).

The **system** branch reads the System user condition column of spec §10.1 for
the requested type, keyed by the passed roles. It never reads the role table or
the user profile; a role not named in that column (including
`PFM_PLATFORM_ADMIN`) is `NONE`. The tenant guard is applied to a non-null
`Organisation` id (a different tenant is `NONE`). This branch **never** calls
`getOrganisationState`; the callers and their reads are:

- `PFM_ORGANISATION_PROVISIONING` (`createOrganisation` and its `state()`
  precondition): `STEWARD` from the passed role; no organisation read.
- `ORG_ORGANISATION_OWNER` / `ORG_ORGANISATION_MEMBER` (the sign-in reads):
  the mapped relationship only when `Organisation.Repo.findEnabled(tenantId)`
  returns `true`. That is a direct
  `SELECT o.enabled FROM Organisation o WHERE o.id = :id`; a missing row or a
  disabled row is not enabled, so the mapped relationship is `NONE` (spec
  §11.1). No count and no schema probe.
- `PFM_AUTHENTICATION_PROFILE_ADMIN`: `STEWARD` from the passed role; no
  organisation read.
- `ORG_USER_ADMIN`: `STEWARD` from the passed role; no organisation read (Q5
  resolved).
- A bare identity, or any other role: `NONE`, with no read.

The schema-aware `getOrganisationState` is used only by
`OrganisationService.state()`; the provisioning `createOrganisation` is the one
caller whose tenant may be `NOT_CREATED`. System checks against an existing
organisation use the direct `findEnabled` read.

The **standard** branch makes the `PlatformAuthoriser` — the service layer — load
the caller's `UserProfile` once for the request tenant and pass it to the
requested repository. The repository is the only place the §10.1 conditions are
evaluated; it returns only the relationship.

```kotlin
internal interface PermissibleRepository {
    fun getRelationshipToUserProfile(
        id: UUID?,
        tenantId: UUID,
        callerId: UUID?,
        userProfile: UserProfile?,
        groupA: Boolean,
        defaultOrganisationId: UUID,
    ): Uni<Relationship>
}
```

- `id` is the requested object identifier; it is null only for a creation check
  (spec §4.4).
- `tenantId` is the current organisation UUID, used for the
  default-organisation condition. A group A request has no organisation UUID;
  the authoriser passes the configured default organisation id as a non-null
  placeholder and `groupA = true`, and the implementations ignore `tenantId` on
  that path.
- `callerId` is the caller's identity UUID from `getAuthenticationProfileId()`;
  it is null for a system identity or an agent without an identifier.
- `userProfile` is the caller's `UserProfile` in the request tenant, loaded by
  the authoriser once with `UserProfile.Repo.findById(callerId)`; an empty
  result is mapped to `null`. It is `null` in a group A request and when the
  caller has no profile row. The repository never re-queries the caller's
  profile.
- `groupA` is true when the request tenant is `PLATFORM_SCHEMA`. It selects the
  group-A self path and suppresses every organisation, role and profile read.
  It distinguishes a group A request from a non-group-A request that has no
  caller identity or profile.
- `defaultOrganisationId` is the configured default organisation; the
  `Organisation` and `AuthenticationProfile` implementations need it for the
  platform-role condition. The `UserProfile` implementation ignores it.

The three nested repositories implement the contract:

```kotlin
// inside Organisation
internal interface Repo :
    RecordRepository.Reactive.CustomId<Organisation, UUID>, PermissibleRepository

// inside AuthenticationProfile
internal interface Repo :
    RecordRepository.Reactive.CustomId<AuthenticationProfile, UUID>, PermissibleRepository

// inside UserProfile
internal interface Repo :
    RecordRepository.Reactive.CustomId<UserProfile, UUID>, PermissibleRepository
```

The shared interface is clean: the repositories already use `session`-based
default methods, so each `Repo` provides its implementation as a default method,
and the only cross-cutting inputs are the caller identity, the caller's profile
and the configured default organisation.

`getObjectRelationship` dispatches by the requested type:

```kotlin
val tenant = tenantResolver.resolveTenantId()
val groupA = tenant == PLATFORM_SCHEMA
val tenantId =
    if (groupA) configurationService.defaultOrganisationId
    else UUID.fromString(tenant)
val callerId = getAuthenticationProfileId()
val userProfile =
    if (groupA || callerId == null) Uni.createFrom().nullItem()
    else userProfileRepository.findById(callerId)

userProfile.onItem().transformToUni { profile ->
    when (clazz) {
        Organisation::class ->
            organisationRepository.getRelationshipToUserProfile(
                id, tenantId, callerId, profile, groupA,
                configurationService.defaultOrganisationId,
            )
        AuthenticationProfile::class ->
            authenticationProfileRepository.getRelationshipToUserProfile(
                id, tenantId, callerId, profile, groupA,
                configurationService.defaultOrganisationId,
            )
        UserProfile::class ->
            userProfileRepository.getRelationshipToUserProfile(
                id, tenantId, callerId, profile, groupA,
                configurationService.defaultOrganisationId,
            )
        else -> Uni.createFrom().failure(ServiceException(...))
    }
}
```

- A group A request passes `groupA = true` and `profile = null`; `tenantId` is
  the default-organisation placeholder and is ignored. The `Organisation` and
  `UserProfile` implementations return `NONE` without a query (there is no
  organisation tenant); the `AuthenticationProfile` implementation evaluates
  only the self condition with `callerId` and
  `AuthenticationProfile.Repo.findEnabled(id)`, and does not read a `UserProfile`
  (spec §4.9). **In this group-A self path only**, an absent target row is the
  not-yet-created first sign-in and resolves `OWNER`; a present-but-disabled
  target resolves `NONE`.
- A non-group-A request with no caller id or profile (`groupA = false`) resolves
  `NONE`. The `AuthenticationProfile` standard path requires the target row and
  its `enabled` state; an absent target is `NONE`, not `OWNER`.
- The repositories return the strongest relationship in the §10.1 row order; the
  condition evaluation lives in the repository implementation, against spec
  §10.1, not in the authoriser and not in a second condition table.
- The disabled self AP outcome is specified in §2.2 and §2.9 and tested in §7:
  the sign-in sync (`getAndSyncAuthenticationProfile` →
  `AuthenticationProfileService.get`) fails with `SecurityException`, not
  `ServiceException`. The service checkpoints do not wrap the authoriser's
  `SecurityException`; the `state()` failure-mapping fix is the same rule.

No caller-supplied holder identifier is accepted anywhere (F29). No identity-
kind permission table exists; the only identity-kind branch is
`isCurrentUserSystem()`.

The helper family is kept: `checkObjectCreate(id = null)`, `checkObjectCreate(obj)`,
`checkObjectRead(id|obj)`, `checkObjectReadFull(id|obj)`,
`checkObjectUpdate(id|obj)`, `checkObjectUpdateFull(id|obj)`,
`checkObjectDelete(id|obj)`, with the object overloads throwing
`IllegalArgumentException` when the id is missing. No helper passes `null`
except `checkObjectCreate(id = null)`.

Removed or not added: `checkOrganisationAccess()` (there is no separate
admission method, F6); the stale class KDoc; any `SecurityIdentity.roles` read
for a standard user; a `RoleResolver`/`EntityRoleStore`; a per-row check; the
per-check `getOrganisationState`/`INFORMATION_SCHEMA` probe; the
`OrganisationConditionFacts` fact bag, `findOrganisationConditionFacts`, the
`organisationCount`/`exists`/`active` flags, `isActive`,
`findEnabledByIdentity` and `findRolesByHolder`; an `/organisation/roles`
endpoint; a team model; a provisioning flow; a cache.

### 2.3 The repository relationship functions and supporting reads

Declare queries on the owning entity and execute them from the repository
(CODING-STANDARDS §10). Use JPA `@NamedQuery` rather than the
`jakarta.data.repository.Query` annotation where a custom type is bound or
returned: the Quarkus/Hibernate data processor does not register converted
types for Jakarta Data queries (the existing note in `Organisation.Repo`).

The function signature is the `PermissibleRepository` contract of §2.2. Each
implementation evaluates the §10.1 conditions against the object and the caller
and returns the strongest relationship; it returns no fact bag, projection, role
codes, count or enabled flag.

| Repository | Implementation | Binds | Returns |
| --- | --- | --- | --- |
| `Organisation.Repo` | one named `SELECT CASE ... FROM Organisation o WHERE o.id = :id` with the caller's role subqueries and `o.enabled`; `groupA == true` or `userProfile == null` returns `NONE` before the query | `id` (the tenant), `callerId`, `groupA`, `defaultOrganisationId`, `holderType` (`INDIVIDUAL`), the `Role` codes, `profileEnabled` | `Uni<Relationship>` |
| `AuthenticationProfile.Repo` | `groupA == true`: the self target read `findEnabled(id)`; otherwise one named `SELECT CASE ... FROM Organisation o` with the caller's default-organisation role subquery (comparing `tenantId` with `defaultOrganisationId`), the `o.enabled` peer condition and the target subqueries; the standard self requires the target row and its `enabled` | `id`, `tenantId`, `callerId`, `groupA`, `defaultOrganisationId`, `holderType`, the `Role` codes, `profileEnabled` | `Uni<Relationship>` |
| `UserProfile.Repo` | one named `SELECT CASE ... FROM Organisation o WHERE o.enabled = TRUE` with the caller's owner/`ORG_USER_ADMIN` role subquery; no target read; `groupA == true` or `userProfile == null` returns `NONE` before the query | `tenantId`, `callerId`, `groupA`, `holderType`, the `Role` codes, `profileEnabled` | `Uni<Relationship>` |

Target read (the `AuthenticationProfile` group-A self only):

| Repository function | Binds | Returns | Query |
| --- | --- | --- | --- |
| `AuthenticationProfile.Repo.findEnabled` | target id | `Boolean?` | `SELECT p.enabled FROM AuthenticationProfile p WHERE p.id = :id`; execute with `singleResultOrNull`, so an absent row is `null` and a disabled row is `false` |

The queries read the organisation row's `enabled`/existence as part of the
condition; they do not count rows, probe the schema or evaluate `ERROR`. The
`AuthenticationProfile` self read in a group A request is the only target read
outside the relationship query; it handles the absent first-sign-in target. The
condition evaluation and the strongest-relationship order live in the repository
implementations, against spec §10.1; this table does not restate the conditions.

The caller's profile is passed (`profileEnabled = userProfile?.enabled == true`);
the repositories never query it. The `UserProfile` implementation does not read
the target's `enabled`. The `AuthenticationProfile` implementation reads the
target `AuthenticationProfile.enabled` for the standard self and the target
`UserProfile.enabled` for the peer; the group-A self uses `findEnabled`.

System organisation read (the passed `ORG_*` roles only; no count, no schema
probe):

| Repository function | Binds | Returns | Query |
| --- | --- | --- | --- |
| `Organisation.Repo.findEnabled` | organisation id | `Boolean?` | `SELECT o.enabled FROM Organisation o WHERE o.id = :id`; a missing row is `null`, a disabled row is `false` |

Presentation role query (for `getRoles()` only):

| Repository function | Binds | Returns | Query |
| --- | --- | --- | --- |
| `Organisation.Repo.findPresentationRoles` | `callerId`, `holderType` | `Set<Role>` | `SELECT DISTINCT r.role FROM Organisation o LEFT JOIN o.roles r ON r.holderType = :holderType AND r.holderId = :callerId WHERE o.enabled = TRUE`; the query can return one `null` role row when the caller has no rows, so filter nulls in the mapping (`mapNotNull`) before returning the set; the authoriser then filters to the presentation roles and adds `organisation_member` from the passed profile |

Schema-aware state (not called by the authoriser):

| Repository function | Binds | Returns | Query |
| --- | --- | --- | --- |
| `Organisation.Repo.getOrganisationState` (existing) | current tenant UUID | `OrganisationState` | `checkOrganisationSchemaExists` then `getExistingOrganisationState`; used only by `OrganisationService.state()`; the provisioning `createOrganisation` is the one caller whose tenant may be `NOT_CREATED` |

The authoriser does not call `getOrganisationState`. The organisation count,
schema existence and `ERROR` stay in `state()`; the relationship and system
reads use the organisation row's `enabled`/existence only. An `ERROR`
organisation (more than one row) is detected only by
`OrganisationService.state()`; a group B/C authorisation reads the matching row
and does not detect the duplicate. That is unchanged from the baseline and
outside spec §10.1; it is recorded, not inferred.

Owner-management and invariant queries (write paths; the owner counts are the
invariant, not the organisation-state read):

| Repository function | Binds | Returns | HQL |
| --- | --- | --- | --- |
| `Organisation.Repo.countIndividualOwners` | `organisationId`, `holderType`, `role` | `Long` | `SELECT COUNT(r) FROM Organisation o JOIN o.roles r WHERE o.id = :organisationId AND r.holderType = :holderType AND r.role = :role` |
| `Organisation.Repo.countActiveIndividualOwners` | `organisationId`, `holderType`, `role` | `Long` | `SELECT COUNT(r) FROM Organisation o JOIN o.roles r WHERE o.id = :organisationId AND r.holderType = :holderType AND r.role = :role AND EXISTS (SELECT u.id FROM UserProfile u WHERE u.id = r.holderId AND u.enabled = TRUE)` |
| `Organisation.Repo.isActiveIndividualOwner` | `organisationId`, `holderId`, `holderType`, `role` | `Boolean` | `SELECT CASE WHEN COUNT(r) > 0 THEN TRUE ELSE FALSE END FROM Organisation o JOIN o.roles r WHERE o.id = :organisationId AND r.holderType = :holderType AND r.holderId = :holderId AND r.role = :role AND EXISTS (SELECT u.id FROM UserProfile u WHERE u.id = r.holderId AND u.enabled = TRUE)` |
| `Organisation.Repo.updateEnabled` | `id`, `enabled`, `updated` | `Int` | `UPDATE Organisation o SET o.enabled = :enabled, o.updated = :updated, o.version = o.version + 1 WHERE o.id = :id` |
| `Organisation.Repo.touch` | `id`, `updated` | `Int` | `UPDATE Organisation o SET o.updated = :updated, o.version = o.version + 1 WHERE o.id = :id` |
| `Organisation.Repo.lockById` | `id` | `Organisation?` | `session.find(Organisation::class.java, id, LockMode.PESSIMISTIC_WRITE)`; if the reactive API differs, the fallback is a native `SELECT ... FOR UPDATE` selection query built once with `registerQueries` |

`UserProfile`:

| Repository function | Binds | Returns | HQL |
| --- | --- | --- | --- |
| `UserProfile.Repo.existsByIdentity` | identity UUID | `Boolean` | `SELECT COUNT(u) FROM UserProfile u WHERE u.id = :id` (`> 0`) |
| `UserProfile.Repo.updateEnabled` | `id`, `enabled`, `updated` | `Int` | `UPDATE UserProfile u SET u.enabled = :enabled, u.updated = :updated WHERE u.id = :id` |

`AuthenticationProfile`:

| Repository function | Binds | Returns | HQL |
| --- | --- | --- | --- |
| `AuthenticationProfile.Repo.updatePersonalInformation` | `id`, `name`, `familyName`, `givenName`, `email`, `updated` | `Int` | `UPDATE AuthenticationProfile p SET p.name = :name, p.familyName = :familyName, p.givenName = :givenName, p.email = :email, p.updated = :updated WHERE p.id = :id` |

Native mutations, built once at startup in `Organisation.Repo.registerQueries`
alongside `insertSettingSql`, with the `{h-schema}` placeholder and dialect
quoting (the existing pattern):

| Mutation | Shape |
| --- | --- |
| `insertOrganisationRoleSql` | insert `(organisation_id, role, holder_id, holder_type, created, updated)` into `organisation_role` |
| `deleteOrganisationRoleSql` | delete by `(organisation_id, role, holder_type, holder_id)` |
| `deleteOrganisationRolesByHolderSql` | delete by `(organisation_id, holder_type, holder_id)`, for the leave |
| `deleteUserProfileSettingSql` | delete `user_profile_setting` by `user_profile_id`, before the profile |
| `deleteUserProfileSql` | delete `user_profile` by `id` |

The role table has no entity, so the role writes are native mutations, the same
pattern the settings rows use. The `{h-schema}` placeholder resolves to the
current tenant schema; the SQL is prepared once and binds only values.

### 2.4 `PermissionMatrix`

`PermissionMatrix` is a plain class with a factory, so the CDI authoriser and the
non-CDI documentor share one definition:

```kotlin
class PermissionMatrix private constructor(
    private val matrices: Map<KClass<out PermissibleEntity>, Map<Relationship, Set<Permission>>>,
) {
    fun permissions(
        clazz: KClass<out PermissibleEntity>,
        relationship: Relationship,
    ): Set<Permission>?

    fun hasFullRead(clazz: KClass<out PermissibleEntity>): Boolean
    fun hasFullUpdate(clazz: KClass<out PermissibleEntity>): Boolean

    companion object {
        fun create(conditionalGrantsEnabled: Boolean): PermissionMatrix
    }
}
```

`create` returns the three implemented matrices of spec §10.2.1–§10.2.3 exactly,
closed-world, with every relationship key present (an empty set where the matrix
grants nothing). The two conditional footnotes are composed **once**, in
`create`, from the boolean; the authoriser passes
`configurationService.isMultiOrganisation && configurationService.isMultiOrganisationSelfProvisioning`,
so a flag change takes effect on the next start, not mid-request (spec §4.9). The
Team block of spec §10.2.4 is design evidence only and is **not** added. The
documentor calls `create(true)` because the two flags do not affect `READ_FULL`
or `UPDATE_FULL`.

### 2.5 `getRoles()` — presentation only

`getRoles()` is the presentation projection of the "Effective role from
`getRoles`" column of spec §10.1. It is a separate call: it loads the caller's
`UserProfile` (as in §2.2) and calls
`Organisation.Repo.findPresentationRoles(callerId)` once; it never calls
`getRelationshipToUserProfile` and never evaluates the relationship.

- The system identity returns the empty set.
- A group A request returns the empty set.
- The query returns the caller's stored role codes only while the organisation
  row is enabled; a disabled organisation yields no rows, so the set is empty.
- A disabled or absent caller profile yields the empty set.
- From the returned codes, present `organisation_owner` for
  `ORG_ORGANISATION_OWNER` and `organisation_member` for the enabled profile;
  ignore `PFM_*`, `ORG_USER_ADMIN` and the out-of-scope Team/Project codes.
- `ORG_USER_ADMIN` is an input grant and is **not** returned (Q1 resolved).
- The projection is additive: a person who is both an owner and an enabled
  member receives both presentation roles.

### 2.6 Role structure

New file `data/Role.kt` (package `ai.hamoni.control_room.data`):

```kotlin
interface RoleEntity<T : RoleHolderEntity> { var roles: MutableSet<T> }

interface RoleHolderEntity {
    var role: Role
    var holderId: UUID
    var holderType: RoleHolderType
}

@Serializable
enum class RoleHolderType {
    @SerialName("individual") INDIVIDUAL,
    @SerialName("team") TEAM,
}
```

`OrganisationRole` is the `@Embeddable` implementing `RoleHolderEntity`,
extending `CommonCollection`, `@Serializable`, and named by
`@PermissionScope(Organisation::class)` so the documentor generates the spec
§10.3.5 table:

```kotlin
@Embeddable
@Serializable
@PermissionScope(Organisation::class)
class OrganisationRole(
    @field:Column(name = "role", nullable = false, updatable = false)
    @field:Convert(converter = RoleConverter::class)
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NONE)
    override var role: Role,

    @field:Column(name = "holder_id", nullable = false, updatable = false)
    @Serializable(with = UUIDSerializer::class)
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NONE)
    override var holderId: UUID,

    @field:Column(name = "holder_type", nullable = false, updatable = false)
    @field:Convert(converter = RoleHolderTypeConverter::class)
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NONE)
    override var holderType: RoleHolderType,
) : CommonCollection(), RoleHolderEntity
```

- `equals`/`hashCode` use the full grant tuple `(role, holderId, holderType)` —
  the documented exception to "equality uses the technical identifier"
  (CODING-STANDARDS §9, §14). No `isSameRoleAs` unless a need appears.
- `RoleConverter` and `RoleHolderTypeConverter` map the stored **code** (the
  enum's `@SerialName` value) to the enum, using the serialisation descriptor so
  the stored value cannot drift. `Role` is `@Serializable`, so its generated enum
  serializer is the single interface serialiser; `RoleConverter` is the single
  persistence converter. The identity's `SecurityIdentity.roles` values remain the
  enum **names** and are matched by `Role.name` — no second code map is added.

`Constants.kt`: add `@Serializable` to `Role` and add `ORG_USER_ADMIN` with
`@SerialName("organisation_user_admin")`; the existing codes are unchanged.

`Organisation` implements `RoleEntity<OrganisationRole>` and declares:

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

No surrogate `id`; the unique key is the grant tuple (spec §6.2.2). The foreign
key does not cascade. No organisation-delete operation exists (F28); a later one
must remove the rows or add `ON DELETE CASCADE`. `Organisation.roles` is
`FULL` read and `NORMAL` update; a `roles` hydration upgrades the read (§2.8).
The collection is returned by hydration; do not hide the rows and do not add an
endpoint.

### 2.7 `UserProfile`

New file `data/UserProfile.kt`:

```kotlin
@Entity
@KeepGeneratedSerializer
@Serializable(with = UserProfileSerializer::class)
@Table(name = "user_profile", comment = "Organisation user profile")
class UserProfile(
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.FULL)
    @Column(name = "enabled", nullable = false, updatable = false, comment = "Enabled status")
    var enabled: Boolean,
) : KeyedEntity(),
    PermissibleEntity,
    SettingsEntity<UserProfileSetting> {

    @ElementCollection
    @CollectionTable(
        name = "user_profile_setting",
        joinColumns = [JoinColumn(name = "user_profile_id")],
        foreignKey = ForeignKey(name = "fk_user_profile_setting"),
        uniqueConstraints = [UniqueConstraint(
            name = "uk_user_profile_setting",
            columnNames = ["user_profile_id", "key"],
        )],
    )
    override var settings: MutableSet<UserProfileSetting> = mutableSetOf()

    internal interface Repo : RecordRepository.Reactive.CustomId<UserProfile, UUID> { /* §2.3 */ }
}
```

- The `id` is the identity UUID; there is no name, email or organisation id (they
  stay on the platform profile and in the schema; no cross-schema foreign key,
  ADR-0066). `KeyedEntity` supplies `id` (`NORMAL`/`NONE`), `created`/`updated`
  (`FULL`/`NONE`) and `version` (`NONE`/`NONE`), matching the inherited scopes
  stated in spec §10.3.1.
- `equals`/`hashCode` use the technical identifier `id` (CODING-STANDARDS §9).
- `UserProfileSerializer` filters `id`, `created` and `updated` on output, like
  the other entities.
- `UserProfile` governs itself; no `@PermissionScope` is needed.

`UserProfileSetting` is an `@Embeddable`, `@Serializable`, extends
`CommonCollection`, and implements
`SettingsHolderEntity<UserProfileSettingKey<out Any>>` with a converted `key`
column and a nullable `value` (`TEXT`). `UserProfileSettingKey` mirrors
`OrganisationSettingKey`'s shape — an abstract `code`/`default`, `encode`/`decode`,
a `fromCode`, a JPA converter and a serialiser — but has **no concrete key**
(§1). `fromCode` rejects every code; the converter and serialiser have no rows to
map. Do not add a locale, language, country or timezone key and do not define a
person-versus-organisation precedence.

Provisioning of `UserProfile` rows is out of scope and has no system-identity
mapping (spec §6.2, §12). The table, repository and resolution are built; the
tests use fixtures. Do not describe `AFFILIATED`, the self case or the delegated
admin as working end to end.

### 2.8 Service checkpoints and the write paths

All services keep the `SessionOperations` style: `withStatelessSession` for reads,
`withStatelessTransaction` for writes, never `@Transactional`
(CODING-STANDARDS §10, ADR-0047). The authoriser is called inside the service's
session and opens nothing of its own.

| Service / method | Check | Change |
| --- | --- | --- |
| `OrganisationService.create` | `CREATE` on `Organisation` | Snapshot, clear and restore `roles` alongside `settings` and `identityProviders`; insert any supplied role rows through `insertOrganisationRoleSql` with the injected clock. The providers go through `addIdentityProvider` (`UPDATE`), which the provisioning Steward holds. Add a test. |
| `OrganisationService.state()` | `READ_FULL` | Keep (F21). **Fix**: map only non-`SecurityException` failures to `ServiceException`; do not wrap the authoriser's failure. This is what preserves the `SecurityException` type, including for the banned-profile sign-in failure (A5). The authoriser's check uses the repository relationship (or `findEnabled` for a system `ORG_*` role); the service's own schema-aware `getOrganisationState` returns the state, so the provisioning path still sees `NOT_CREATED`. |
| `OrganisationService.getSettings()` | `READ_FULL` | None — already `READ_FULL` at baseline (spec §6.2.4). |
| `OrganisationService.getSetting` / `getSettings(keys)` | `READ` | None (already). |
| `OrganisationService.get(hydrate)` | `checkObjectRead` always; **additionally** `checkObjectReadFull` when the hydrate set contains `identityProviders` or `roles` | Follow spec §6.2.4 exactly: the normal read is always checked; the full read is added only on a hydrating get, so the extra relationship call happens only there. Add `OrganisationHydration.ROLES` after `IDENTITY_PROVIDERS` (append, because the ordinal drives the entity graph), with `@SerialName("roles")` and `"roles"` in the `@Schema` enumeration. |
| `OrganisationService.getIdentityProviders` / `getIdentityProvider` | `READ_FULL` | None (already). |
| `OrganisationService.addIdentityProvider` | `UPDATE` | None (already). |
| `OrganisationService.updateEnabled(enabled)` | `UPDATE_FULL` | New (§2.8.1). |
| `OrganisationService.addOwner` / `removeOwner` | `UPDATE` | New (§2.8.2). |
| `AuthenticationProfileService.get` | `READ_FULL` | None (already). |
| `AuthenticationProfileService.create` | `CREATE` (self, pre-assigned id) | None. |
| `AuthenticationProfileService.updatePersonalInformation` | `UPDATE` | Change to the named partial update (§2.8.3). |
| `UserProfileService.get` | `READ_FULL` on the target | New (§2.8.4). |
| `UserProfileService.setEnabled` | `UPDATE_FULL` on the target | New (§2.8.4). |
| `UserProfileService.remove` | `DELETE` on the target (the administrator path) | New (§2.8.4). |
| `UserProfileService.leave` | `DELETE` on the caller's own profile | New (§2.8.4). |

A list is gated once; no service performs a per-row check (spec §4.7). `state()`
and `getSettings()` are normal `READ_FULL` checks satisfied by the Steward and
Owner rows (spec §10.2.1).

`OrganisationService.create` follows the existing settings/provider pattern:
snapshot `settings`, `identityProviders` and `roles`, clear all three collections
before the organisation insert, insert the organisation, then insert any supplied
role rows through `insertOrganisationRoleSql` with `Instant.now(clock)`, and
restore the collections before returning. Provisioning supplies an empty role set
in this feature (owner invites are 0002); the clear/restore prevents a supplied
collection being treated as rows that already exist.

#### 2.8.1 `updateEnabled`

1. `checkObjectUpdateFull<Organisation>(tenantUuid)`.
2. One `withStatelessTransaction` executes `Organisation.updateEnabled`, which
   sets `enabled` and `updated` (and increments the version) in the same
   transaction — the organisation timestamp is the cache key (spec §4.9,
   ADR-0054). Keep `Organisation.enabled` non-updatable; this named update is the
   only writer. If the update reports 0 rows, the organisation row does not
   exist; fail with `EntityNotFoundException` (a provisioning Steward can reach
   this on a `NOT_CREATED` tenant), never a silent success.
3. **No default-organisation guard**: F27 is `SHOULD NOT`, not a physical lock.
   The consequences (platform roles only through other platform credentials; the
   default providers not shown) are documented in the Security section; no
   rejection is added. No resource is added.

#### 2.8.2 Owner management and the active-owner invariant

`addOwner(holderId)`:

1. `checkObjectUpdate<Organisation>(tenantUuid)`.
2. One `withStatelessTransaction`:
   - `Organisation.Repo.lockById(tenantUuid)` — the row lock serialises the
     organisation's owner set and the membership removal (spec §4.9).
   - `UserProfile.Repo.existsByIdentity(holderId)`; if false, fail with
     `InvalidParameterException` (a grant must name a member; F15). The check is
     inside the lock, so a concurrent leave cannot remove the member between the
     check and the insert.
   - Native insert of the individual `ORG_ORGANISATION_OWNER` row with
     `created`/`updated` from the injected clock. **No duplicate pre-check**; the
     unique constraint rejects a duplicate and its error surfaces (F14, spec
     §6.2.2). A duplicate never reaches the touch.
   - `Organisation.touch(tenantUuid, now)`.
3. No `PFM_*` row and no `TEAM` holder can be written by this path.

`removeOwner(holderId)`:

1. `checkObjectUpdate<Organisation>(tenantUuid)`.
2. One `withStatelessTransaction`:
   - `lockById(tenantUuid)`.
   - Read the organisation-wide
     `countIndividualOwners(tenantUuid, INDIVIDUAL, ORG_ORGANISATION_OWNER)` and
     `countActiveIndividualOwners`; if there are no owner rows, return without
     touching. Read the **holder's** active-owner status with
     `isActiveIndividualOwner(tenantUuid, holderId, INDIVIDUAL,
     ORG_ORGANISATION_OWNER)` — it answers "is this holder an active owner"
     directly instead of inferring it from the organisation-wide counts. If the
     holder is active and the organisation-wide active count is 1, refuse as a
     domain outcome (`ServiceException` — the invariant is not an authorisation
     decision, F16).
   - Native delete of the row; if 0 rows were deleted, return without touching.
   - `Organisation.touch(tenantUuid, now)`.

The invariant reads the same facts inside the lock as the counts, so two
concurrent removals cannot both see an active owner. "Active" is the profile's
`enabled` only (spec §4.9); the organisation's own state is not part of it.
`lockById` returns `Organisation?`: a `null` (no organisation row) is a domain
failure (`EntityNotFoundException` or `ServiceException`) before any write, never
a dereference. The `updateEnabled` named update reporting 0 rows is the same
domain failure. A provisioning Steward can reach `updateEnabled`, `addOwner` and
`removeOwner` on a `NOT_CREATED`/missing row because its authorisation check is
the passed role and does not read the organisation row; the system
`ORG_USER_ADMIN` Steward can reach the `UserProfileService` write paths the same
way. The null lock or 0-row update is then the expected domain outcome, not an
NPE.

#### 2.8.3 `updatePersonalInformation`

`AuthenticationProfileService.updatePersonalInformation(profile)`:

1. `checkObjectUpdate(profile)` — the identity's own `OWNER` with `UPDATE`; it
   does not require `UPDATE_FULL` (spec §4.8, §6.2.4).
2. One `withStatelessTransaction` executes
   `AuthenticationProfile.Repo.updatePersonalInformation`, which writes only
   `name`, `familyName`, `givenName`, `email` and `updated`. It cannot write
   `enabled` (`FULL`), `issuer` or `issuerSubject` (`NONE`).
3. Its only caller is `SecurityHelpers.getAndSyncAuthenticationProfile`; it is
   **not** exposed as an HTTP write and adds no form (ADR-0056).

Inject `java.time.Clock` into the writing services (a `ClockProducer` producing
`Clock.systemUTC()`), use `Instant.now(clock)` for the named `updated` values,
and switch the existing `OrganisationService.create` `Instant.now()` call.

#### 2.8.4 Internal `UserProfileService`

New file `service/UserProfile.kt`; `@ApplicationScoped`, internal constructor.
**No resource and no endpoint.**

- `get(profileId: UUID? = null): Uni<UserProfile>` — null means the caller;
  `checkObjectReadFull<UserProfile>(id)` because the response includes the `FULL`
  timestamps. The self is `OWNER` (or `STEWARD` if the caller is also an
  organisation owner / `ORG_USER_ADMIN` holder); another profile is `STEWARD`.
  Load the profile with an entity graph that includes `settings` (or initialise
  the collection explicitly): the response returns the collection and the
  stateless session closes before serialisation.
- `setEnabled(profileId: UUID, enabled: Boolean): Uni<Unit>` —
  `checkObjectUpdateFull<UserProfile>(profileId)`; a plain self `OWNER` is denied
  (F31). One transaction:
  - `lockById(tenantUuid)`; a `null` is a domain failure before any write.
  - If `!enabled`, read `isActiveIndividualOwner(tenantUuid, profileId,
    INDIVIDUAL, ORG_ORGANISATION_OWNER)` for the target; if it is true and the
    organisation-wide `countActiveIndividualOwners` is 1, refuse (the last active
    owner).
  - `UserProfile.Repo.updateEnabled(profileId, enabled, now)`.
  - No organisation touch: a profile change is not a role change; the later
    cache invalidates that identity's entries (spec §6.1, ADR-0054).
- `remove(profileId: UUID): Uni<Unit>` — `checkObjectDelete<UserProfile>(profileId)`;
  the administrator path is `STEWARD` and may remove a disabled member's profile
  (spec §11.1 #16). `leave()` — `checkObjectDelete<UserProfile>(callerId)`; the
  self path is `OWNER`. Both call one private `removeMembership(profileId)` in one
  transaction:
  - `lockById(tenantUuid)`; a `null` is a domain failure before any write.
  - Read `isActiveIndividualOwner(tenantUuid, profileId, INDIVIDUAL,
    ORG_ORGANISATION_OWNER)` for the target. If it is true and
    `countActiveIndividualOwners` is 1, refuse (the last active owner). The
    target's owner status is the direct predicate, not inferred from the
    organisation-wide counts.
  - Delete the target's individual role rows
    (`deleteOrganisationRolesByHolderSql`), the target's setting rows, then the
    profile row.
  - If a role row was removed, `Organisation.touch(tenantUuid, now)` (F14).
  - The `DELETE` semantics stay `DELETE`; a physical delete is safe today because
    nothing references `user_profile`. If a later reference appears, substitute a
    soft delete / membership removal while keeping the semantics (spec §6.3).
  - A later directory-sync disable (ADR-0043) reuses the same lock-and-count
    invariant; it is out of scope here.
- No generic profile update and no settings accessor: the entity implements the
  settings interface for future keys, but no key is defined and no method invents
  one.

No HTTP resource is added in this feature.

### 2.9 `SecurityHelpers`

`Security.kt` (the `SecurityHelpers` class):

- `executePrivilegedRequestForOrganisation` stays `private` (only available
  inside `SecurityHelpers`, F17) and keeps its `vararg` shape. It mints the
  `IdType.SYSTEM` identity with the passed roles and
  `ID_ATTRIBUTE_ON_BEHALF_OF`; update the KDoc: the passed roles are the
  identity's **exactly** authority (spec §4.5, §6.3), resolved through spec
  §10.1; a bare identity is `NONE`; the grants apply only in the minted tenant.
- **Keep the `ORG_*` roles at every sign-in call site** — they are the mechanism:
  - `getIdentityProviderById`: `ORG_ORGANISATION_OWNER` (`getIdentityProvider`
    needs `READ_FULL`).
  - `listIdentityProviders`, default providers: `ORG_ORGANISATION_OWNER`
    (`getIdentityProviders` needs `READ_FULL`).
  - `listIdentityProviders`, default highlight setting:
    `ORG_ORGANISATION_MEMBER` (`getSetting` needs `READ`).
  - `listIdentityProviders`, non-default organisation:
    `ORG_ORGANISATION_OWNER` (the request calls `state()` at `READ_FULL`,
    `getSettings(keys)` at `READ` and `getIdentityProviders` at `READ_FULL`; the
    Owner row carries all three).
  - `createOrganisation`: `PFM_ORGANISATION_PROVISIONING` (`CREATE`, and its
    providers through `addIdentityProvider` at `UPDATE`).
  - `databaseWarmup`: none (it calls no checked service).
- The spec §11.1 #12 bullet names `ORG_ORGANISATION_MEMBER` for the settings
  read. The non-default sign-in request passes `ORG_ORGANISATION_OWNER` because
  the same request also calls `state()` at `READ_FULL` and reads the providers at
  `READ_FULL`; the Owner row carries `READ` as well. The default-organisation
  highlight setting is the `ORG_ORGANISATION_MEMBER` request. Both mappings are
  covered by tests; no service change.
- `createOrganisation` stays the preferred provisioning entry point: it checks
  `state()` (`READ_FULL`), creates the schema, then `organisationService.create`
  (`CREATE`). Keep the existing caller-entitlement `TODO`; **do not design the
  check** (spec §12, §11.2 #11). It is currently unreachable (the method is
  `internal`; the only caller is the startup initialiser), and no endpoint
  exposes it.
- `getAndSyncAuthenticationProfile` keeps the claim sync: it writes the four
  `NORMAL`-update attributes through `updatePersonalInformation` as a projection
  refresh (`OWNER`/`UPDATE`), is not an HTTP write, and adds no form. Do not
  touch the issuer/subject mismatch guard. A present-but-disabled
  `AuthenticationProfile` self row resolves `NONE`; the sync's
  `AuthenticationProfileService.get` then fails with `SecurityException`, not a
  wrapped `ServiceException`; the sign-in rejects the banned profile.
- `databaseWarmup` continues to call `Organisation.Repo.registerQueries`; the
  new native mutations are prepared there. The new named queries are registered
  by Hibernate at startup.

### 2.10 Attribute annotations and the documentor

Add the missing `@AttributeScope` annotations; take every value from the
attribute tables of spec §10.3. This is a **change list**, not a second table:

- `Organisation.enabled` and `Organisation.roles`: add the scope recorded in
  spec §10.3.1; `roles` is annotated with the collection.
- `OrganisationIdentityProvider.url`, `clientId`, `enabled`, `order` and
  `clientSecret`: add the scope recorded in spec §10.3.2. The `clientSecret`
  read is enforced by the transient field and the write-only serialiser, not by
  a permission.
- `AutoKeyedEntity.id`: add the scope recorded in spec §10.3.3. It is the only
  `AutoKeyedEntity` in the Control Room.
- `UserProfile.enabled`: add the scope recorded in spec §10.3.4.
- `OrganisationRole.role`, `holderId` and `holderType`: add the scope recorded in
  spec §10.3.5.
- Normalise the existing property annotations to `@field:` so the documentor
  reads the backing field consistently.
- `IdentityProviderIndex.organisationId` and `AuthenticationProfile` already
  match their spec §10.3 tables — verify only.
- `@PermissionScope`: `Organisation`, `AuthenticationProfile` and `UserProfile`
  govern themselves; `OrganisationIdentityProvider` and `IdentityProviderIndex`
  already name `Organisation`; `OrganisationRole` gains
  `@PermissionScope(Organisation::class)`. Do **not** make
  `OrganisationIdentityProvider` a `PermissibleEntity`.

`command/AuthorisationDocument.kt` is a plain `main` (not a Quarkus command) run
by a `JavaExec` task `authorisationDocumentation`, with the compiled classes on
the classpath and their directories passed as a system property. It must not
start a database.

- Read **class files** with the JDK Class-File API (`java.lang.classfile`, Java
  25), because the annotations are `BINARY` retention and invisible to runtime
  reflection.
- For each `@Entity` and each `@Embeddable` that declares `@PermissionScope`
  (`OrganisationRole`):
  - resolve the governing type — `@PermissionScope.governedBy`, else the type
    itself when it implements `PermissibleEntity`;
  - build the read/update sets from `@AttributeScope` (absent = `NORMAL` on both
    axes), walking the superclass chain so the inherited `KeyedEntity` and
    `CommonCollection` attributes are included;
  - validate against `PermissionMatrix.create(true)`: a `FULL` read attribute
    whose governing matrix has no `READ_FULL` row fails; a `FULL` update
    attribute with no `UPDATE_FULL` row fails; a non-permissible entity with no
    `@PermissionScope` fails. `@Embeddable` types without a scope (for example
    `OrganisationSetting`, `UserProfileSetting`,
    `AuthenticationProfileOrganisation`) and projections are skipped. `NONE` on
    read is "not a permission" and is never reported.
  - Never report `IdentityProviderIndex.organisationId` (an internal lookup) or
    the public sign-in projection as unchecked reads (spec §10.3.2–§10.3.3).
- Output an AsciiDoc fragment with the owning entity, the effective permissions,
  the attribute requirements, the three implemented matrices, the spec §10.1
  relationship table and the system-identity mapping. Write it to
  `build/generated/docs/authorisation-attributes.adoc`; generated output is never
  hand-edited.
- A validation failure exits non-zero. Wire the task into `check` (and therefore
  `build`) so a `FULL` attribute without a matching matrix row fails CI.
- Publication: the generated fragment is the input to the **new top-level
  Security section** and its **entity and attribute security** subsection. The
  `docs` build copies the fragment into the Antora content source at build time
  (for example `build/antora/modules/ROOT/pages/security/`); the page and the
  `nav.adoc` entry are the technical writer's restructure. The existing
  `docs/modules/ROOT/pages/overview/security.adoc` remains the evaluator-facing
  summary and links to the new section; do not duplicate its content. The
  technical writer owns the docs restructure; the documentor output is the input.

### 2.11 Test support

`control-room/control-room/src/test/kotlin/ai/hamoni/control_room/Base.kt`:

- Extend `@TestSecurityRoles` with `val id: String = ""`. When non-blank, add
  `ID_ATTRIBUTE_ID = UUID.fromString(id)` to the built identity. Person tests use
  `type = IdType.USER, id = "<identity uuid>"`; agent tests use
  `type = IdType.AGENT`. The default stays `SYSTEM` (no id).
- **Fix the system identity marker**: the augmentor currently adds
  `ID_ATTRIBUTE_ON_BEHALF_OF = identity`, but `SecurityIdentity` is not a
  `Principal`, so `isCurrentUserSystem()` is false. Add the original
  **principal** (or a test `Principal` marker) so a `SYSTEM` test identity takes
  the system branch, matching `SecurityHelpers`.
- Add fixture helpers: insert a `UserProfile` row with an explicit `enabled` and
  an identity UUID; insert an `OrganisationRole` row; create an enabled or
  disabled organisation; insert an `AuthenticationProfile` row. Return a `Uni`
  for `asserter.execute`.
- Add a test `Clock` and a `@Mock` producer so a test that asserts `updated` is
  deterministic; advance the test clock between writes where the test asserts
  that a timestamp advanced.
- Extend `resetData` for the new tables in foreign-key order:
  `organisation_role` before `organisation`; `user_profile_setting` before
  `user_profile`. Correct the stale platform index table name from
  `identity_provider_index` to the entity's actual `idpindex`.

## 3 · Screens

None. The spec records **none — backend and documentation only**, and there is
no `specs/0001-Platform authorisation model-screens/` directory.

| Screen | File | What to implement |
| --- | --- | --- |
| none | — | — |

## 4 · Frontend changes

None. No component, service, route or state changes. `Organisation.roles` is
returned when the `roles` hydration is requested; that is an additive response
field for an out-of-scope management screen, not UI work in this feature. The
role codes are the `@SerialName` values (`organisation_owner`,
`organisation_member`, `organisation_user_admin`). A failed check remains a
`SecurityException` rendered by the existing (out-of-scope) mapping.

## 5 · Data model and migrations

All new tables are in the **organisation schema** (the tenant schema, no explicit
qualifier). There is no new platform table. The role table's shape and rationale
are spec §6.2.2; the columns below are the generated DDL inputs.

### 5.1 `organisation_role` (new, element collection on `Organisation`)

| Column | Type | Constraints |
| --- | --- | --- |
| `organisation_id` | UUID | not null; FK `fk_organisation_role` → `organisation.id`; no cascade |
| `role` | varchar | not null; the stored role code |
| `holder_id` | UUID | not null; individual identity UUID or team UUID |
| `holder_type` | varchar | not null; `individual` / `team` |
| `created` | timestamp with time zone | not null |
| `updated` | timestamp with time zone | not null |

Keys and indexes: unique `uk_organisation_role` on
`(role, holder_type, holder_id)`; index `idx_organisation_role_holder` on
`(holder_type, holder_id)`. No surrogate `id`.

### 5.2 `user_profile` (new)

| Column | Type | Constraints |
| --- | --- | --- |
| `id` | UUID | primary key; the identity UUID; not null |
| `created` | timestamp with time zone | not null |
| `updated` | timestamp with time zone | not null |
| `record_version` | bigint | not null |
| `enabled` | boolean | not null |

### 5.3 `user_profile_setting` (new, element collection on `UserProfile`)

| Column | Type | Constraints |
| --- | --- | --- |
| `user_profile_id` | UUID | not null; FK `fk_user_profile_setting` → `user_profile.id` |
| `key` | varchar | not null |
| `value` | text | nullable |
| `created` | timestamp with time zone | not null |
| `updated` | timestamp with time zone | not null |

Unique `uk_user_profile_setting` on `(user_profile_id, key)`. No key rows exist
in this feature; the table is created and mapped.

### 5.4 Migrations

The migrations are generated from the JPA model, not written by hand (ADR-0067):

1. Advance the application version in the root `build.gradle.kts` from
   `1.0.0-SNAPSHOT` to `1.1.0-SNAPSHOT`, so the exporter derives
   `V1.1.0__schema.sql` and the generated version does not collide with the
   deployed `V1.0.0` (ADR-0067's consequence).
2. Run `./gradlew :control-room:control-room:sqlSchemaExport`, which regenerates
   both scopes for both databases:
   `build/generated/schema/platform/{h2,mariadb}/V1.1.0__schema.sql` and
   `build/generated/schema/organisation/{h2,mariadb}/V1.1.0__schema.sql`.
3. Verify the organisation scripts contain the three tables, the FK, the unique
   key and the holder index; the platform scripts gain no table (only the
   versioned file). The generated scripts are not hand-edited.
4. The dev/test Flyway locations already read `build/generated/schema`; the
   `WithDatabaseProfile` test profile applies the generated schema, so the new
   tables exist in the data tests.

Migrations are forward-only and additive (ADR-0058); an applied migration is
never edited (CODING-STANDARDS §10). The release pipeline's copy-back of the
generated SQL into the source tree is outside this build (ADR-0067); the
existing-schema upgrade path is the release-platform risk in §9.

## 6 · API changes

None. The spec records no new API (F26). The services call the authoriser before
an operation.

- `Organisation.roles` is an **additive** payload field when the `roles`
  hydration is requested; the `roles` hydration and its `READ_FULL` upgrade are
  implemented.
- The `OrganisationService.getSettings()` response shape is unchanged; it stays
  a list of setting rows.
- No `/organisation/roles` endpoint. The role rows are managed only by the
  internal owner-management paths and test fixtures.
- No peer-profile endpoint. The relationship resolution does not read the
  `organisations` pointer; a future peer read must use the ADR-0066
  access-checked identity read, never a bare platform lookup by identity UUID.
- No change to error rendering; a failed check is a `SecurityException` (spec
  §2, §4.3).

## 7 · Tests to implement

Test scenario numbers below are the **document order of the bullets** in spec
§11.1 and §11.2 (for example `§11.1 #6`); the spec text is the authority for the
scenario, and the assertion column states what the test proves.

### 7.1 Test support and fixtures

The `Base.kt` changes of §2.11 are prerequisites. Fixtures cover the
unpopulated `UserProfile` (self, owner, `ORG_USER_ADMIN` holder, disabled
member, team-held row) and the active-owner cases (one active owner, two
owners, a disabled owner plus an active owner).

### 7.2 Test map

| Test class · method (`@DisplayName`) | Spec | Assertion |
| --- | --- | --- |
| `PlatformAuthoriserTest.stewardOrganisation` | §11.1 #1 | A provisioning Steward passes every permission the Organisation matrix grants. |
| `PlatformAuthoriserTest.stewardAuthenticationProfile` | §11.1 #1 | An `PFM_AUTHENTICATION_PROFILE_ADMIN` Steward passes every permission the AuthenticationProfile matrix grants. |
| `PlatformAuthoriserTest.ownerReadFullUpdate` | §11.1 #2 | An Owner passes `READ`, `READ_FULL` and `UPDATE` and fails `UPDATE_FULL`. |
| `PlatformAuthoriserTest.selfAuthenticationProfileCreate` | §11.1 #2 | A self `OWNER` on an `AuthenticationProfile` passes `CREATE`, including when the target row does not yet exist. |
| `PlatformAuthoriserTest.affiliatedReadOnly` | §11.1 #3 | An Affiliated principal passes `READ` and fails `READ_FULL`. |
| `PlatformAuthoriserTest.createWithNullIdentifier` | §11.1 #4 | `CREATE` with a null id is permitted where the matrix allows it. |
| `PlatformAuthoriserTest.permittedChangesNoState` | §11.1 #5 | A permitted check returns `Unit` and leaves the stored rows unchanged. |
| `PermissionMatrixTest.conditionalGrants` | §11.1 #2, #4; spec §10.2.1 footnotes | With both deployment flags the `NONE` `CREATE` and `OWNER` `DELETE` grants are present; with either flag off they are absent; the matrix is built once. |
| `OrganisationRoleTest.roleCodeRoundTrip` | §6.2.2 (supporting) | The converter round-trips every role code, including `organisation_user_admin`; `OrganisationRole` equality is on the grant tuple. |
| `UserProfileTest.emptySettings` | §6.2 (supporting) | The key hierarchy has no concrete key; `fromCode` rejects any code; a `UserProfile` with an empty settings set persists and reads back. |
| `PlatformAuthoriserTest.ownerRowResolvesOwner` | §11.1 #6 | An individual owner row with an enabled profile in an enabled organisation resolves `OWNER`; a disabled profile or disabled organisation does not. |
| `OrganisationServiceTest.addOwnerAdvancesUpdated` | §11.1 #6 | Adding an owner row advances the organisation's `updated` in the same transaction. |
| `OrganisationServiceTest.removeOwnerAdvancesUpdated` | §11.1 #6 | Removing an owner row advances the organisation's `updated` in the same transaction. |
| `PlatformAuthoriserTest.provisioningRoleSteward` | §11.1 #7 | A held `PFM_ORGANISATION_PROVISIONING` resolves `STEWARD` and receives exactly the Steward row. |
| `PlatformAuthoriserTest.defaultOrganisationPlatformRole` | §11.1 #8 | An individual `PFM_*` row in the default organisation resolves its mapped platform role even when the target is in the platform schema. |
| `PlatformAuthoriserTest.teamHeldRowDoesNotResolve` | §11.1 #8, §11.2 #6 | A team-held row resolves nothing until the team model expands membership. |
| `PlatformAuthoriserTest.platformRoleOnlyInDefaultTenant` | §11.1 #9, §11.2 #12 | A default-organisation `PFM_AUTHENTICATION_PROFILE_ADMIN` row resolves only while the tenant is the default organisation. |
| `AuthenticationProfileServiceTest.getRequiresReadFull` | §11.1 #10 | `AuthenticationProfileService.get` fails without `READ_FULL`. |
| `AuthenticationProfileServiceTest.updatePersonalInformationPartial` | §11.1 #10 | The update writes only `name`, `familyName`, `givenName`, `email`; `enabled`, `issuer` and `issuerSubject` are unchanged. |
| `OrganisationServiceTest.getSettingsFullRead` | §11.1 #11, #20 | `getSettings()` passes for an Owner and fails for an Affiliated. |
| `OrganisationServiceTest.getSettingRead` | §11.1 #11 | `getSetting`/`getSettings(keys)` pass for an Affiliated. |
| `PlatformAuthoriserTest.systemSignInReads` | §11.1 #12 | A system identity with `ORG_ORGANISATION_OWNER` reads the providers; with `ORG_ORGANISATION_MEMBER` reads the settings; a role that does not grant the check is denied. |
| `PlatformAuthoriserTest.systemStateRead` | §11.1 #12 | `state()` is a normal `READ_FULL` check; the provisioning Steward passes and the sign-in `ORG_*` roles fail on a disabled organisation. |
| `PlatformAuthoriserTest.bareSystemNone` | §11.1 #13 | A bare system identity resolves `NONE` and is denied all six. |
| `PlatformAuthoriserTest.systemRoleMapping` | §11.1 #13 | Each passed role receives exactly its §10.1 relationship and §10.2 permission row; a wrong-type role is `NONE`. |
| `SecurityHelpersTest.createOrganisation` | §11.1 #14 | `createOrganisation` mints the provisioning scope, checks the state, creates the schema, the organisation and its providers (the caller-entitlement check is the known gap, not asserted). |
| `OrganisationServiceTest.createClearsSuppliedRoles` | §6.2.2/A6 (supporting) | A role row supplied on create is cleared from the collection and inserted through `insertOrganisationRoleSql` with the clock; the returned organisation carries it. |
| `SecurityHelpersTest.firstSignInCreatesProfileAndSyncs` | §11.1 #15 | A first sign-in creates the caller's own profile and refreshes the four claim attributes; the sync uses `OWNER`/`UPDATE`. |
| `SecurityHelpersTest.bannedProfileSignInRejected` | §4.9/§10.2.2 (supporting) | A present-but-disabled self `AuthenticationProfile` resolves `NONE`; the sign-in sync fails with `SecurityException`, not `ServiceException`. |
| `PlatformAuthoriserTest.userProfileSelfOwner` | §11.1 #16 | A self `OWNER` on `UserProfile` passes `READ`, `READ_FULL`, `UPDATE` and `DELETE`. |
| `PlatformAuthoriserTest.userProfileStewardAll` | §11.1 #16 | An organisation owner and an individual `ORG_USER_ADMIN` holder resolve `STEWARD` and pass all six. |
| `PlatformAuthoriserTest.userAdminScopedToOrganisation` | §11.1 #16, §11.2 #7 | An `ORG_USER_ADMIN` row in organisation A resolves `STEWARD` there and nothing in organisation B. |
| `PlatformAuthoriserTest.systemUserAdmin` | §11.1 #16 | A system identity passing `ORG_USER_ADMIN` resolves `STEWARD` and passes all six. |
| `OrganisationServiceTest.secondOwnerDoesNotAlterFirst` | §11.1 #17 | Adding a second individual owner leaves the first owner row intact. |
| `OrganisationServiceTest.removeLastActiveOwnerRefused` | §11.1 #17 | Removing the last active owner is refused and the row is kept. |
| `OrganisationServiceTest.disableLastActiveOwnerRefused` | §11.1 #17 | Disabling the last active owner's profile is refused. |
| `OrganisationServiceTest.disableNonLastOwnerAllowed` | §11.1 #17 | Disabling a non-last owner's profile is allowed. |
| `OrganisationServiceTest.removeDisabledOwnerAllowed` | §11.1 #17 | Removing a disabled owner's row while an active owner remains is allowed. |
| `UserProfileServiceTest.leaveLastActiveOwnerRefused` | §11.1 #17 | The last active owner's self leave is refused. |
| `OrganisationRoleTest.duplicateGrant` | §11.1 #17 | A duplicate add is rejected by `uk_organisation_role` and does not advance `updated`. |
| `OrganisationServiceTest.getHydrateUpgrade` | §11.1 #18 | `get` always checks `READ` and additionally `READ_FULL` when hydrating providers or roles; an Owner passes both and an Affiliated passes the plain get but fails the hydrating get. `state()` passes for the Steward and Owner. |
| `PlatformAuthoriserTest.disabledOrganisation` | §11.1 #19, §11.2 #20 | An owner or affiliated relationship resolves `NONE` on a disabled organisation; a provisioning Steward keeps the Steward row; system `ORG_*` roles resolve `NONE`. |
| `PlatformAuthoriserTest.disabledProfile` | §11.1 #21, §11.2 #21 | A disabled `UserProfile` resolves `NONE` to the organisation and to its own profile even with an owner row. |
| `PlatformAuthoriserTest.getRolesDisabledOrganisation` | §10.1/Q1 (supporting) | `getRoles()` returns the empty set on a disabled organisation or a disabled caller profile; `ORG_USER_ADMIN` is not presented. |
| `PlatformAuthoriserTest.memberWithoutRoleRows` | Q1 (supporting) | An enabled member with no stored role rows returns exactly `organisation_member`. |
| `PlatformAuthoriserTest.strongestRelationshipWins` | §10.1 (supporting) | An owner who is also an affiliated member resolves `OWNER`; a Steward who is also an owner resolves `STEWARD`. |
| `AuthorisationDocumentTest.generatesAndValidates` | §11.1 #22 | The documentor generates the attribute tables and validates the in-scope entities against the matrix. |
| `PlatformAuthoriserTest.nonePrincipalDenied` | §11.2 #1 | A `NONE` principal is not permitted any permission. |
| `PlatformAuthoriserTest.absentPermissionDenied` | §11.2 #3 | A permission absent from the matrix row fails. |
| `PlatformAuthoriserTest.nullIdentifierNonCreate` | §11.2 #4 | A non-creation check with a null id fails. |
| `PlatformAuthoriserTest.deniedReturnsSecurityException` | §11.2 #5 | A failed check is a `Uni` failure carrying `SecurityException`. |
| `PlatformAuthoriserTest.selfCreateOnly` | §11.2 #14 | A self `OWNER` cannot create an `AuthenticationProfile` for another identity. |
| `PlatformAuthoriserTest.selfCannotUpdateEnabled` | §11.2 #15 | A self `OWNER` fails `UPDATE_FULL` on `UserProfile`; a `STEWARD` passes, including for a disabled member. |
| `UserProfileServiceTest.adminRemovesDisabledMember` | §11.1 #16 | A `STEWARD` reads, enables, disables and removes a disabled member's profile; the target's `enabled` is not a condition. |
| `PlatformAuthoriserTest.personStewardDisabledOrganisation` | §11.2 #16 | A person Steward resolves `STEWARD` on a disabled default organisation; the enabled-profile part of the condition still applies. |
| `PlatformAuthoriserTest.agentAndUserIdentityRolesInert` | §11.2 #17 | An `AGENT` gets no grant by kind; an `ORG_*` value on a user identity's roles confers nothing. |
| `PlatformAuthoriserTest.systemOwnerDeniedCreateDelete` | §11.2 #18 | A system identity with `ORG_ORGANISATION_OWNER` is denied `CREATE` and `DELETE`; with `ORG_ORGANISATION_MEMBER` is denied `READ_FULL`. |
| `PlatformAuthoriserTest.groupARequestNoPlatformRole` | §11.2 #13 | A group A request does not read the default organisation's rows; a default-organisation `PFM_AUTHENTICATION_PROFILE_ADMIN` row is not honoured there. |
| `PlatformAuthoriserTest.nonDefaultOrganisationPlatformRowInert` | §11.2 #8 | A `PFM_*` row on a non-default organisation confers nothing. |
| `PlatformAuthoriserTest.systemTenantScoped` | §11.2 #10 | A privileged request's passed role grants in its minted tenant only. |
| `OrganisationServiceTest.addOwnerNonMemberRefused` | §11.2 #22 | A grant to a holder with no `UserProfile` row in the tenant is refused; a successful add writes an individual `ORG_ORGANISATION_OWNER` row. |
| `AuthorisationDocumentValidationTest.reportsAndIgnores` | §11.2 #23 | A non-permissible entity without `@PermissionScope` is reported; a `FULL` attribute without a matching matrix row is reported; a `NONE` read, the internal `IdentityProviderIndex` lookup and the public sign-in projection are not reported. |

Non-test: the `createOrganisation` caller-entitlement gap is recorded, not
asserted (spec §11.2 #11); the missing check is out of scope and the method is
unreachable from an endpoint.

## 8 · Sequencing and phases

The feature is a rewrite; the phases are sequential and each has a stage gate.

### Phase 1 — role structure, data model, annotations, migrations

Land `Role` + `ORG_USER_ADMIN`, `data/Role.kt`, `OrganisationRole` and
`Organisation.roles`, `data/UserProfile.kt` with the empty settings hierarchy,
the missing attribute annotations, the regenerated migrations and the test
support/fixtures. No service behaviour changes and no endpoint regresses.

**Gate:** `./gradlew :control-room:control-room:build` passes; the
`sqlSchemaExport` output contains the three organisation tables for H2 and
MariaDB at `V1.1.0`; the persistence/fixture tests pass; the existing tests
still pass.

### Phase 2 — the authoriser and the service checkpoints

Land `PermissionMatrix`, the rewritten `PlatformAuthoriser`, the condition
queries, `getRoles`, the service checkpoints, the named partial updates,
`updateEnabled`, owner management and the internal `UserProfileService`. This is
the behaviour-changing phase.

**Gate:** the §7 authorisation and service tests pass; `./gradlew
:control-room:control-room:test` is green; the existing resource tests
(`AuthResourcesTest`, `OrganisationServiceDataTest`) pass with no endpoint
regression.

### Phase 3 — the documentor and the documentation

Land `AuthorisationDocument`, the `authorisationDocumentation` Gradle task and
its `check` wiring, the generated AsciiDoc fragment, and the publication in the
new top-level Security section's entity/attribute security subsection. The
technical writer's docs restructure lands with this phase; the documentor output
is the input.

**Gate:** `./gradlew build` runs the documentor, the validation passes on the
in-scope entities, the generated fragment is published/linked, and the docs
build passes.

**Sequencing inside Phase 2:** `PermissionMatrix` → the repository relationship
functions and the system/standard dispatch → `getRoles` → the service
checkpoints → `updateEnabled` and owner management → `UserProfileService`.

Governing-document changes (spec §14) are applied by the BA at the end of
planning with the user's approval; they are not a build phase.

## 9 · Risks and uncertainties

- **Relationship-query HQL.** The three `getRelationshipToUserProfile`
  implementations and `findPresentationRoles` bind `RoleHolderType`/`Role`, and
  the relationship queries return the `Relationship` enum and use role
  subqueries/joins. If Hibernate rejects a converted bind/result or a collection
  join under the reactive session, use one native selection query built once in
  `registerQueries` per implementation, returning the relationship code and the
  stored role code; map the code through the existing `RoleConverter` and the
  relationship code in Kotlin. `getRelationshipToUserProfile` still returns only
  the relationship; the condition evaluation does not change.
- **Pessimistic lock under Hibernate Reactive.** `session.find(..., LockMode.PESSIMISTIC_WRITE)`
  is the preferred form. If the reactive API or the H2/MariaDB dialect does not
  support it in the stateless transaction, use the native `SELECT ... FOR UPDATE`
  selection query built once in `registerQueries`. The invariant must keep one
  serialising lock per organisation.
- **Empty settings-key hierarchy.** A sealed `UserProfileSettingKey` with no
  concrete key must not rely on the generated sealed serialiser; use the
  hand-written converter and serialiser (as `OrganisationSettingKey` does), and
  never construct an instance. No row can exist until a key is added.
- **Generated migration vs an existing schema (platform concern).** ADR-0067's
  exporter writes a full schema script; this build follows the existing
  exporter/copy-back workflow and does not hand-author a delta. If the release
  pipeline cannot upgrade an existing organisation schema, that is a platform
  migration concern to raise before release; it is not a 0001 design choice.
- **Standard-user schema assumption.** The repository relationship queries run in
  the tenant schema and do not probe it; a request whose tenant schema does not
  exist fails the query rather than resolving `NONE`. The provisioning entry
  point is the only flow that needs the schema-aware read; a sign-in request for
  a non-existent organisation fails the direct system `findEnabled` read and is
  caught by the existing sign-in fallback. A future standard-user
  self-provisioning create (no endpoint in this feature) must go through the
  provisioning path.
- **`createOrganisation` caller entitlement.** The known gap stays; the method is
  internal and the only caller is the startup initialiser. A later endpoint must
  add the check in the caller's own identity before the privileged request is
  minted (spec §12).
- **Internal, test-only operations.** `OrganisationService.updateEnabled`,
  `addOwner`/`removeOwner` and the internal `UserProfileService` are
  spec-sanctioned internal operations with no resource; in this feature they are
  reached only by tests. `updateEnabled` has no production caller.
- **`UserProfile` is unpopulated.** The `AFFILIATED` organisation relationship,
  the self `OWNER` case and the delegated admin are fixture-tested only until
  provisioning lands (spec §6.2, §12). Do not describe them as working end to
  end.
- **Test identity marker.** The existing test augmentor sets
  `ID_ATTRIBUTE_ON_BEHALF_OF` to a `SecurityIdentity`; the authoriser requires a
  `Principal`. Phase 1 fixes the test support; without it every system test takes
  the standard branch.
- **Class-File API.** The documentor depends on `java.lang.classfile` on the
  Java 25 target. If the build still marks it preview, add `--enable-preview` to
  the `JavaExec` task; the documentor must remain a plain, database-free run.

## 10 · Open questions

| # | Question | Status |
| --- | --- | --- |
| Q2 | The `settings` hydration returns the setting rows including the `FULL` `created`/`updated` timestamps, but spec §6.2.4 upgrades the `get` check only for `identityProviders` and `roles`; spec §4.1 says a response with a `FULL` attribute holds the `*_FULL` grant. | **Known issue to resolve before the plan closes; not decided here.** The user notes it may be resolved through a level requirement on the hydration. The build does not change the `get(settings hydrate)` behaviour and the phases do not include it; it follows spec §6.2.4 literally until the BA confirms. |

Q1 and Q5 are resolved and recorded as decisions in §1. Q3 is resolved as a
release-platform risk in §9. Q4's organisation count/corruption check is
`OrganisationService.state()`'s, not the authoriser's; the relationship queries
read the row's `enabled`/existence only. None of these is open.

## 11 · Architecture review record

The architect's feedback on this approach that the BA did not take, with the
resolution, so a re-review does not loop. Do not record feedback that was
accepted. If the requirement changes and an entry is no longer relevant, remove
it.

| Architect feedback | Resolution |
| --- | --- |
| The architect proposed renaming `getRelationshipToUserProfile` and passing `profileEnabled: Boolean` instead of the `UserProfile` entity. | Declined: the user explicitly specified the method name and that the service layer injects the caller's `UserProfile`. The contract keeps `getRelationshipToUserProfile` and the `UserProfile?` argument; the correctness fixes (`tenantId: UUID` and `groupA: Boolean`) are applied. |
