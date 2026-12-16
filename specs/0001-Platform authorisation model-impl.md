# Implementation approach — Platform authorisation model

| Field | Value |
| --- | --- |
| Feature | `0001` — Platform authorisation model |
| Spec | `specs/0001-Platform authorisation model-spec.md` |
| Baseline | `35327b016bb809eda1eba0e2062a856ce4d8f82a` |
| State | Draft |

**Status log.** One row per status change; the last row is the current state. The
plan team's states are the same as the spec: `Draft`, `Ready for review`,
`Architect review complete` and `Approved`. `Approved` is the hand-off; the build
lead then sets `Not built`. The build states are `Phase N built`, `Phase N
approved` and `Complete`; a phase number replaces `N`, and each phase adds a
`Phase N built` and a `Phase N approved` row. The reason for a change is in the
git history, not here.

| Date/time | Status | Who |
| --- | --- | --- |
| 2026-12-15 15:00 | Draft | Technical planner |
| 2026-12-15 15:35 | Ready for review | Technical Business Analyst |
| 2026-12-15 15:51 | Draft | Technical Business Analyst |

This approach is written from the **Approved** spec. The spec's last status-log
row is **Approved 2026-12-15 22:44** by Tim Hurman <tim.hurman@hamoni.ai>; it is
sealed. This plan adds no requirement and removes none. It is a deduction from
the Approved spec and references that spec rather than restating it.

**All code in this approach is pseudocode and should not be taken literally.**
It shows the intended logic and call flow only; the existing source and
`CODING-STANDARDS.md` govern the implementation. The builder modifies the
existing code in place and applies the standards, architecture decisions and
existing code style.

## 1 · Approach summary

The authoriser is the existing `PlatformAuthoriser` bean in `Security.kt`. A
service calls `checkObjectPermission` through the existing `checkObject*`
helpers; the authoriser resolves one relationship against the current
`SecurityIdentity`, looks the relationship up in a closed-world permission map
built once in `Security.kt`, and returns `Uni<Unit>` or a failed `Uni` carrying
`SecurityException` (spec §4.3).

Relationship resolution has two routes from spec §10.1. The **system** route
evaluates the System user condition column from the passed `SecurityIdentity`
roles, with no database read. The **standard** route calls one function on the
requested object's repository, passing the requested object identifier and the
caller context available to the authoriser (caller identity id, current tenant,
and the configured default organisation where needed); the caller's
`UserProfile` is a join condition inside that repository query, never loaded by
the authoriser and never passed as an entity. The repository query evaluates the
Standard user condition column and returns only the strongest relationship.
There is no facts bag, no per-check `getOrganisationState` or
`INFORMATION_SCHEMA` probe, and no cache. `OrganisationService.state()` keeps
`getOrganisationState` for the provisioning and sign-in paths.

The data model adds the role-grant structure (role interfaces and the keyless
`OrganisationRole` element collection on `Organisation`), the organisation-scoped
`UserProfile` membership entity with its empty settings-key structure, and the
in-scope attribute-scope annotations. `UserProfile` has a placeholder repository
with default interface methods only; no management operation for roles, owners
or `UserProfile` is added.

**Phases.**

1. **Phase 1 — role and membership data model, hydration and schema.** Adds
   `ORG_USER_ADMIN`, the role interfaces and `OrganisationRole`,
   `Organisation.roles`, `UserProfile` and its empty settings structure, the
   in-scope annotations and the `AutoKeyedEntity.id` correction, regenerates the
   schema, and adds `OrganisationHydration.ROLES(true, false)` (using the existing
   per-option hydration security level), supplied-role handling in
   `OrganisationService.create` and the native `Organisation.Repo.insertRole`
   mutation. `OrganisationService.get(hydrate)` is unchanged. No permission
   evaluation or authoriser change is made.
2. **Phase 2 — the platform authoriser.** Adds the permission map, the
   per-repository relationship queries, the system and standard resolution routes,
   `getRoles()`, and the authoriser and permission tests mapped to spec §11.

**Plan decisions where the spec delegates a detail.**

- `UserProfile`'s settings key hierarchy is empty: `UserProfileSetting`
  exists as the settings collection shape, and `UserProfileSettingKey` has no
  concrete key (spec §6.2, §10.3.4 and the architecture review record). No locale
  or other key is defined. No management method is added.
- `UserProfile.settings` has no read path in this feature: no
  `UserProfileHydration` enum and no `dynamicScopeFind` on `UserProfile.Repo` are
  added. `UserProfile.Repo` stays the placeholder (no added methods in Phase 1;
  Phase 2 adds only the default `relationshipToUserProfile`), and the
  authorisation queries read only `UserProfile.id`/`enabled`, never the settings
  collection. When a later feature reads the user-profile settings (for example
  the profile/preferences feature or the locale key following ADR-0062), it adds
  a `UserProfileHydration` enum and a `dynamicScopeFind` entity-graph method on
  `UserProfile.Repo`, mirroring `Organisation`/`AuthenticationProfile`; the
  settings hydration option's security level follows the `UserProfile.settings`
  scopes (`NORMAL` read/update, spec §10.3.4).
- `OrganisationService.create` handles a supplied `roles` collection on the same
  rule as `settings` and `identityProviders`: every collection is snapshotted,
  emptied before `organisationRepository.insert`, persisted manually (the existing
  settings/provider paths; `organisationRepository.insertRole` for roles) and
  restored afterwards. Role rows are inserted through a native mutation
  registered alongside `insertSettingSql`; no injected clock or custom timestamp
  is introduced (Hibernate timestamps and the existing `Instant.now()` in
  `create` remain).
- `getRoles()` is the presentation projection of the effective-role column of
  spec §10.1: it uses one `Organisation.Repo` presentation query, joins the
  caller's `UserProfile` inside the query, presents `organisation_owner`,
  `organisation_member` and `organisation_user_admin` when their conditions hold
  (`organisation_user_admin` included, and including for an active organisation
  owner), and has no `Team` condition because the Team model and Team role table
  are out of scope and design evidence only (§10.1, §10.2.4). No dead
  `team_manager` branch is added.
- **Q1 decision — system identity and a disabled organisation.** The re-opened
  spec matches §10.1: the system route maps the passed `SecurityIdentity.roles`
  only and performs no organisation-state read. `PFM_ORGANISATION_PROVISIONING`
  is granted even when the organisation is disabled, so it can re-enable it;
  `ORG_ORGANISATION_OWNER`/`ORG_ORGANISATION_MEMBER` map to
  `OWNER`/`AFFILIATED`. Entry to a disabled organisation is governed by
  `state()`/the launch check, not by the authoriser's system route.
- **Q2 decision — `AuthenticationProfile` self-create.** There is no conflict.
  `getAndSyncAuthenticationProfile` → `AuthenticationProfileService.get()` (not
  found) → `create` with the planned, non-null identity UUID →
  `checkObjectCreate(profile)` → the self relationship route: the requested id
  equals the caller's own identity, so `OWNER` resolves and `CREATE` is granted
  without an existing record. The "with an enabled `AuthenticationProfile`"
  clause is not evaluated on this path; a disabled profile cannot sign in, so it
  cannot call the service. §11.1 #15 is tested normally.
- `UserProfile.enabled` is mapped `updatable = false`, mirroring
  `AuthenticationProfile.enabled`. Management of the profile is out of scope in
  this feature, so no general merge may change the flag; a later enable/disable
  feature needs a dedicated checked write path. The spec §10.3.4 `FULL` update
  scope remains recorded on the field.
- No new build step, generator, annotation processor or version change. The
  existing `sqlSchemaExport` task regenerates the build-output schema; the release
  version and migration number are owned by the build and release team. The
  attribute documentation is the technical writer's static page from the
  annotations (spec F17, §12.4), not a build phase.
- No management of data added for authorisation: no `UserProfile` create, update,
  enable/disable or leave; no owner management; no role-row management or write
  validation; no last-owner invariant; no organisation enable/disable update; no
  new API.
- The aggregate reads and hydrations are:
  - `GET /organisation?hydrate=roles` — the main entry point (supports multiple
    hydrations), returning the **organisation** with its roles. This feature adds
    `OrganisationHydration.ROLES(true, false)`; the existing per-option read level
    makes the roles hydration require `READ_FULL` (Phase 1).
  - `GET /organisation/roles` — the specific list read that loads only the
    organisation's registered role grants and returns the list (not the
    organisation), in the same list shape as `GET /organisation/settings`. It
    returns `Organisation.roles` (`FULL` read) and therefore checks `READ_FULL` on
    `Organisation`. Out of scope for this feature (future roles/access feature; it
    may also carry role-management operations later).
  - `GET /auth/roles` — the caller's effective roles in the organisation, from
    `PlatformAuthoriser.getRoles()` (presentation only; never an authorisation
    input). Out of scope; its endpoint design is for the future feature: it needs
    the organisation context and schema, so a group A `/api/auth/*` path needs an
    explicit ADR-0064/API-AND-DATABASE exception, or it is an organisation-scoped
    business endpoint carrying `X-Organisation-Id`. An unauthenticated caller is
    `401`; a signed-in caller with no organisation access (no non-`NONE`
    relationship) is `403`; `200` only when the organisation and the caller's
    profile are enabled. The return is a straight output from `getRoles()`, which
    performs the authorisation/evaluation.
  - **Settings** — `GET /organisation/settings` returns the list of settings and
    `GET /organisation?hydrate=settings` returns the organisation with its
    settings; both go through `OrganisationService.get(hydrate)`. The `settings`
    hydration option requires full read, so both check `READ_FULL`.
  No new API is added (spec F18, §6.2/§6.4): no new endpoints; the additive
  `roles` hydration and property are the only contract changes; `getRoles()` stays
  an internal presentation projection; neither `/organisation/roles` nor
  `/auth/roles` is added in this feature.

## 2 · Phases

All code is in `control-room/control-room`. No `common` project changes:
`@PermissionScope`, `@AttributeScope`, `AccessScope` and
`HydrationSecurityLevel` already exist in `common/common-core` and are used
unchanged. The role interfaces and `Role` stay in the Control Room (spec §6.2.1).

### Phase 1 — role and membership data model, hydration and schema

#### Scope

Establish the persistent model, the hydration option and the supplied-role
create path without changing permission evaluation. This phase is separate
because the entities, converters, annotations, generated schema and create
handling can be built, reviewed and tested without the authoriser rewrite.

In this phase: `Role` and `ORG_USER_ADMIN`; the role interfaces, holder type,
`OrganisationRole` and its converters; `Organisation.roles`; `UserProfile` and
its empty settings structure and placeholder repository; the in-scope attribute
annotations and the `AutoKeyedEntity.id` correction; `OrganisationHydration.ROLES`;
the supplied-role handling in `OrganisationService.create` and its
`Organisation.Repo.insertRole` mutation; and the regenerated schema.
`OrganisationService.get(hydrate)` is unchanged; adding the `ROLES(true, false)`
option makes its existing per-option read level require `READ_FULL`. No
authoriser or permission evaluation change is made.

#### Screens

None. The feature is backend-only (spec §7).

#### Frontend changes

None. No Angular component, service, route or state changes.

#### API / resource changes

No resource method, path or header changes. The additive contract is exposed in
this phase: `Organisation.roles` is a normal serialised field, so the
`Organisation` response gains `roles` (an empty collection when not hydrated)
and the generated OpenAPI `Organisation` schema and the organisation-init JSON
schema (`organisation-import.schema.json` derives from the organisation OpenAPI
document) gain the property with its empty-collection default; existing
organisation-init documents without `roles` remain valid.
`OrganisationHydration` gains `ROLES(true, false)` appended after
`IDENTITY_PROVIDERS`, with `@SerialName("roles")`, and the `@Schema` enumeration
is extended with `"roles"`; `OrganisationResources.get` is unchanged and its
query parameter binds the new value. The existing `SETTINGS` and
`IDENTITY_PROVIDERS` options are corrected from `(true, true)` to
`(true, false)`; all three are `readRequiresFull = true`,
`updateRequiresFull = false`. Updating settings/roles is the `NORMAL` update axis
(spec §10.3.1), so an organisation administrator updates them with `UPDATE` and
without `UPDATE_FULL` (which would also permit updating `Organisation.enabled`).
When `roles` is hydrated the response includes the collection.
`OrganisationService.get(hydrate)` is unchanged: it derives the read level from
the requested options (`hydrate.any { it.readRequiresFull }` → `READ_FULL`, else
`READ`) in one `checkObjectPermission` call, so adding `ROLES(true, false)` makes
the `roles` hydration require `READ_FULL` (spec §6.2.4). The Approved spec
§6.2.4 mandates the full read level and leaves the per-option update flag to the
option enum; no spec text change is made.

#### Service changes

All services keep the `SessionOperations` style. Existing methods not listed are
unchanged; no authoriser change is made in this phase.

**`OrganisationService.get(hydrate)`** — unchanged. It selects `READ_FULL` when
any requested option has `readRequiresFull`, otherwise `READ`, and makes one
`checkObjectPermission` call; `OrganisationHydration.ROLES(true, false)`
therefore makes the `roles` hydration require `READ_FULL` (spec §6.2.4).

The stateless-session collection concern is an insert-time rule only;
`get(hydrate)` loads the requested collections through `dynamicScopeFind`'s
entity graph and returns the hydrated entity, so no collection clearing or extra
treatment is needed on the load path.

**`OrganisationService.create(organisation)`** — keep the existing `CREATE`
check and timestamps; snapshot and empty all three collections before
`organisationRepository.insert`, persist each manually, and restore all three on
the object afterwards:

```kotlin
platformAuthoriser.checkObjectCreate(organisation)
    .onItem().transformToUni {
        organisation.created = now
        organisation.updated = now

        val settings = organisation.settings
        organisation.settings = mutableSetOf()
        val identityProviders = organisation.identityProviders
        organisation.identityProviders = mutableListOf()
        val roles = organisation.roles
        organisation.roles = mutableSetOf()

        val createUni = organisationRepository.insert(organisation)

        val withProviders = if (identityProviders.isNotEmpty()) {
            createUni.onItem().transformToMulti { Multi.createFrom().iterable(identityProviders) }
                .onItem().transformToUniAndConcatenate { idp ->
                    idp.created = now
                    idp.updated = now
                    addIdentityProvider(idp)
                }
                .collect().last()
        } else createUni

        val withSettings = if (settings.isNotEmpty()) {
            withProviders.onItem().transformToMulti { Multi.createFrom().iterable(settings) }
                .onItem().transformToUniAndConcatenate { setting ->
                    setting.created = organisation.created ?: now
                    setting.updated = organisation.updated ?: now
                    organisationRepository.insertSetting(organisation.id!!, setting)
                }
                .collect().last()
        } else withProviders

        val withRoles = if (roles.isNotEmpty()) {
            withSettings.onItem().transformToMulti { Multi.createFrom().iterable(roles) }
                .onItem().transformToUniAndConcatenate { role ->
                    role.created = role.created ?: organisation.created ?: now
                    role.updated = role.updated ?: organisation.updated ?: now
                    organisationRepository.insertRole(organisation.id!!, role)
                }
                .collect().last()
        } else withSettings

        withRoles.onItem().transform {
            organisation.settings = settings
            organisation.identityProviders = identityProviders
            organisation.roles = roles
            organisation
        }
    }
```

Hibernate's collection cascading is only partially implemented in a stateless
session: a populated collection left on `Organisation` at
`organisationRepository.insert` makes the insert try to load or resolve it and
fail, and treats it as rows that already exist. All three collections
(`settings`, `identityProviders`, `roles`) are snapshotted, emptied before the
insert, inserted manually (the existing settings and provider paths, and
`organisationRepository.insertRole` for roles) and restored afterwards. The same
rule applies to any collection added to the entity later: do not leave a
populated collection on the entity across `organisationRepository.insert`.

Spec §6.2.4: the returned organisation carries `identityProviders` and `roles`
(`FULL` reads), so the response relies on the caller's `READ_FULL` (the
provisioning Steward); a future self-provisioning create (the conditional `NONE`
`CREATE`, §10.2.1 footnote 1) has no `READ_FULL` and must not receive those
collections.

`OrganisationService.state()`, `getSetting`/`getSettings(keys)`,
`getIdentityProviders`/`getIdentityProvider` and `addIdentityProvider` are
unchanged; `get(hydrate)` is unchanged apart from the new `ROLES` option's
existing security-level flags. `SecurityHelpers` code is unchanged;
`databaseWarmup` already calls `Organisation.Repo.registerQueries`, where the
new native role insert is prepared.

#### Data changes

**Files and types.**

| File | Change |
| --- | --- |
| `Constants.kt` | Annotate `Role` with `@Serializable`; add `ORG_USER_ADMIN` with `@SerialName("organisation_user_admin")`; existing constants and codes unchanged. |
| `data/Entity.kt` | Add `RoleEntity<T : RoleHolderEntity>` (`var roles: MutableSet<T>`), `RoleHolderEntity` (`role`, `holderId`, `holderType`), `@Serializable enum class RoleHolderType` (`@SerialName("individual")` `INDIVIDUAL`, `@SerialName("team")` `TEAM`), `OrganisationRole`, `RoleConverter` and `RoleHolderTypeConverter`; correct `AutoKeyedEntity.id` per spec §10.3.3. |
| `data/Organisation.kt` | `Organisation` implements `RoleEntity<OrganisationRole>` and gains `roles`; add the missing/updated annotations of spec §10.3.1 and §10.3.2; add `OrganisationHydration.ROLES(true, false)`; add `UserProfile`, `UserProfileSetting`, `UserProfileSettingKey`, its converter and serialiser, and the placeholder `UserProfile.Repo` (no management methods); add the role insert query to `Organisation.Repo.registerQueries` and `Organisation.Repo.insertRole`. |
| `data/Platform.kt` | Verify `AuthenticationProfile` annotations against spec §10.3.6; no change required. |
| `data/IdentityProviderIndex` (`data/Platform.kt`) | Verify `organisationId` against spec §10.3.3; no value change. |

**`OrganisationRole` and `Organisation.roles`.** Implement the shape and mapping
of spec §6.2.2, including `@PermissionScope(Organisation::class)` on the
embeddable, `@Serializable`, `CommonCollection` inheritance, no surrogate `id`,
the grant-tuple `equals`/`hashCode` (the documented keyless `@ElementCollection`
exception), and the collection mapping on `Organisation` with the collection
table `organisation_role`, foreign key `fk_organisation_role` (no cascade),
unique `uk_organisation_role` on `(role, holder_type, holder_id)` and index
`idx_organisation_role_holder` on `(holder_type, holder_id)`. `holderId` carries
`@Serializable(with = UUIDSerializer::class)` (there is no built-in UUID
serialiser; the existing serialisable types annotate it), and `created`/`updated`
inherit the `CommonCollection` serialisers. There is exactly one converter per
enum: `RoleConverter` for `Role` and `RoleHolderTypeConverter` for
`RoleHolderType`; each resolves the stored stable code (`@SerialName`) through
the generated enum serialiser descriptor, so no second code map exists. The role
fields carry the attribute scopes of spec §10.3.5. `Organisation.roles` is a
normal serialised field (no hiding or transient annotation).

**`OrganisationHydration.ROLES` and the role insert.** In
`data/Organisation.kt`, append `@SerialName("roles")` `ROLES(true, false)` after
`IDENTITY_PROVIDERS`, correct the existing `SETTINGS` and `IDENTITY_PROVIDERS`
options from `(true, true)` to `(true, false)`, and extend the `@Schema`
enumeration with `"roles"`. All three options are `readRequiresFull = true`,
`updateRequiresFull = false`: updating settings/roles is the `NORMAL` update axis
(spec §10.3.1), so the organisation administrator needs `UPDATE` and must not
hold `UPDATE_FULL` (which would also permit updating `Organisation.enabled`).
`HydrationSecurityLevel`, the per-option flags and `AccessScope` already exist in
the baseline and are used unchanged.
`Organisation.Repo.registerQueries` prepares one native mutation alongside
`insertSettingSql`, with the existing `{h-schema}` placeholder and
dialect quoting:

```sql
INSERT INTO
    {h-schema}"organisation_role"(
        "organisation_id",
        "role",
        "holder_id",
        "holder_type",
        "created",
        "updated"
    )
VALUES(:organisationId, :role, :holderId, :holderType, :created, :updated)
```

Add `Organisation.Repo.insertRole(organisationId: UUID, role: OrganisationRole): Uni<Int>`:
it binds the migrated role code (`RoleConverter`), the holder id, the migrated
holder-type code (`RoleHolderTypeConverter`), and the entry's `created`/`updated`
fields. `registerQueries` also pre-creates the native mutation query so syntax is
checked at startup like the existing setting insert. No other mutation or query
is added; role rows are inserted only by this create-path method and test
fixtures, not by a management operation.

**`UserProfile` and `UserProfileSetting`.** Add the entity in the organisation
schema, keyed by the identity UUID (no cross-schema foreign key), implementing
`PermissibleEntity` and `SettingsEntity<UserProfileSetting>`. Mapping:

| `user_profile` column | Mapping |
| --- | --- |
| `id` | inherited `KeyedEntity.id`, UUID primary key; the identity UUID |
| `enabled` | boolean, not null, `updatable = false`; `@field:AttributeScope(read = NORMAL, update = FULL)` per spec §10.3.4 |
| `created`, `updated`, `record_version` | inherited from `KeyedEntity`; unchanged |

The `settings` element collection maps to `user_profile_setting` with
`user_profile_id` (FK `fk_user_profile_setting` to `user_profile.id`, no
cascade), `key` (converted `UserProfileSettingKey`), `value` (`TEXT`, nullable),
`created` and `updated` from `CommonCollection`, and unique
`uk_user_profile_setting` on `(user_profile_id, key)`. `UserProfileSettingKey`
mirrors `OrganisationSettingKey`'s shape (stable code, default, `encode`,
`decode`, `fromCode`, converter and serialiser) with no concrete key and a
`fromCode` that rejects every value; no locale or other key is added.
`UserProfile` equality uses `id` (CODING-STANDARDS §9), has no custom serializer
and no resource exposure in this feature. `UserProfile.Repo` is a placeholder
`RecordRepository.Reactive.CustomId<UserProfile, UUID>` with no added methods in
this phase; Phase 2 adds only the default relationship method. No `UserProfile`
row is created or managed by this feature.

**Attribute annotations.** Apply the in-scope values from spec §10.3 and verify
the values already present; use `@field:` placement for the added/changed
annotations. The restriction value applied is `AccessScope.NEVER` (spec §4.8,
§10.3) wherever a scope is `NEVER`, for example `OrganisationRole` row fields
`update = NEVER` and `clientSecret` `read = NEVER`. `AccessScope` and the
annotation definitions already exist in the baseline and are used unchanged. The
changes are the ones §10.3 identifies as missing or changed:
`Organisation.enabled` and `Organisation.roles` (§10.3.1), the
`OrganisationIdentityProvider` fields (§10.3.2), `AutoKeyedEntity.id` (§10.3.3),
`UserProfile.enabled` (§10.3.4), and `OrganisationRole.role`, `holderId` and
`holderType` (§10.3.5). `AuthenticationProfile` already matches §10.3.6;
`IdentityProviderIndex.organisationId` already matches §10.3.3. `@PermissionScope`
is added on `OrganisationRole`; `OrganisationIdentityProvider` and
`IdentityProviderIndex` already name `Organisation`; `Organisation`,
`AuthenticationProfile` and `UserProfile` govern themselves when they implement
`PermissibleEntity`. No entity is made a `PermissibleEntity` unless the spec
requires it.

**Schema and migrations.** No table is hand-authored and no application version
is changed. Run the existing
`./gradlew :control-room:control-room:sqlSchemaExport` task after the entity
changes; it regenerates the platform and organisation H2 and MariaDB scripts in
`build/generated/schema` at the current application version. The organisation
scripts gain the `organisation_role`, `user_profile` and `user_profile_setting`
tables and their keys/indexes; the platform script gains no table. Dev and test
Flyway locations already read the generated schema. The release pipeline's
version bump and copy-back are owned by the build and release team (ADR-0067).

#### Testing

- `data/EntityTest.kt` in package `ai.hamoni.control_room.data` —
  `OrganisationRoleTest`: `RoleConverter` and `RoleHolderTypeConverter`
  round-trip every stored code, including `organisation_user_admin` (the stored
  value is the stable `@SerialName` code; the enum name is used in
  `SecurityIdentity.roles`); `OrganisationRole` equality/hashCode is on the grant
  tuple. This supports spec §6.2.2 and is not a §11 scenario. No Kotlin
  serialisation test is added: applying `@SerialName`/serialisers is a one-time
  review check, not a permanent test.
- `data/OrganisationTest.kt` in package `ai.hamoni.control_room.data` —
  `UserProfileTest`: the empty key hierarchy defines no concrete key and
  `fromCode` rejects every code; a `UserProfile` row with an explicit id and
  `enabled` value persists and reads back (fixture test, matching the
  unpopulated-`UserProfile` position in spec §6.2). No management method is
  tested because none is added.
- `data/OrganisationTest.kt` — `OrganisationRolePersistenceTest`: a fixture
  inserts an `Organisation` through the repository and one `organisation_role`
  row through a test-support native insert, then reads the entity back through
  `Organisation.Repo` inside a stateless session and asserts the mapped
  `role`/`holderId`/`holderType` and the inherited timestamps. It uses no
  management service and is not a §11 scenario.
- `command/SchemaExportTest.kt` — `GeneratedOrganisationSchemaTest`: reads the
  generated `build/generated/schema/organisation/{h2,mariadb}` scripts and
  asserts, for both databases, the `organisation_role` table with
  `fk_organisation_role`, `uk_organisation_role` on
  `(role, holder_type, holder_id)`, `idx_organisation_role_holder` on
  `(holder_type, holder_id)`, and the `user_profile_setting` FK
  `fk_user_profile_setting` and unique `uk_user_profile_setting` on
  `(user_profile_id, key)`. The test task already depends on `sqlSchemaExport`;
  the platform DDL and the other platform entities stay unchanged, while
  `AutoKeyedEntity.id` gains the §10.3.3 annotation.
- `service/OrganisationServiceTest.kt` — `getHydrateOptionReadLevel` and
  `createHandlesSuppliedRoles`: `getHydrateOptionReadLevel` verifies every
  `OrganisationHydration` option (including the new `ROLES(true, false)` and the
  corrected `SETTINGS`/`IDENTITY_PROVIDERS`) has `readRequiresFull = true` and
  `updateRequiresFull = false`, and that the existing `get(hydrate)` derives one
  `checkObjectPermission` call at `READ_FULL` when any requested option has
  `readRequiresFull`, else `READ`; `createHandlesSuppliedRoles` inserts supplied
  role rows through the role mutation, restores the collection and returns the
  organisation with its `identityProviders`/`roles`. These are the Phase 1
  service checks; the full §11 scenario mapping is in §3.
- Existing persistence and service tests still pass with `roles` defaulting to an
  empty collection. The existing initialiser tests that decode `Organisation`
  JSON — `InitialisationLoaderTest` and `OrganisationInitialiserTest` — rely on
  the new `roles` property defaulting to an empty collection, so their documents
  without a `roles` field remain valid; the additive import schema property is
  optional with that default.
- Spec §11.1 #21 (annotations record the scopes): the annotation changes are
  verified against spec §10.3 in this phase's review; the generated attribute
  documentation is the technical writer's static page (spec §12.4) and no
  generator or documentation test is added.

### Phase 2 — platform authoriser and service checkpoints

#### Scope

Implement the authorisation behaviour from the Approved spec. This phase replaces
the current `PlatformAuthoriser` body (including the stale class KDoc,
`relationshipToPermissionMapping`, `getEffectivePermissionsForRelationshipToType`
and the `checkOrganisationAccess` placeholder) with the permission map and
relationship resolution and adds `getRoles()`. It does not add management
operations or APIs.

#### Screens

None. The feature is backend-only (spec §7).

#### Frontend changes

None. No Angular component, service, route or state changes.

#### API / resource changes

None. No new API, endpoint or resource method (spec F18).

#### Service changes

All services keep the `SessionOperations` style; the authoriser opens no session
of its own and performs its queries in the service's current session. Existing
methods that are not listed are unchanged.

**`Security.kt` — `PlatformAuthoriser`.** Keep the nested `Permission` and
`Relationship` enums, `getAuthenticationProfileId()`, `isCurrentUserSystem()`
and the six top-level helper families unchanged. Inject `ConfigurationService`,
`Organisation.Repo`, `AuthenticationProfile.Repo` and `UserProfile.Repo`
alongside the existing `SecurityIdentity` and `TenantResolver`; use an
`internal` constructor as required by CODING-STANDARDS §9.

The existing `relationshipToPermissionMapping` property is replaced by a
closed-world permission map built once from spec §10.2.1–§10.2.3:

```kotlin
private val permissions =
    permissionMap(
        conditionalGrants = configurationService.isMultiOrganisation &&
            configurationService.isMultiOrganisationSelfProvisioning,
    )
```

`permissionMap(conditionalGrants)` contains the `Organisation`,
`AuthenticationProfile` and `UserProfile` entries from §10.2.1, §10.2.2 and
§10.2.3, with every relationship key present (an empty set where the matrix
grants nothing), no derived grants, the conditional grants of the §10.2.1
footnotes applied when `conditionalGrants` is true, and no Team entry (§10.2.4
is design evidence only). `ConfigurationService` reads are plain property reads,
not `Uni`.

`checkObjectPermission(permission, clazz, id)` — modify the existing method in
place:

1. Keep the existing authentication guard and the null-id rule: anonymous or a
   missing `IdType` fails with `NotAuthorisedException`; a null id with a
   permission other than `CREATE` fails with `IllegalArgumentException`.
2. Call `getObjectRelationship(clazz, id)` once.
3. Replace the call to `getEffectivePermissionsForRelationshipToType` with the
   `permissions[clazz]` lookup; an unknown class is a `ServiceException`; an
   absent permission is denied with a `SecurityException` (closed-world). A
   permitted check returns `Uni.createFrom().item(Unit)` and changes no state.

**`getObjectRelationship(clazz, id)` — modified in place.** The current router is
kept; the only change is the added `UserProfile` branch:

```kotlin
private fun getObjectRelationship(clazz: KClass<out PermissibleEntity>, id: UUID?): Uni<Relationship> =
    when (clazz) {
        Organisation::class -> getObjectRelationshipOrganisation(id)

        AuthenticationProfile::class -> getObjectRelationshipAuthenticationProfile(id)

        UserProfile::class -> getObjectRelationshipUserProfile(id) // ADDED

        else -> Uni.createFrom().failure {
            ServiceException(
                ::getObjectRelationship,
                "relationship checker for '${clazz.simpleName}' is not implemented"
            )
        }
    }
```

No shared tenant parsing and no repository dispatch sits in the router.

**`getObjectRelationshipOrganisation(id)` — modified in place.** The existing
system `when` is kept, with only the tenant-scope guard added; the standard
branch keeps the existing `id == null` and tenant-scope failures and replaces
the existing `securityIdentity.roles.contains(...)` / `else -> NONE` tail with
the caller-id, UUID-pattern and repository call:

```kotlin
private fun getObjectRelationshipOrganisation(id: UUID?): Uni<Relationship> =
    if (isCurrentUserSystem()) {
        when {
            id != null && id.toString() != tenantResolver.resolveTenantId() -> Relationship.NONE // ADDED
            Role.PFM_ORGANISATION_PROVISIONING.name in securityIdentity.roles -> Relationship.STEWARD
            Role.ORG_ORGANISATION_OWNER.name in securityIdentity.roles -> Relationship.OWNER
            Role.ORG_ORGANISATION_MEMBER.name in securityIdentity.roles -> Relationship.AFFILIATED
            else -> Relationship.NONE
        }.let {
            Uni.createFrom().item(it)
        }
    } else {
        when {
            id == null -> Uni.createFrom().failure(
                ServiceException(::checkObjectPermission, "id is required for all Organisation access")
            )

            // Create will always match the tenant id as the SecurityHelpers will create a new request context.
            id.toString() != tenantResolver.resolveTenantId() -> Uni.createFrom().failure(
                SecurityException(::checkObjectPermission, "request access organisation outside of scope")
            )

            // CHANGED: replaces the previous securityIdentity.roles.contains(...) / else -> NONE tail.
            else -> {
                val tenantUuid = runCatching { UUID.fromString(tenantResolver.resolveTenantId()) }.getOrNull()
                val callerId = getAuthenticationProfileId()
                if (tenantUuid == null || callerId == null) Uni.createFrom().item(Relationship.NONE)
                else organisationRepository.relationshipToOrganisation(
                    id, callerId, tenantUuid, configurationService.defaultOrganisationId,
                )
            }
        }
    }
```

**`getObjectRelationshipAuthenticationProfile(id)` — modified in place.** The
existing system `when` shape and the standard branch's `val apId =
getAuthenticationProfileId()` / id-equality self check are kept; when the
resolved tenant is an organisation UUID the standard branch calls the
repository instead:

```kotlin
private fun getObjectRelationshipAuthenticationProfile(id: UUID?): Uni<Relationship> =
    if (isCurrentUserSystem()) {
        when {
            Role.PFM_AUTHENTICATION_PROFILE_ADMIN.name in securityIdentity.roles -> Relationship.STEWARD
            else -> Relationship.NONE
        }.let {
            Uni.createFrom().item(it)
        }
    } else {
        val apId = getAuthenticationProfileId()
        val tenantUuid = runCatching { UUID.fromString(tenantResolver.resolveTenantId()) }.getOrNull()

        when {
            apId == null -> Uni.createFrom().item(Relationship.NONE)
            tenantUuid != null -> authenticationProfileRepository.relationshipToAuthenticationProfile(
                id, apId, tenantUuid, configurationService.defaultOrganisationId,
            )
            else -> when { // existing self check kept when there is no organisation tenant
                id != null && apId == id -> Relationship.OWNER
                else -> Relationship.NONE
            }.let {
                Uni.createFrom().item(it)
            }
        }
    }
```

**`getObjectRelationshipUserProfile(id)` — new method** following the same shape
as the two existing object-specific methods (system `when`; standard caller-id
check, UUID-pattern tenant check and repository call; otherwise `NONE`):

```kotlin
private fun getObjectRelationshipUserProfile(id: UUID?): Uni<Relationship> =
    if (isCurrentUserSystem()) {
        when {
            Role.ORG_USER_ADMIN.name in securityIdentity.roles -> Relationship.STEWARD
            else -> Relationship.NONE
        }.let {
            Uni.createFrom().item(it)
        }
    } else {
        val apId = getAuthenticationProfileId()
        val tenantUuid = runCatching { UUID.fromString(tenantResolver.resolveTenantId()) }.getOrNull()
        when {
            apId == null || tenantUuid == null -> Uni.createFrom().item(Relationship.NONE)
            else -> userProfileRepository.relationshipToUserProfile(id, apId, tenantUuid)
        }
    }
```

The system branches follow spec §10.1's **System user condition** column
exactly, using `Role.*.name in securityIdentity.roles` (the identity's roles are
enum names; a user identity's `SecurityIdentity.roles` confers nothing because
the standard branches never read them):

- `Organisation`: if `id` is non-null and `id.toString() != tenant`, `NONE`
  (the check never escapes the tenant); otherwise `PFM_ORGANISATION_PROVISIONING`
  → `STEWARD`, `ORG_ORGANISATION_OWNER` → `OWNER`, `ORG_ORGANISATION_MEMBER` →
  `AFFILIATED`, else `NONE`. No database read.
- `AuthenticationProfile`: `PFM_AUTHENTICATION_PROFILE_ADMIN` → `STEWARD`, else
  `NONE`.
- `UserProfile`: `ORG_USER_ADMIN` → `STEWARD`, else `NONE`.
- A bare system identity is `NONE`; any role not named in the column is `NONE`;
  `PFM_PLATFORM_ADMIN` is `NONE`.

The system resolution follows §10.1 and the Q1 decision in §1: it maps the passed
roles only, performs no organisation-state read, grants the provisioning Steward
even on a disabled organisation, and maps passed `ORG_ORGANISATION_OWNER` /
`ORG_ORGANISATION_MEMBER` to `OWNER`/`AFFILIATED`. Entry to a disabled
organisation is governed by `state()`/the launch check. There is no
`getOrganisationState` or schema probe and no `findEnabled` read in the
authoriser.

**`getRoles()` — modified in place.** The current `FIXME` body is replaced with
the presentation-query call; it returns the empty set for a system identity,
when there is no organisation tenant (the resolved tenant id is not a UUID), or
when the caller id is missing, and otherwise maps
`Organisation.Repo.presentationRoles(callerId, tenantUuid)` as described in the
Data changes section:

```kotlin
fun getRoles(): Uni<Set<Role>> {
    if (isCurrentUserSystem()) return Uni.createFrom().item(emptySet())

    val tenantUuid = runCatching { UUID.fromString(tenantResolver.resolveTenantId()) }.getOrNull()
    val callerId = getAuthenticationProfileId()
    if (tenantUuid == null || callerId == null) return Uni.createFrom().item(emptySet())

    return organisationRepository.presentationRoles(callerId, tenantUuid)
        .onItem().transform { rows ->
            if (rows.isEmpty()) emptySet()
            else buildSet {
                add(Role.ORG_ORGANISATION_MEMBER)
                if (rows.any { it == Role.ORG_ORGANISATION_OWNER }) {
                    add(Role.ORG_ORGANISATION_OWNER)
                    add(Role.ORG_USER_ADMIN)
                }
                if (rows.any { it == Role.ORG_USER_ADMIN }) add(Role.ORG_USER_ADMIN)
            }
        }
}
```

Only when the query returns rows (organisation and caller profile both enabled)
it presents `organisation_member`, `organisation_owner` and
`organisation_user_admin` for the §10.1 conditions; `team_manager` has no
representable condition without the out-of-scope Team model and is not returned.

Remove `checkOrganisationAccess()` (no separate admission method, spec F6) and
the stale class KDoc. Update the `SecurityHelpers` KDoc only; its
`executePrivilegedRequestForOrganisation` stays `private` and unchanged in
behaviour, and the existing `ORG_*`/`PFM_*` roles at the sign-in and provisioning
call sites stay as they are.

**`OrganisationService` (`service/Organisation.kt`).**

- `state()` — unchanged (already checks `READ_FULL` and uses
  `getOrganisationState`; `getOrganisationState` stays with this service).
- `getSetting` and `getSettings(keys)` — unchanged (`READ`);
  `getIdentityProviders` and `getIdentityProvider` — unchanged (`READ_FULL`);
  `addIdentityProvider` — unchanged (`UPDATE`).
- `AuthenticationProfileService.get` — unchanged (`READ_FULL` already);
  `create` — unchanged (pre-assigned id and `CREATE` already); the self
  relationship resolves from identifier equality, so the first-sign-in create
  path works before the record exists (Q2 decision);
  `updatePersonalInformation` — unchanged: it uses the existing
  `authenticationProfileRepository.update(profile)`, the fields `enabled`,
  `issuer` and `issuerSubject` are already `updatable = false`, and no custom
  SQL or injected clock is added.
- `SecurityHelpers` — unchanged code and role call sites.
- No `UserProfileService`, no `updateEnabled`, no `addOwner`/`removeOwner`, no
  resource and no management method is added.

#### Data changes

No new tables (Phase 1 supplies them). Add the following named queries on the
entities that own them, executed by default methods on the existing repository
interfaces (CODING-STANDARDS §10). Relationship functions return only the
strongest `Relationship`; they evaluate spec §10.1's conditions, and the caller's
`UserProfile` is joined inside the query. Parameters bind `Role` and
`RoleHolderType` values through their converters, as the existing settings query
binds `OrganisationSettingKey`.

**Queries.**

`Organisation.relationship` on `Organisation` (standard Organisation route):

```sql
SELECT CASE
    WHEN :tenantId = :defaultOrganisationId
         AND EXISTS (SELECT 1 FROM Organisation o2 JOIN o2.roles r
                     WHERE o2.id = o.id
                       AND r.role = :provisioningRole
                       AND r.holderType = :individual
                       AND r.holderId = :callerId)
        THEN 'STEWARD'
    WHEN (:targetId IS NULL OR o.enabled = TRUE)
         AND EXISTS (SELECT 1 FROM Organisation o2 JOIN o2.roles r
                     WHERE o2.id = o.id
                       AND r.role = :ownerRole
                       AND r.holderType = :individual
                       AND r.holderId = :callerId)
        THEN 'OWNER'
    WHEN (:targetId IS NULL OR o.enabled = TRUE)
        THEN 'AFFILIATED'
    ELSE 'NONE'
END
FROM Organisation o
JOIN UserProfile caller ON caller.id = :callerId AND caller.enabled = TRUE
WHERE o.id = :tenantId
  AND (:targetId IS NULL OR o.id = :targetId)
```

`Organisation.presentationRoles` on `Organisation` (for `getRoles()` only):

```sql
SELECT DISTINCT r.role
FROM Organisation o
JOIN UserProfile caller ON caller.id = :callerId AND caller.enabled = TRUE
LEFT JOIN o.roles r ON r.holderType = :individual AND r.holderId = :callerId
WHERE o.id = :tenantId AND o.enabled = TRUE
```

`AuthenticationProfile.relationshipInOrganisation` on `AuthenticationProfile`
(standard AuthenticationProfile route in an organisation tenant):

```sql
SELECT CASE
    WHEN o.id = :defaultOrganisationId
         AND caller.enabled = TRUE
         AND EXISTS (SELECT 1 FROM Organisation o2 JOIN o2.roles r
                     WHERE o2.id = o.id
                       AND r.role = :authenticationProfileAdminRole
                       AND r.holderType = :individual
                       AND r.holderId = :callerId)
        THEN 'STEWARD'
    WHEN :targetId = :callerId
        THEN 'OWNER'
    WHEN o.enabled = TRUE
         AND caller.enabled = TRUE
         AND targetProfile.id IS NOT NULL
         AND targetUserProfile.id IS NOT NULL
         AND targetUserProfile.enabled = TRUE
        THEN 'AFFILIATED'
    ELSE 'NONE'
END
FROM Organisation o
LEFT JOIN UserProfile caller ON caller.id = :callerId
LEFT JOIN AuthenticationProfile targetProfile ON targetProfile.id = :targetId
LEFT JOIN UserProfile targetUserProfile ON targetUserProfile.id = :targetId
WHERE o.id = :tenantId
```

**AuthenticationProfile self route when there is no organisation tenant.** When
the resolved tenant id is not a UUID there is no organisation tenant, so the
authoriser's `getObjectRelationshipAuthenticationProfile` performs the self
check directly, without a query: `OWNER` when the requested id equals the
caller's own identity, otherwise `NONE`, without requiring the target row. This
is the Q2 decision: the first-sign-in create path checks the caller's own id
before the record exists. The `AuthenticationProfile` target row is not read on
this route.

`UserProfile.relationship` on `UserProfile` (standard UserProfile route):

```sql
SELECT CASE
    WHEN o.enabled = TRUE
         AND EXISTS (SELECT 1 FROM Organisation o2 JOIN o2.roles r
                     WHERE o2.id = o.id
                       AND r.holderType = :individual
                       AND r.holderId = :callerId
                       AND (r.role = :ownerRole OR r.role = :userAdminRole))
        THEN 'STEWARD'
    WHEN o.enabled = TRUE
         AND caller.id = :targetId
        THEN 'OWNER'
    ELSE 'NONE'
END
FROM Organisation o
JOIN UserProfile caller ON caller.id = :callerId AND caller.enabled = TRUE
WHERE o.id = :tenantId
```

**Repository default methods.**

| Repository · method | Query / behaviour | Binds | Returns |
| --- | --- | --- | --- |
| `Organisation.Repo.relationshipToOrganisation(id: UUID?, callerId: UUID, tenantId: UUID, defaultOrganisationId: UUID)` | `Organisation.relationship`; maps the single result code to `Relationship`, or `NONE` when there is no row | `targetId`, `callerId`, `tenantId`, `defaultOrganisationId`, `provisioningRole = PFM_ORGANISATION_PROVISIONING`, `ownerRole = ORG_ORGANISATION_OWNER`, `individual = INDIVIDUAL` | `Uni<Relationship>` |
| `AuthenticationProfile.Repo.relationshipToAuthenticationProfile(id: UUID?, callerId: UUID, tenantId: UUID, defaultOrganisationId: UUID)` | Runs `AuthenticationProfile.relationshipInOrganisation`; one query per organisation check. The self-without-organisation-tenant branch is decided in `getObjectRelationshipAuthenticationProfile` and does not call this repository method. | `targetId`, `callerId`, `tenantId`, `defaultOrganisationId`, `authenticationProfileAdminRole = PFM_AUTHENTICATION_PROFILE_ADMIN`, `individual` | `Uni<Relationship>` |
| `UserProfile.Repo.relationshipToUserProfile(id: UUID?, callerId: UUID, tenantId: UUID)` | `UserProfile.relationship`; `UserProfile.Repo` is the placeholder and contains only this default relationship method (no management methods) | `targetId`, `callerId`, `tenantId`, `ownerRole`, `userAdminRole = ORG_USER_ADMIN`, `individual` | `Uni<Relationship>` |
| `Organisation.Repo.presentationRoles(callerId: UUID, tenantId: UUID)` | `Organisation.presentationRoles`; maps the role rows in `PlatformAuthoriser.getRoles()` | `callerId`, `tenantId`, `individual` | `Uni<List<Role>>` (the query returns no rows when the organisation or caller profile is not enabled; a left-join row may carry a null role and is treated as membership only) |

The query rows encode spec §10.1 only: the conditions are not repeated in
Kotlin, except mapping the returned relationship code and applying the closed-world
map. The `AuthenticationProfile` self `OWNER` branch is an identifier equality
(`:targetId = :callerId`) with no target-row requirement, so the first-sign-in
create path works before the record exists (Q2 decision); when there is no
organisation tenant (the resolved tenant id is not a UUID) the self route has no
join query. `UserProfile` standard relationship queries are not run when the
resolved tenant is not an organisation UUID or the caller id is missing;
`Organisation` standard queries are not run when the resolved tenant is not an
organisation UUID. `team` holder rows are never matched because every holder
subquery binds `INDIVIDUAL`. The `AuthenticationProfile.relationshipInOrganisation`
query reads the platform entity in the tenant-schema context, relying on the
single persistence unit (ADR-0066).

#### Testing

**Test support (`src/test/kotlin/ai/hamoni/control_room/Base.kt`).**

- Extend `@TestSecurityRoles` with `val id: String = ""`; when non-blank, add
  `ID_ATTRIBUTE_ID = UUID.fromString(id)` to the built identity so standard-user
  tests can set the caller identity.
- Fix the test system-identity marker: add the original principal
  (`identity.principal`) as `ID_ATTRIBUTE_ON_BEHALF_OF`, so
  `isCurrentUserSystem()` is true for a `SYSTEM` test identity as it is for the
  production system identity.
- Extend `resetData()` to delete the new tables in foreign-key order:
  `organisation_role`, `organisation_identity_provider`, `organisation_setting`,
  `user_profile_setting`, `user_profile`, `organisation` in the organisation
  schema; and correct the platform index table name from
  `identity_provider_index` to the entity's `idpindex`.
- Add fixture helpers that insert an organisation (enabled or disabled), a
  `UserProfile` row with explicit id/enabled, an `OrganisationRole` row, and an
  `AuthenticationProfile` row in stateless transactions, and a helper for a
  second organisation schema where the cross-organisation scenario needs it.
  Fixtures use the repositories and native insert only for test setup; no
  management service is used or added. The unpopulated `UserProfile` is
  fixture-only, as spec §6.2 requires.

**Tests.** The test map and scenario traceability are in §3. In this phase the
new tests are in `SecurityTest.kt` (`PlatformAuthoriserTest`),
`service/OrganisationServiceTest.kt` (`OrganisationServiceTest`, for the state
and settings checkpoints) and `service/PlatformTest.kt`
(`AuthenticationProfileServiceTest`). Tests cover the positive and negative
scenarios of spec §11; the Q1 and Q2 readings are recorded as decisions in §1
and require no blocked scenario. The `createOrganisation` caller-entitlement gap
is a non-test (spec §11.2 #11, spec §12.2 I2). No test exercises an out-of-scope
management operation.

## 3 · Overall testing

All scenario references use the **document order of the bullets in spec §11.1
and §11.2** (`§11.1 #n` / `§11.2 #n`); the spec text is the authority. Tests run
at the layer they belong to (CODING-STANDARDS §16): repository-backed service
and authoriser tests use `@QuarkusTest` with `WithDatabaseProfile` and
`UniAsserter`; `@TestSecurity` is on every test, with `@TestSecurityRoles` for a
Hamoni identity.

| Scenario | Test(s) | Phase | Implementation note |
| --- | --- | --- | --- |
| §11.1 #1 | `PlatformAuthoriserTest.stewardGrants` | 2 | — |
| §11.1 #2 | `PlatformAuthoriserTest.ownerGrants`, `selfAuthenticationProfileCreate` | 2 | — |
| §11.1 #3 | `PlatformAuthoriserTest.affiliatedReadOnly` | 2 | — |
| §11.1 #4 | `PlatformAuthoriserTest.createWithNullIdentifier` | 2 | Conditional grant flags from the test profile. |
| §11.1 #5 | `PlatformAuthoriserTest.permittedCheckReturnsUnitAndKeepsState` | 2 | — |
| §11.1 #6 | `PlatformAuthoriserTest.ownerRowResolvesOwner`, `OrganisationServiceTest.ownerRoleGrantChecks` | 2 | — |
| §11.1 #7 | `PlatformAuthoriserTest.systemProvisioningStewardGrants` | 2 | — |
| §11.1 #8 | `PlatformAuthoriserTest.defaultOrganisationPlatformRow`, `teamHeldOwnerRowDoesNotResolve` | 2 | — |
| §11.1 #9 | `PlatformAuthoriserTest.platformAdminRowOnlyInDefaultTenant` | 2 | — |
| §11.1 #10 | `AuthenticationProfileServiceTest.getRequiresReadFull`, `updatePersonalInformationWritesOnlyNormalFields` | 2 | — |
| §11.1 #11 | `OrganisationServiceTest.settingsHydrationRequiresReadFull`, `getSettingRequiresRead`, `getSettingsKeysRequiresRead` | 2 | The settings hydration option requires full read; `getSetting`/`getSettings(keys)` stay `READ`. |
| §11.1 #12 | `PlatformAuthoriserTest.systemSignInReads`, `PlatformAuthoriserTest.systemStateRead` | 2 | `ORG_ORGANISATION_OWNER` covers provider reads at `READ_FULL`; `ORG_ORGANISATION_MEMBER` covers `getSettings(keys)` at `READ`; `state()` is `READ_FULL`. |
| §11.1 #13 | `PlatformAuthoriserTest.bareSystemIdentityDenied`, `systemRoleMapping` | 2 | — |
| §11.1 #14 | `SecurityHelpersTest.createOrganisationFlow` | 2 | The caller-entitlement part is a non-test (§11.2 #11). |
| §11.1 #15 | `AuthenticationProfileServiceTest.firstSignInCreatesProfile`, `updatePersonalInformationWritesOnlyNormalFields` | 2 | The self relationship resolves from identifier equality before the record exists (Q2 decision). |
| §11.1 #16 | `PlatformAuthoriserTest.userProfileSelfOwner`, `userProfileStewardAllGrants`, `systemUserAdmin`, `teamHeldUserAdminRowDoesNotResolve`, `userAdminScopedToOrganisation` | 2 | — |
| §11.1 #17 | `OrganisationServiceTest.getHydrateOptionReadLevel` (Phase 1), `stateRequiresReadFull` (Phase 2) | 1 / 2 | Every option has `readRequiresFull = true` and `updateRequiresFull = false`; the existing `get(hydrate)` uses one `checkObjectPermission` at `READ_FULL` when any option has `readRequiresFull`, else `READ`; `ROLES(true, false)` is added in Phase 1. |
| §11.1 #18 | `PlatformAuthoriserTest.disabledOrganisation`, `personProvisioningStewardOnDisabledOrganisation` | 2 | Person Owner/Affiliated deny; the system provisioning Steward remains; the §10.1 system-user conditions carry no enabled-organisation condition. |
| §11.1 #19 | `OrganisationServiceTest.affiliatedSettingsPermissions` | 2 | Affiliated passes `getSetting`/`getSettings(keys)` at `READ` and fails `READ_FULL`. |
| §11.1 #20 | `PlatformAuthoriserTest.disabledProfileResolvesNone` | 2 | — |
| §11.1 #21 | Phase 1 review of annotation changes against §10.3; technical writer's static page | 1 | No generator or documentation test is in scope (F17, §12.4). |
| §11.2 #1 | `PlatformAuthoriserTest.nonePrincipalDenied` | 2 | — |
| §11.2 #2 | `PlatformAuthoriserTest.affiliatedReadOnly` | 2 | — |
| §11.2 #3 | `PlatformAuthoriserTest.absentPermissionDenied` | 2 | — |
| §11.2 #4 | `PlatformAuthoriserTest.nullIdentifierNonCreateRejected` | 2 | — |
| §11.2 #5 | `PlatformAuthoriserTest.failedCheckReturnsSecurityException` | 2 | — |
| §11.2 #6 | `PlatformAuthoriserTest.teamHeldOwnerRowDoesNotResolve`, `teamHeldUserAdminRowDoesNotResolve` | 2 | Team holder rows are filtered out of every relationship query. |
| §11.2 #7 | `PlatformAuthoriserTest.userAdminScopedToOrganisation` | 2 | Needs the second-schema fixture (risk R4). |
| §11.2 #8 | `PlatformAuthoriserTest.nonDefaultOrganisationPlatformRowInert` | 2 | — |
| §11.2 #9 | `PlatformAuthoriserTest.bareSystemIdentityDenied`, `systemProvisioningStewardGrants` | 2 | — |
| §11.2 #10 | `PlatformAuthoriserTest.systemRoleTenantScoped` | 2 | — |
| §11.2 #11 | None — known gap (spec §12.2 I2) | — | Non-test; `createOrganisation` remains `internal` with its tracked `TODO`. |
| §11.2 #12 | `PlatformAuthoriserTest.platformAdminRowOnlyInDefaultTenant` | 2 | F19/F20: no disable/delete operation exists to test. |
| §11.2 #13 | `PlatformAuthoriserTest.noOrganisationTenantNoPlatformRole` | 2 | No organisation tenant (resolved tenant not a UUID): the default organisation's rows are not read and no organisation-context query runs; no API-group check is performed. |
| §11.2 #14 | `PlatformAuthoriserTest.selfOwnerCannotCreateForAnotherIdentity` | 2 | — |
| §11.2 #15 | `PlatformAuthoriserTest.stewardPassesDisabledMemberProfile` | 2 | Permission checks only; no management operation. |
| §11.2 #16 | `PlatformAuthoriserTest.personProvisioningStewardOnDisabledOrganisation` | 2 | — |
| §11.2 #17 | `PlatformAuthoriserTest.agentIdentityResolvesNone`, `userIdentityRolesInert` | 2 | — |
| §11.2 #18 | `PlatformAuthoriserTest.systemMemberDeniedReadFull`, `systemOwnerDeniedCreateDelete` | 2 | — |
| §11.2 #19 | `PlatformAuthoriserTest.systemPassedOrganisationRoles` | 2 | — |
| §11.2 #20 | `PlatformAuthoriserTest.disabledOrganisation`, `systemProvisioningStewardGrants` | 2 | Person Owner/Affiliated deny; the system provisioning Steward remains; the §10.1 system-user conditions carry no enabled-organisation condition. |
| §11.2 #21 | `PlatformAuthoriserTest.disabledProfileResolvesNone` | 2 | — |

**Supporting tests not in §11.** Phase 1: `OrganisationRoleTest` (converter code
mapping and grant-tuple equality), `UserProfileTest` (empty settings key
structure and fixture persistence), `OrganisationRolePersistenceTest`,
`GeneratedOrganisationSchemaTest`, `OrganisationServiceTest.getHydrateOptionReadLevel`
and `OrganisationServiceTest.createHandlesSuppliedRoles`. Phase 2: the
conditional-grant composition test for §10.2.1 footnotes with the test profile's
multi-organisation/self-provisioning flags. These map to spec §6.2, §6.2.2,
§10.2.1 and §10.3, not to a §11 scenario.

**Cross-phase checks.** Phase 1 leaves all existing tests passing and its
generated schema contains the new organisation tables; Phase 2 runs the full
`./gradlew :control-room:control-room:test` including the existing resource and
service tests (`AuthResourcesTest`, `OrganisationServiceDataTest`) with no
endpoint regression. The tests do not call any out-of-scope management operation,
and the unpopulated `UserProfile` cases use fixtures only.

## 4 · Risks, issues and open questions

### 4.1 Risks

| # | Risk | Impact if it occurs | Probability | Impact |
| --- | --- | --- | --- | --- |
| R1 | The cross-schema entity joins in `AuthenticationProfile.relationshipInOrganisation` (platform `AuthenticationProfile` with tenant `Organisation`/`UserProfile`) may be rejected or translate unexpectedly under Hibernate Reactive with the tenant schema placeholder. | The authentication-profile relationship query fails at startup or in a request; tests fail. | Medium | High |
| R2 | Named queries returning a scalar `CASE` string and binding converted `Role`/`RoleHolderType` parameters could fail Hibernate query validation on a dialect/version. | Query cannot be created; the authoriser cannot resolve the relationship. | Low | High |
| R3 | Fixing the test `ID_ATTRIBUTE_ON_BEHALF_OF` to a `Principal` moves existing service tests from the legacy standard branch to the system branch; any existing test that relied on the old path could change outcome. | Existing tests fail or need fixture adjustment before Phase 2 is green. | Medium | Medium |
| R4 | Scenario §11.2 #7 needs a second organisation schema in tests; `WithDatabaseProfile` migrates only the default organisation, so the test fixture must create and migrate a second schema. | Cross-organisation coverage is missing or the fixture is complex/slow. | Medium | Medium |
| R5 | Regenerating the schema at the current application version overwrites the build-output `V1.0.0` script; if a release classpath already carries a `V1.0.0` migration, Flyway rejects the duplicate version until the build and release team advances the version (ADR-0067). | Release build cannot apply the generated migration until the version is bumped by the owning team. | Medium | Medium |

### 4.2 Issues

| # | Issue | Impact | Rating |
| --- | --- | --- | --- |
| I1 | At baseline the test augmentor sets `ID_ATTRIBUTE_ON_BEHALF_OF` to a `SecurityIdentity` rather than a `Principal`, so `isCurrentUserSystem()` is false for `@TestSecurityRoles` system identities; existing tests pass only because the legacy authoriser's standard branch reads `SecurityIdentity.roles`. Phase 1/2 test support must fix the marker. | System tests take the standard branch and fail once the standard branch stops reading `SecurityIdentity.roles`. | Medium |
| I2 | At baseline `ControlRoomTest.resetData()` names the platform index table `identity_provider_index`, while the entity table is `idpindex`; its cleanup is silently skipped. Phase 2 test support fixes the name while adding the new tables. | Stale platform index rows may leak between tests once tests assert relationship rows. | Low |

### 4.3 Open questions

None.

## 5 · Architecture review record

The architect's feedback on this approach that the BA did not take, with the
resolution, so a re-review does not loop. Do not record feedback that was
accepted. If the requirement changes and an entry is no longer relevant, remove
it.

| Architect feedback | Resolution |
| --- | --- |
