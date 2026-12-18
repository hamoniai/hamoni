# Implementation approach — Platform authorisation model

| Field | Value |
| --- | --- |
| Feature | `0001` — Platform authorisation model |
| Spec | `specs/0001-Platform authorisation model-spec.md` |
| Baseline | `d121a521d00aba03e9119c0f8ff4b1886032cc2a` |
| State | Phase 1 built |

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
| 2026-12-17 14:13 | Approved | Tim Hurman <tim.hurman@hamoni.ai> |
| 2026-12-18 | Not built | Build Lead |
| 2026-12-18 | Phase 1 built | Build Lead |

This approach is written from the **Approved** spec. The spec's last status-log
row is **Approved 2026-12-17 10:36** by Tim Hurman <tim.hurman@hamoni.ai>; it is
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
requested object's repository, passing the requested object identifier, the
caller identity id and the configured default organisation id; the current
tenant schema is resolved by Hibernate, not passed as an argument. The caller's
`UserProfile` is a join condition inside that repository query, never loaded by
the authoriser and never passed as an entity. The repository query evaluates the
Standard user condition column and returns only the strongest relationship.
There is no facts bag, no per-relationship-check `getOrganisationState` or
`INFORMATION_SCHEMA` probe, and no cache; `getRoles()` makes one initial
`getOrganisationState` organisation-validity call before its role query.
`OrganisationService.state()` keeps `getOrganisationState` for the provisioning
and sign-in paths.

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
  Phase 2 adds only the default `evaluateRelationship`), and the
  authorisation queries read only `UserProfile.id`/`enabled`, never the settings
  collection. When a later feature reads the user-profile settings (for example
  the profile/preferences feature or the locale key following ADR-0062), it adds
  a `UserProfileHydration` enum and a `dynamicScopeFind` entity-graph method on
  `UserProfile.Repo`, mirroring `Organisation`/`AuthenticationProfile`; the
  settings hydration option's security level follows the `UserProfile.settings`
  scopes (`read = FULL`, `update = NORMAL`, spec §10.3.4).
- `OrganisationService.create` handles a supplied `roles` collection on the same
  rule as `settings` and `identityProviders`: every collection is snapshotted,
  emptied before `organisationRepository.insert`, persisted manually (the existing
  settings/provider paths; `organisationRepository.insertRole` for roles) and
  restored afterwards. Role rows are inserted through a native mutation
  registered alongside `insertSettingSql`; no injected clock or custom timestamp
  is introduced (Hibernate timestamps and the existing `Instant.now()` in
  `create` remain). This supplied-role handling and `insertRole` native mutation
  are the create-side persistence for the new `Organisation.roles` aggregate
  collection, mirroring settings/identityProviders because a populated
  `@ElementCollection` cannot ride through the stateless insert; they are not
  role management, assignment or revocation, add no role-management API, and role
  management remains out of scope.
- `getRoles()` is the presentation projection of the effective-role column of
  spec §10.1: it makes one initial `Organisation.Repo.getOrganisationState`
  gate and then one `Organisation.Repo.getRolesHeld(identityId,
  defaultOrganisationId)` query. Only `OrganisationState.ACTIVE` proceeds;
  every denial/no-access path (system identity, root/no-organisation tenant,
  missing caller id, any non-`ACTIVE` state, a failed state lookup and an empty
  `getRolesHeld` result) returns a failed `Uni` carrying the common
  `ai.hamoni.common.core.exception.SecurityException(::getRoles,
  "organisation access denied")`, which the existing security exception mapper
  renders as HTTP `403`, and `getRoles()` never returns an empty set. A failed
  `getOrganisationState` lookup or a `DISABLED`/`ERROR` state logs a loud
  warning through JBoss Logging while `NOT_CREATED`/`NOT_INITIALISED` fail
  silently, and the response never exposes the state distinction. It presents
  `organisation_owner`, `organisation_member`, `organisation_user_admin`
  (including for an active organisation owner) and the two PFM effective roles
  `organisation_provisioning` (`PFM_ORGANISATION_PROVISIONING`) and
  `authentication_profile_admin` (`PFM_AUTHENTICATION_PROFILE_ADMIN`) when their
  present §10.1 conditions hold (default organisation, enabled organisation,
  enabled caller `UserProfile`, individual holder). It has no `Team` condition
  because the Team model and Team role table are out of scope and design
  evidence only, and no dead `team_manager` branch is added (§10.1, §10.2.4).
- **System identity and a disabled organisation.** The system route maps the
  passed `SecurityIdentity.roles` only and performs no organisation-state read,
  consistent with spec §10.1 (and the corrected §6.2.4/§11).
  `PFM_ORGANISATION_PROVISIONING` is granted even when the organisation is
  disabled, so it can read `state()` and re-enable it;
  `ORG_ORGANISATION_OWNER`/`ORG_ORGANISATION_MEMBER` map to
  `OWNER`/`AFFILIATED`. By contrast, the standard-user Steward, Owner and
  Affiliated relationships require an enabled organisation (the standard Steward
  requires an enabled default organisation, F14), so a person holding
  `PFM_ORGANISATION_PROVISIONING` or `PFM_AUTHENTICATION_PROFILE_ADMIN` in a
  disabled default organisation resolves `NONE`. Entry to a disabled organisation
  is governed by `state()`/the launch check, not by the authoriser's system route.
- **Cross-organisation provisioning is future and undecided.** A system use of
  the passed `PFM_ORGANISATION_PROVISIONING` role may target any organisation,
  while a real user can hold the role only in the default organisation; this
  feature does not decide how services managing other organisations execute
  against the target organisation and assumes no privileged-request model for it
  (spec §4.6, §12.4).
- **`AuthenticationProfile` self-`OWNER` precedence.** The `AuthenticationProfile`
  `OWNER` relationship is the caller's own record (identifier equality) and
  carries no disabled-profile condition: the platform ban is enforced at sign-in,
  and the claim sync refreshes personal information first. The self-create path
  still works via id equality before the record exists; §11.1 #15 is tested
  normally, and a disabled `AuthenticationProfile` still resolves `OWNER` on its
  own record (§11.1 #22). The Approved spec does not state precedence for a self
  caller who also holds `PFM_AUTHENTICATION_PROFILE_ADMIN`: `AuthenticationProfile.Repo.evaluateRelationship`
  evaluates both `OWNER` and `STEWARD` independently in one aggregate and returns
  the highest relationship, so `STEWARD` wins over self-`OWNER` in the default
  organisation; the query resolves self `OWNER` for a default-organisation caller
  even when the default organisation or the caller's `UserProfile` is disabled
  (the §10.1 Owner row carries no enabled condition; §11.1 #24 covers a disabled
  caller `UserProfile`), and outside the default organisation no query runs and
  in-memory id equality resolves `OWNER`/`NONE`.
- **Standard Organisation null-identifier behaviour.** The standard `Organisation`
  branch deliberately retains the existing `id == null` failure:
  `OrganisationService.create` always sets
  `organisation.id = UUID.fromString(tenantResolver.resolveTenantId())` before
  `checkObjectCreate`, so an Organisation creation always knows its identifier;
  the spec §4.4 “identifier may be null” rule applies to creation paths whose
  identifier is not known. No existing failure is changed.
- **Performance and happy-path ordering.** These relationship methods are called
  frequently, so the builder optimises the condition/branch order for each
  method's likely happy path; the pseudocode condition ordering shown in this
  approach is illustrative, and the developer resolves the real-build ordering.
  In general the happy path is a non-default organisation with a non-null id
  (null ids are the create/delete cases). For `getObjectRelationshipUserProfile`
  the happy path is that both the caller and target `UserProfile` rows exist in
  the same organisation; it is not yet known whether `OWNER` or `AFFILIATED`
  will be the more frequent outcome, and if teams use this relationship for
  membership resolution, `AFFILIATED` outcomes will likely dominate `OWNER`. The
  build makes a best guess for now and revisits this using cache statistics when
  caching is introduced (caching itself remains out of scope for this feature).
  The SQL query's `CASE` branch order encodes relationship precedence
  (`STEWARD > OWNER > AFFILIATED`); the developer must not reorder branches in a
  way that changes the result. Optimisation may be applied only to guard/predicate
  ordering that preserves the same semantics and to the in-memory guard ordering.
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
    `401`; a signed-in caller with no organisation access fails `getRoles()`
    with the common `SecurityException`, which the existing security exception
    mapper renders directly as `403`; `200` only when the organisation and the
    caller's profile are enabled. The return is a straight output from
    `getRoles()`, which performs the authorisation/evaluation; the endpoint does
    not map an empty set to `403`.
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
option makes its existing per-option read level require `READ_FULL`.

The supplied-role handling and `insertRole` native mutation are the create-side
persistence for the new `Organisation.roles` aggregate collection (mirroring
settings/identityProviders, and needed because a populated `@ElementCollection`
cannot ride through the stateless insert). They are not role management,
assignment or revocation, add no role-management API, and role management remains
out of scope. No authoriser or permission evaluation change is made.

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

The `settings` element collection carries
`@field:AttributeScope(read = AccessScope.FULL, update = AccessScope.NORMAL)` per
spec §10.3.4 and maps to `user_profile_setting` with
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
`UserProfile.enabled` and `UserProfile.settings`
(`read = AccessScope.FULL`, `update = AccessScope.NORMAL`, §10.3.4), and
`OrganisationRole.role`, `holderId` and `holderType` (§10.3.5).
`AuthenticationProfile` already matches §10.3.6;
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
  verified against spec §10.3 in this phase's review, including
  `UserProfile.settings` (`read = FULL`, `update = NORMAL`); the generated
  attribute documentation is the technical writer's static page (spec §12.4) and
  no generator or documentation test is added.

### Phase 2 — platform authoriser and service checkpoints

#### Scope

Implement the authorisation behaviour from the Approved spec. This phase updates
the current `PlatformAuthoriser` body: keeps and augments
`relationshipToPermissionMapping` and keeps
`getEffectivePermissionsForRelationshipToType`, replaces the stale class KDoc and
the `checkOrganisationAccess` placeholder with the relationship resolution, and
adds `getRoles()`. It does not add management operations or APIs.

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

##### PlatformAuthoriser (`Security.kt`)

###### Constructor, enums and helpers

Keep the nested `Permission` and
`Relationship` enums, `getAuthenticationProfileId()`, `isCurrentUserSystem()`
and the six top-level helper families unchanged. Current code already injects
`ConfigurationService` and already has the `defaultOrganisationId` field and
`private val relationshipToPermissionMapping`; keep them. The current `@Inject`
constructor (not `internal`) is changed to `internal` per CODING-STANDARDS §9
when the `Organisation.Repo`, `AuthenticationProfile.Repo` and
`UserProfile.Repo` repository injections are added alongside the already-present
`ConfigurationService`, `SecurityIdentity` and `TenantResolver`.

The existing field is:

```kotlin
private val defaultOrganisationId: String = configurationService.defaultOrganisationId.toString()
```

The default-organisation tenant decision compares
`tenantResolver.resolveTenantId() == defaultOrganisationId` directly: no helper
method, no UUID parsing/try-catch and no `PLATFORM_SCHEMA` comparison.

###### Permission map

The existing `private val relationshipToPermissionMapping:
Map<KClass<out PermissibleEntity>, Map<Relationship, Set<Permission>>>` property
is kept and updated in place; no separate map or builder is introduced. Its
shape is the existing map keyed by the `PermissibleEntity` type, then by all
four `Relationship` keys, then by the permission set:

```kotlin
private val relationshipToPermissionMapping: Map<KClass<out PermissibleEntity>, Map<Relationship, Set<Permission>>> =
    mapOf(
        Organisation::class to mapOf(
            Relationship.STEWARD to /* §10.2.1 row */,
            Relationship.OWNER to /* §10.2.1 row, with conditional DELETE added at load time */,
            Relationship.AFFILIATED to /* §10.2.1 row */,
            Relationship.NONE to /* §10.2.1 row, with conditional CREATE added at load time */,
        ),
        AuthenticationProfile::class to mapOf(/* four relationship keys, AFFILIATED is emptySet(), §10.2.2 rows */),
        UserProfile::class to mapOf(/* four relationship keys, §10.2.3 rows */),
    )
```

It has entries for `Organisation`, `AuthenticationProfile` and `UserProfile`,
each with all four relationship keys present (`STEWARD`, `OWNER`, `AFFILIATED`,
`NONE`). `Organisation`'s §10.2.1 conditional grants — `CREATE` for `NONE` and
`DELETE` for `OWNER` — are applied once at load/bean construction from the
injected `ConfigurationService` using plain property reads
(`isMultiOrganisation && isMultiOrganisationSelfProvisioning`), not per check;
the other rows are the §10.2.2 and §10.2.3 sets. The existing
`AuthenticationProfile` `Relationship.AFFILIATED to setOf(Permission.READ)`
entry is removed and becomes `emptySet()` per spec §10.2.2 (no `AFFILIATED`
grants; there is no `AuthenticationProfile` `AFFILIATED` relationship per
§10.1). Sets are closed-world (an absent permission is absent; no grant implies
another), `emptySet()` is used where the matrix grants nothing, and no Team
entry is added (§10.2.4 is design evidence only). `ConfigurationService` reads
are plain property reads, not `Uni`.

###### `checkObjectPermission`

`checkObjectPermission(permission, clazz, id)` — modify the existing method in
place:

1. Keep the existing authentication guard and the null-id rule: anonymous or a
   missing `IdType` fails with `NotAuthorisedException`; a null id with a
   permission other than `CREATE` fails with `IllegalArgumentException`.
2. Call `getObjectRelationship(clazz, id)` once.
3. Keep `getEffectivePermissionsForRelationshipToType(clazz, relationship)` as
   the lookup call: it is the dynamic permissions seam (later team settings can
   augment the base set) and retains its unknown-class `ServiceException`; the
   permission map is the base set it reads. An absent permission is denied with
   a `SecurityException` (closed-world). A permitted check returns
   `Uni.createFrom().item(Unit)` and changes no state.

###### `getObjectRelationship(clazz, id)` — modified in place

`getObjectRelationship(clazz, id)` — modified in place. The current router is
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

No shared tenant parsing and no repository dispatch sits in the router. The
system branches of the three object-specific methods follow spec §10.1's
system-user condition column exactly, using `Role.*.name in
securityIdentity.roles`: a bare system identity, any role outside the column
(including `PFM_PLATFORM_ADMIN`) and a user identity's `SecurityIdentity.roles`
confer `NONE`.

###### `getObjectRelationshipOrganisation(id)` — modified in place

The existing
system `when` is kept, with only the tenant-scope guard added; the standard
branch keeps the existing `id == null` and tenant-scope failures and replaces
the existing `securityIdentity.roles.contains(...)` / `else -> NONE` tail with
the caller-id and repository call:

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
                val callerId = getAuthenticationProfileId()
                if (callerId == null) Uni.createFrom().item(Relationship.NONE)
                else organisationRepository.evaluateRelationship(
                    id, callerId, configurationService.defaultOrganisationId,
                )
            }
        }
    }
```

###### `getObjectRelationshipAuthenticationProfile(id)` — modified in place

The existing system `when` shape is kept. The standard branch compares
`tenantResolver.resolveTenantId() == defaultOrganisationId` directly against the
`PlatformAuthoriser.defaultOrganisationId` string field: no helper method, no
UUID parsing/try-catch and no `PLATFORM_SCHEMA` comparison.

The standard branch is replaced with the settled tenant-first flow. `OWNER`
uses the derived id and issuer/subject are never read or passed. In the default
organisation tenant (`tenantResolver.resolveTenantId() == defaultOrganisationId`)
with `apId != null`, it returns
`authenticationProfileRepository.evaluateRelationship(id, apId,
configurationService.defaultOrganisationId)` directly: the repository query
evaluates both `OWNER` (computed from `objectId`/`identityId`) and `STEWARD`
independently and returns `STEWARD` when both hold, so the repository result is
authoritative for both relationships. In any other tenant (platform schema or
non-default organisation) no query runs and in-memory identifier equality
(`id != null && id == apId`) gives `OWNER`, else `NONE`. The `apId == null`
guard is first, so `apId != null` is implicit in the default-tenant branch.
There is no `AFFILIATED` result:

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
        when {
          tenantResolver.resolveTenantId() == defaultOrganisationId && id != null && apId != null -> authenticationProfileRepository.evaluateRelationship(
            id, apId, configurationService.defaultOrganisationId,
          )
          
          id != null && apId == id -> Uni.createFrom().item(Relationship.OWNER)
          else -> Uni.createFrom().item(Relationship.NONE)
        }
    }
```

###### `getObjectRelationshipUserProfile(id)` — new method

New method following the same shape
as the two existing object-specific methods (system `when`; standard caller-id
and root/no-organisation-tenant guards; repository call; otherwise `NONE`). The
repository query is never invoked in the platform/root/no-organisation tenant
(its tables exist only in an organisation schema), and that branch resolves
`NONE`. The repository's standard relationship covers `STEWARD`, `OWNER` (self,
enabled caller profile, enabled organisation) and `AFFILIATED` (enabled target,
enabled caller, enabled organisation) per spec §10.1. Per the §1 performance
note, the likely happy path for this method is both the caller and target
`UserProfile` rows existing in the same organisation; the branch ordering shown
below is illustrative pseudocode and the developer resolves the real-build
ordering (optimisation must preserve semantics, including the query's
`CASE` branch precedence):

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
        val tenant = tenantResolver.resolveTenantId()
        when {
            apId == null -> Uni.createFrom().item(Relationship.NONE)
            tenantResolver.isRoot(tenant) -> Uni.createFrom().item(Relationship.NONE)
            else -> userProfileRepository.evaluateRelationship(
                id, apId, configurationService.defaultOrganisationId,
            )
        }
    }
```

###### `getRoles()` — modified in place

The current `FIXME` body is replaced with the settled state-gated flow. Every
denial/no-access path returns a failed `Uni` carrying the common
`ai.hamoni.common.core.exception.SecurityException(::getRoles, "organisation
access denied")` — the exception that maps to HTTP `403` via the existing
security exception mapper — and `getRoles()` never returns an empty set. Use a
small local/private `denied()` returning that failed `Uni`, and log through the
class's JBoss Logging `Logger` facade (CODING-STANDARDS §14; not audit):

```kotlin
private fun denied(): Uni<Set<Role>> =
    Uni.createFrom().failure(SecurityException(::getRoles, "organisation access denied"))

fun getRoles(): Uni<Set<Role>> {
    if (isCurrentUserSystem()) return denied()

    val tenant = tenantResolver.resolveTenantId()
    val callerId = getAuthenticationProfileId()
    if (tenantResolver.isRoot(tenant) || callerId == null) return denied()

    val organisationId = UUID.fromString(tenant)
    return organisationRepository.getOrganisationState(organisationId)
        .onFailure().invoke { LOGGER.error("getRoles: organisation state lookup failed: $organisationId", it) }
        .onFailure().transform { SecurityException(::getRoles, "organisation access denied", it) }
        .onItem().transformToUni { state ->
            when (state) {
                OrganisationState.ACTIVE -> Uni.createFrom().item(Unit)
                OrganisationState.NOT_CREATED, OrganisationState.NOT_INITIALISED -> denied()
                else -> {
                    LOGGER.warn("getRoles: organisation $organisationId is $state")
                    denied()
                }
            }
        }
        .onItem().transformToUni {
            organisationRepository.getRolesHeld(callerId, configurationService.defaultOrganisationId)
        }
        .onItem().transformToUni { rows ->
            if (rows.isEmpty()) denied()
            else Uni.createFrom().item(buildSet {
                // The query emits ORG_ORGANISATION_MEMBER only in the no-role
                // sentinel row; when role rows exist it returns only those, so
                // member is always added here. Owner expands explicitly to
                // ORG_USER_ADMIN so the screen does not infer implications.
                add(Role.ORG_ORGANISATION_MEMBER)
                rows.forEach { role ->
                    add(role)
                    if (role == Role.ORG_ORGANISATION_OWNER) add(Role.ORG_USER_ADMIN)
                }
            })
        }
}
```

`getOrganisationState` is the direct repository read, not
`OrganisationService.state()` (there is no `READ_FULL` check here); it runs
after the system/root/caller early-denial guards and before `getRolesHeld`, and
it is the only `getOrganisationState` call in relationship resolution (no
relationship resolution performs `getOrganisationState`, a schema probe or a
`findEnabled` read). The `Uni` composition is serial and flat: state
lookup/gate -> `getRolesHeld` -> final rows check/mapping. State handling:
`ACTIVE` proceeds to `getRolesHeld`; `NOT_CREATED`/`NOT_INITIALISED` (the
organisation does not exist) fail with `denied()` and log no loud warning;
`DISABLED`/`ERROR` log a loud warning through the JBoss Logging facade
(CODING-STANDARDS §14; not audit) and then fail with `denied()`; a failed
`getOrganisationState` call also logs a loud warning (with the cause) and maps
to the same `SecurityException` failure with the cause attached — do not leak
state or internal-error distinctions. Empty rows from `getRolesHeld` fail with
`denied()`; a sentinel
row `ORG_ORGANISATION_MEMBER` means an enabled member with no roles, and role
rows mean an enabled member with roles. The Kotlin mapping always adds
`ORG_ORGANISATION_MEMBER` because the SQL sentinel is absent whenever role rows
exist: this duplication is intentional for query performance, the non-null
projection and clarity, and the sentinel query (not a nullable-role alternative)
is kept. `getRolesHeld` still has `o.enabled = true` and the enabled-caller inner
join; those remain as the data-level filters even though the state gate
short-circuits non-`ACTIVE` organisations. Owner expands to `ORG_USER_ADMIN` in
Kotlin; there is no `team_manager`.

###### Removal of `checkOrganisationAccess`

Remove `checkOrganisationAccess()` (no separate admission method, spec F6) and
the stale class KDoc.

##### SecurityHelpers

Update the `SecurityHelpers` KDoc only; its
`executePrivilegedRequestForOrganisation` stays `private` and unchanged in
behaviour, and the existing `ORG_*`/`PFM_*` roles at the sign-in and provisioning
call sites stay as they are. `SecurityHelpers` — unchanged code and role call
sites.

##### OrganisationService (`service/Organisation.kt`)

- `state()` — unchanged (already checks `READ_FULL` and uses
  `getOrganisationState`; `getOrganisationState` stays with this service).
- `getSetting` and `getSettings(keys)` — unchanged (`READ`);
  `getIdentityProviders` and `getIdentityProvider` — unchanged (`READ_FULL`);
  `addIdentityProvider` — unchanged (`UPDATE`).

##### AuthenticationProfileService

- `AuthenticationProfileService.get` — unchanged (`READ_FULL` already);
  `create` — unchanged (pre-assigned id and `CREATE` already); the self
  relationship resolves from identifier equality, so the first-sign-in create
  path works before the record exists;
  `updatePersonalInformation` — unchanged: it uses the existing
  `authenticationProfileRepository.update(profile)`, the fields `enabled`,
  `issuer` and `issuerSubject` are already `updatable = false`, and no custom
  SQL or injected clock is added.

##### Out-of-scope operations

No `UserProfileService`, no `updateEnabled`, no `addOwner`/`removeOwner`, no
resource and no management method is added.

#### Data changes

No new tables (Phase 1 supplies them). Introduce a single `PermissibleRepo`
interface as a top-level `internal interface` in `Security.kt`, beside
`PlatformAuthoriser` (no new file; it references
`PlatformAuthoriser.Relationship`):

```kotlin
internal interface PermissibleRepo {
    fun evaluateRelationship(
        objectId: UUID?,
        identityId: UUID,
        defaultOrganisationId: UUID,
    ): Uni<PlatformAuthoriser.Relationship>
}
```

It takes only the requested object id, the caller identity id and the configured
default organisation id: no tenant id, no caller-supplied identity/holder/roles
or holder-type parameters. `PlatformAuthoriser` passes
`configurationService.defaultOrganisationId`; the current tenant schema still
comes from Hibernate, not as an argument.

`Organisation.Repo`, `AuthenticationProfile.Repo` and `UserProfile.Repo` each
implement `PermissibleRepo` with the same `evaluateRelationship(objectId,
identityId, defaultOrganisationId)` method. The agreed Organisation,
`AuthenticationProfile` and `UserProfile` relationship HQL is below, followed by
the agreed `getRolesHeld` sentinel query.

`AuthenticationProfile.Repo.evaluateRelationship(objectId, identityId,
defaultOrganisationId)` evaluates both `OWNER` and `STEWARD` independently in
the same aggregate query and returns the highest relationship
(`STEWARD`/`OWNER`/`NONE`); `objectId` is used to compute the `selfOwner` query
parameter (`objectId != null && objectId == identityId`), not bound directly
into HQL. In the default organisation tenant the authoriser returns the
repository result directly (for self and other targets); outside the default
organisation no query runs and in-memory identifier equality resolves
`OWNER`/`NONE`. `UserProfile.Repo.evaluateRelationship(objectId,
identityId, defaultOrganisationId)` covers the `STEWARD`, `OWNER` (self, enabled
caller profile, enabled organisation) and `AFFILIATED` (enabled target, enabled
caller, enabled organisation) conditions per spec §10.1; `UserProfile.Repo`
remains the placeholder with only this default relationship method.

**Repository declarations and code mapping.** Each repository declares a `@Query`
method returning the selected relationship code as `Uni<String>` and implements
`evaluateRelationship(objectId, identityId, defaultOrganisationId)` as a default
override that calls it and maps the code to `PlatformAuthoriser.Relationship`
with `runCatching { Relationship.valueOf(code) }.getOrDefault(Relationship.NONE)`
(safe `NONE` fallback); the parameters bind as `UUID` / `UUID?` and the queries
are declared on the repository per CODING-STANDARDS §10, not inline in services:

- `Organisation.Repo.relationshipCode(identityId: UUID, defaultOrganisationId:
  UUID): Uni<String>`; the default `evaluateRelationship` accepts and ignores
  `objectId` (the HQL does not use it) and delegates with the two bound values.
- `AuthenticationProfile.Repo.relationshipCode(selfOwner: Boolean,
  identityId: UUID, defaultOrganisationId: UUID): Uni<String>`; the default
  `evaluateRelationship(objectId: UUID?, identityId: UUID,
  defaultOrganisationId: UUID)` computes `objectId != null && objectId ==
  identityId` as `selfOwner`, passes it and the two ids to the helper, and maps
  the returned code to `PlatformAuthoriser.Relationship` via `valueOf` with
  `NONE` fallback. `selfOwner` is a Kotlin-computed boolean parameter so the HQL
  does not compare two bind parameters; the helper passes it as
  `:selfOwner = true`.
- `UserProfile.Repo.relationshipCode(objectId: UUID?, identityId: UUID):
  Uni<String>`; the three-argument `PermissibleRepo.evaluateRelationship(objectId,
  identityId, defaultOrganisationId)` override calls it with `objectId` and
  `identityId` only — `defaultOrganisationId` is not passed to the helper because
  the UserProfile HQL does not reference it.

**AuthenticationProfile relationship HQL (agreed).** This is the agreed single
aggregate query for `AuthenticationProfile.Repo.evaluateRelationship` against
spec §10.1 and the three-argument signature; it evaluates both `OWNER` and
`STEWARD` independently and returns the higher relationship:

```hql
select
    case max(case
        when r.role = PFM_AUTHENTICATION_PROFILE_ADMIN
            and o.enabled = true
            and caller.enabled = true then 2
        when :selfOwner = true then 1
        else 0
    end)
        when 2 then 'STEWARD'
        when 1 then 'OWNER'
        else 'NONE'
    end as relationship
from Organisation o
    left outer join o.roles r
        on r.holderId = :identityId
            and r.holderType = INDIVIDUAL
            and r.role = PFM_AUTHENTICATION_PROFILE_ADMIN
    left outer join UserProfile caller
        on caller.id = :identityId
where
    o.id = :defaultOrganisationId
```

Design points:

- Both conditions are evaluated independently in the same aggregate with
  precedence `STEWARD (2) > OWNER (1) > NONE (0)`; `STEWARD` wins when a self
  caller also holds `PFM_AUTHENTICATION_PROFILE_ADMIN`.
- `left outer join UserProfile caller` (not inner) and no global
  `o.enabled = true` `WHERE`: `OWNER` still resolves when the default
  organisation is disabled or the caller's `UserProfile` is missing/disabled;
  the STEWARD branch carries `o.enabled = true and caller.enabled = true`.
- `o.id = :defaultOrganisationId` keeps the current-tenant-is-default
  organisation condition self-contained; the authoriser only calls the query
  for the default-organisation tenant. `objectId` is used to compute the
  `selfOwner` boolean parameter (`objectId != null && objectId == identityId`),
  not bound into the HQL; `:selfOwner = true` is the `OWNER` condition. There is
  no target `AuthenticationProfile` join and no issuer/subject value.
- The query is declared with `@Query` on the repository; the default
  `evaluateRelationship` override maps the returned `STEWARD`/`OWNER`/`NONE`
  code to `PlatformAuthoriser.Relationship` via `Relationship.valueOf` with
  `NONE` fallback. Zero rows / `max = NULL` map to `NONE`. `:defaultOrganisationId`
  is supplied by the `PermissibleRepo` parameter. No authoriser-side
  self-`OWNER` fallback is added after the query: the repository result is
  authoritative in the default organisation, and outside it no query runs and
  in-memory identifier equality resolves `OWNER`/`NONE`.

**Organisation relationship HQL (agreed).** This is the agreed single aggregate
query for `Organisation.Repo.evaluateRelationship` against spec §10.1 and the
`evaluateRelationship(objectId, identityId, defaultOrganisationId)` signature:

```hql
select
    case max(case
        when r.role = PFM_ORGANISATION_PROVISIONING and o.id = :defaultOrganisationId then 3
        when r.role = ORG_ORGANISATION_OWNER then 2
        else 1
    end)
        when 3 then 'STEWARD'
        when 2 then 'OWNER'
        when 1 then 'AFFILIATED'
        else 'NONE'
    end as relationship
from Organisation o
    left outer join o.roles r
        on r.holderId = :identityId
            and r.holderType = INDIVIDUAL
            and r.role in (PFM_ORGANISATION_PROVISIONING, ORG_ORGANISATION_OWNER)
    cross join UserProfile u
where
    o.enabled = true
    and u.id = :identityId
    and u.enabled = true
```

The aggregate returns exactly one row, so there is no multiple-row wrap or
repository-side precedence left to settle; `max` encodes precedence
`STEWARD (3) > OWNER (2) > AFFILIATED (1)`, and the outer `case` emits the
relationship code string, which the repository's default `evaluateRelationship`
maps to `PlatformAuthoriser.Relationship` via `Relationship.valueOf(code)` (safe
`NONE` fallback). Zero rows from the inner conditions
produce `max = NULL` and map to `NONE`. The role and `holderType` values are HQL
enum literals (not quoted strings and not bind parameters), and
`:defaultOrganisationId` is supplied via the `PermissibleRepo` argument from
`configurationService.defaultOrganisationId`. The query ignores `objectId` and
relies on the standard-branch tenant guard and the single-organisation-row
invariant; keep that guard. All three relationship queries and `getRolesHeld`
are now agreed.

**UserProfile relationship HQL (agreed).** This is the agreed single aggregate
query for `UserProfile.Repo.evaluateRelationship(objectId, identityId,
defaultOrganisationId)` against spec §10.1 and the three-argument signature
(`defaultOrganisationId` is part of the shared interface but unused here):

```hql
select
    case max(case
        when r.role in (ORG_ORGANISATION_OWNER, ORG_USER_ADMIN) then 3
        when caller.id = :objectId then 2
        when target.id is not null then 1
        else 0
    end)
        when 3 then 'STEWARD'
        when 2 then 'OWNER'
        when 1 then 'AFFILIATED'
        else 'NONE'
    end as relationship
from Organisation o
    left outer join o.roles r
        on r.holderId = :identityId
            and r.holderType = INDIVIDUAL
            and r.role in (ORG_ORGANISATION_OWNER, ORG_USER_ADMIN)
    join UserProfile caller
        on caller.id = :identityId
            and caller.enabled = true
    left outer join UserProfile target
        on target.id = :objectId
            and target.enabled = true
where
    o.enabled = true
```

`caller` is an inner entity/theta join on the caller's enabled `UserProfile`; if
the caller `UserProfile` is missing or disabled the join yields zero rows and the
aggregate maps `NULL` to `NONE`. `target` is a left outer entity join constrained
by `target.id = :objectId and target.enabled = true`: it is populated only when
the target exists and is enabled, and is used only for `AFFILIATED`. Steward and
Owner do not require the target to be enabled; a disabled/missing target leaves
the left row with `target` null and the branch false. The role
`left outer join o.roles r` filters to individual `ORG_ORGANISATION_OWNER` or
`ORG_USER_ADMIN` rows (team rows excluded); no matching role leaves one
null-role row. `ORG_ORGANISATION_OWNER` is the organisation-owner role row (not
the self-`OWNER` relationship), per the UserProfile Steward standard condition.
`caller.id = :objectId` is the self-`OWNER` branch; `caller` is already the
enabled profile and `o.enabled = true` enforces the enabled organisation.
`objectId` may be null on a create; the branch and target join then do not
match, while Steward can still resolve. `o.enabled = true` in the `WHERE` filters
globally; the current tenant is the organisation schema, so no
`:defaultOrganisationId` condition is needed. Row count is bounded: one
organisation row, at most two matching role rows, one caller row, at most one
target row; no cross join over all `UserProfile` rows. `max` encodes
`STEWARD (3) > OWNER (2) > AFFILIATED (1) > NONE (0)`; zero rows/`max = NULL`
maps to `NONE`. The role and target filters stay in their `ON` clauses so the
outer joins preserve their rows.

**`Organisation.Repo.getRolesHeld` (agreed).** `getRolesHeld(identityId: UUID,
defaultOrganisationId: UUID): Uni<List<Role>>` is the special roles-held call on
the organisation repository; it uses a standard `@Query` annotation query
(registered/cached by Hibernate, not a manually registered native query) and
returns a projection directly to the `Role` enum (not raw code strings).
`PlatformAuthoriser.getRoles()` calls it with `callerId` and
`configurationService.defaultOrganisationId`:

```hql
select distinct
    case
        when r.role is null then ORG_ORGANISATION_MEMBER
        else r.role
    end as role
from Organisation o
    left outer join o.roles r
        on r.holderId = :identityId
            and r.holderType = INDIVIDUAL
            and (
                r.role in (ORG_ORGANISATION_OWNER, ORG_USER_ADMIN)
                or (
                    o.id = :defaultOrganisationId
                    and r.role in (
                        PFM_ORGANISATION_PROVISIONING,
                        PFM_AUTHENTICATION_PROFILE_ADMIN
                    )
                )
            )
    join UserProfile caller
        on caller.id = :identityId
            and caller.enabled = true
where
    o.enabled = true
```

Zero rows mean no access; the left-join null row is the sentinel for an enabled
member with no roles; role rows are the held roles otherwise. The query is
`distinct`; PFM rows are returned only in the default organisation; team holders
are excluded; `PFM_PLATFORM_ADMIN` is not selected. The
`ORG_ORGANISATION_MEMBER` sentinel is added in Kotlin for every non-empty result,
and an organisation owner expands to `ORG_USER_ADMIN` in Kotlin.

**AuthenticationProfile self `OWNER` precedence.** The repository evaluates
`OWNER` and `STEWARD` independently and returns the highest relationship, so
`STEWARD` wins over self-`OWNER` in the default organisation. Self `OWNER` is
evaluated in the repository query for default-organisation callers (from the
`selfOwner` parameter, not a target-row read; it survives a disabled default
organisation or disabled/missing caller `UserProfile` because of the left joins
and branch-local enabled filters) and in memory by identifier equality for
non-default/platform callers, where no query runs and self-create before the
first-sign-in record exists still works. There is no `AuthenticationProfile`
`AFFILIATED` relationship; peer display information is `UserProfile` `AFFILIATED`
and is future work (spec §10.1, §10.2.2, §12.4).

#### Testing

**Test support (`src/test/kotlin/ai/hamoni/control_room/Base.kt`).**

- Extend `@TestSecurityRoles` with `val id: String = ""`; when non-blank, add
  `ID_ATTRIBUTE_ID = UUID.fromString(id)` to the built identity so standard-user
  authoriser tests can set the caller identity.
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
  second organisation schema where the cross-organisation repository tests need
  it. Fixtures use the repositories and native insert only for test setup; no
  management service is used or added. The unpopulated `UserProfile` is
  fixture-only, as spec §6.2 requires. These database fixture helpers serve the
  repository tests and DB-backed service tests, not the mocked authoriser tests.

**Real-data repository query tests.** These tests run with `@QuarkusTest`,
`@TestProfile(WithDatabaseProfile::class)`, `@RunOnVertxContext` and
`UniAsserter` against real fixture rows in the schema, call the repository
methods directly and assert their results:
- `OrganisationRepoTest` (`data/OrganisationTest.kt`): `evaluateRelationship` —
  enabled default-organisation owner → `OWNER`; provisioning in default
  organisation → `STEWARD`; owner plus provisioning → `STEWARD`; no role →
  `AFFILIATED`; provisioning in non-default organisation → `AFFILIATED`;
  disabled organisation → `NONE`; missing/disabled caller profile → `NONE`;
  team-held owner → `AFFILIATED` (not `OWNER`); unrelated PFM role
  (`PFM_AUTHENTICATION_PROFILE_ADMIN`) ignored as a role while membership remains.
  `getRolesHeld` — enabled caller/profile with no roles →
  `[ORG_ORGANISATION_MEMBER]`; individual owner row; `ORG_USER_ADMIN` row; PFM
  roles present in enabled default organisation and ignored in non-default
  organisation; `PFM_PLATFORM_ADMIN` not returned; team-held roles excluded;
  disabled organisation / missing or disabled caller → empty list (the
  repository returns no rows; `PlatformAuthoriser.getRoles()` turns an empty
  list into the `SecurityException` denial, not `emptySet()`).
- `UserProfileRepoTest` (`data/OrganisationTest.kt`): `evaluateRelationship` —
  individual `ORG_ORGANISATION_OWNER` or `ORG_USER_ADMIN` → `STEWARD`; owner plus
  self → `STEWARD`; self with enabled caller/org → `OWNER`; enabled target +
  enabled caller + enabled org → `AFFILIATED`; disabled target with Steward →
  `STEWARD`; disabled target non-steward → `NONE`; disabled org/caller → `NONE`;
  null `objectId` with Steward → `STEWARD`, without Steward → `NONE`; team-held
  role ignored; cross-organisation second-schema isolation → `NONE`.
- `AuthenticationProfileRepoTest` (`data/PlatformTest.kt`):
  `evaluateRelationship` (evaluates both `OWNER` and `STEWARD` independently) —
  enabled default organisation + enabled caller `UserProfile` + individual
  `PFM_AUTHENTICATION_PROFILE_ADMIN` + non-self target → `STEWARD`; role + self
  target → `STEWARD`; self target without role → `OWNER`; self with disabled
  default organisation → `OWNER`; self with disabled or missing caller
  `UserProfile` → `OWNER`; enabled default organisation + non-self target without
  role → `NONE`; team-held role ignored (`NONE`, or `OWNER` if self); `objectId =
  null` with role → `STEWARD`, without role → `NONE`;
  non-default-org/`defaultOrganisationId` mismatch → `NONE`.

**Mocked authoriser/resource test notes.** `PlatformAuthoriserTest` mocked tests
include the default-organisation routing cases where the repository stub returns
`STEWARD`/`OWNER`/`NONE` directly: an enabled
`PFM_AUTHENTICATION_PROFILE_ADMIN` caller resolves `STEWARD` even on their own
`AuthenticationProfile` (`authenticationProfileStewardWinsOverSelfOwner`), and a
self caller without the elevated role resolves `OWNER`
(`selfOwnerWhenNoSteward`). Non-default/platform tenant routing tests assert
in-memory id equality gives `OWNER` for self and `NONE` for another identity with
no repository call. Mocked tests use `ConfigurationService` stubs for the
multi-organisation/self-provisioning flags; the conditional-grant composition
tests cover both `true` and `false` stub states, and §11.2 #9/#19 stub both flags
`false` so conditional `Organisation.NONE` `CREATE` / `Organisation.OWNER`
`DELETE` are absent. `AuthResourcesTest.disabledProfileLoginRejected` covers the
login endpoint rejecting a disabled `AuthenticationProfile` with 403/logout
(§11.1 #22). Mocked `getRoles()` tests treat every denial/no-access path —
system identity, root/no-organisation tenant, missing caller id,
`NOT_CREATED`/`NOT_INITIALISED`/`DISABLED`/`ERROR` state, failed
`getOrganisationState`, and empty `getRolesHeld` rows — as a failed `Uni`
carrying the common `SecurityException` (mapped to 403), never `emptySet()`;
allowed cases assert the returned role sets. `DISABLED`/`ERROR` and a failed
state lookup assert a loud JBoss Logging warning, while
`NOT_CREATED`/`NOT_INITIALISED` assert no loud warning.

**Tests.** The test map and scenario traceability are in §3. Tests are split by
the layer per CODING-STANDARDS §16.1/§16.3:

- **Authoriser/security tests** — `SecurityTest.kt` (`PlatformAuthoriserTest`):
  mock the authoriser's collaborators (`Organisation.Repo`,
  `AuthenticationProfile.Repo`, `UserProfile.Repo`, `ConfigurationService`,
  `TenantResolver` and the identity as needed; Mockk stubs returning the
  expected `Relationship`, `OrganisationState`, role-row lists, etc.). They need
  no `WithDatabaseProfile`, no real organisation/user-profile/role fixtures and
  no DB seed. They cover authoriser routing, system vs standard branches,
  `AuthenticationProfile` default-tenant repository routing and non-default
  id-equality routing, `UserProfile` routing, permission-matrix mapping,
  `getRoles()` denial paths/state gate and effective-role mapping, and the
  scenario outcomes.
- **Real-data repository tests** — `data/OrganisationTest.kt`
  (`OrganisationRepoTest`, `UserProfileRepoTest`) and `data/PlatformTest.kt`
  (`AuthenticationProfileRepoTest`) use `@QuarkusTest`,
  `@TestProfile(WithDatabaseProfile::class)`, `@RunOnVertxContext` and
  `UniAsserter` with fixture rows in the real schema; they call the repository
  methods directly and assert their results.
- **DB-backed service tests** — `service/OrganisationServiceTest.kt`
  (`OrganisationServiceTest`), `service/PlatformTest.kt`
  (`AuthenticationProfileServiceTest`) and the other DB-backed service tests
  remain real-data as they are; authoriser flag behaviour uses
  `ConfigurationService` stubs.

The disabled-organisation and self-`OWNER` readings are recorded as decisions in
§1 and require no blocked scenario. The `createOrganisation` caller-entitlement
gap is a non-test (spec §11.2 #11, spec §12.2 I2). Supporting `getRoles()` tests
are split into mocked authoriser denial-path/state-gate/mapping tests and
real-data `getRolesHeld` repository tests in §3. No test exercises an
out-of-scope management operation.

## 3 · Overall testing

All scenario references use the **document order of the bullets in spec §11.1
and §11.2** (`§11.1 #n` / `§11.2 #n`); the spec text is the authority. Tests run
at the layer they belong to (CODING-STANDARDS §16.1/§16.3): real-data repository
query tests (`OrganisationRepoTest`, `UserProfileRepoTest`,
`AuthenticationProfileRepoTest`) and DB-backed service tests use `@QuarkusTest`
with `WithDatabaseProfile`, `@RunOnVertxContext`, `UniAsserter` and real fixture
rows in the schema, calling repository/service methods directly; the
authoriser/security tests in `SecurityTest.kt` (`PlatformAuthoriserTest`) mock
the repository collaborators to return the expected `Relationship`,
`OrganisationState`, role-row lists and related outcomes, with no database
profile or fixture seed. `@TestSecurity` is on every test, with
`@TestSecurityRoles` for a Hamoni identity (including the `id` identity setup
for authoriser tests).

| Scenario | Test(s) | Phase | Implementation note |
| --- | --- | --- | --- |
| §11.1 #1 | `PlatformAuthoriserTest.stewardGrants` | 2 | — |
| §11.1 #2 | `PlatformAuthoriserTest.ownerGrants`, `selfAuthenticationProfileCreate` | 2 | — |
| §11.1 #3 | `PlatformAuthoriserTest.affiliatedReadOnly`, `userProfileAffiliatedReadOnly` | 2 | — |
| §11.1 #4 | `PlatformAuthoriserTest.createWithNullIdentifier` | 2 | Uses a permitted null-id creation path (a system identity with a passed role granting `CREATE`, or standard `UserProfile` Steward); conditional flags supplied via `ConfigurationService` stubs as applicable. Does not imply standard Organisation null-id works — that existing failure is retained. |
| §11.1 #5 | `PlatformAuthoriserTest.permittedCheckReturnsUnitAndKeepsState` | 2 | — |
| §11.1 #6 | `PlatformAuthoriserTest.ownerRowResolvesOwner`, `OrganisationServiceTest.ownerRoleGrantChecks`; real-data `OrganisationRepoTest.ownerResolvesOwner` | 2 | Authoriser mocked; repository real-data. |
| §11.1 #7 | `PlatformAuthoriserTest.personProvisioningStewardEnabledDefault`, `systemProvisioningStewardGrants`; real-data `OrganisationRepoTest.provisioningResolvesSteward`, `ownerAndProvisioningResolvesSteward` | 2 | Person Steward in enabled default organisation; system passed provisioning role on any tenant with no enabled-organisation condition. |
| §11.1 #8 | `PlatformAuthoriserTest.defaultOrganisationPlatformRow`, `teamHeldOwnerRowDoesNotResolve`, `authenticationProfileStewardWinsOverSelfOwner`; real-data `OrganisationRepoTest.unrelatedPfmRoleIgnored`, `AuthenticationProfileRepoTest.enabledDefaultOrgAdminResolvesSteward` | 2 | Authoriser mocked (default-organisation repository stub returns `STEWARD` directly); repository query real-data. An enabled `PFM_AUTHENTICATION_PROFILE_ADMIN` caller in the default organisation resolves `STEWARD` even on their own `AuthenticationProfile`; a self caller without the elevated role resolves `OWNER`. |
| §11.1 #9 | `PlatformAuthoriserTest.platformAdminRowOnlyInDefaultTenant`, `selfOwnerWhenNoSteward`; real-data `AuthenticationProfileRepoTest.enabledDefaultOrgAdminResolvesSteward`, `nonDefaultOrgResolvesNone` | 2 | Default-organisation row resolves only while the tenant is the default organisation and the default organisation is enabled; the repository aggregate returns `STEWARD` when the role holds and `OWNER` for a self target without it, and non-default/platform routing uses id equality without a repository call. |
| §11.1 #10 | `AuthenticationProfileServiceTest.getRequiresReadFull`, `updatePersonalInformationWritesOnlyNormalFields` | 2 | — |
| §11.1 #11 | `OrganisationServiceTest.settingsHydrationRequiresReadFull`, `getSettingRequiresRead`, `getSettingsKeysRequiresRead` | 2 | The settings hydration option requires full read; `getSetting`/`getSettings(keys)` stay `READ`. |
| §11.1 #12 | `PlatformAuthoriserTest.systemSignInReads`, `PlatformAuthoriserTest.systemStateRead` | 2 | `ORG_ORGANISATION_OWNER` covers provider reads at `READ_FULL`; `state()` is `READ_FULL`. Actual unchanged call sites: member branch calls `getSetting(HighlightFirstAuthenticationMethod)` (`READ`) and owner branch calls `getSettings(keys)` (`READ`) — the spec wording says member covers `getSettings(keys)`; recorded as issue I3. |
| §11.1 #13 | `PlatformAuthoriserTest.bareSystemIdentityDenied`, `systemRoleMapping` | 2 | — |
| §11.1 #14 | `SecurityHelpersTest.createOrganisationFlow` | 2 | The caller-entitlement part is a non-test (§11.2 #11). |
| §11.1 #15 | `AuthenticationProfileServiceTest.firstSignInCreatesProfile`, `updatePersonalInformationWritesOnlyNormalFields` | 2 | The self relationship resolves before the record exists: in the platform schema/non-default tenant by in-memory identifier equality, and in the default organisation by the repository query's `selfOwner` branch (no target `AuthenticationProfile` join). |
| §11.1 #16 | `PlatformAuthoriserTest.userProfileSelfOwner`, `userProfileStewardAllGrants`, `systemUserAdmin`, `teamHeldUserAdminRowDoesNotResolve`, `userAdminScopedToOrganisation`; real-data `UserProfileRepoTest.ownerOrAdminResolvesSteward`, `ownerAndSelfResolvesSteward`, `selfResolvesOwner`, `teamHeldRoleIgnored` | 2 | Authoriser mocked; repository query real-data. |
| §11.1 #17 | `OrganisationServiceTest.getHydrateOptionReadLevel` (Phase 1), `stateRequiresReadFull` (Phase 2) | 1 / 2 | Every option has `readRequiresFull = true` and `updateRequiresFull = false`; the existing `get(hydrate)` uses one `checkObjectPermission` at `READ_FULL` when any option has `readRequiresFull`, else `READ`; `ROLES(true, false)` is added in Phase 1. |
| §11.1 #18 | `PlatformAuthoriserTest.disabledOrganisation`, `personProvisioningStewardOnDisabledOrganisation`; real-data `OrganisationRepoTest.disabledOrganisationResolvesNone` | 2 | Person Owner/Affiliated/standard-user Steward resolve `NONE`; the system passed provisioning Steward remains; the §10.1 system-user conditions carry no enabled-organisation condition. |
| §11.1 #19 | `OrganisationServiceTest.affiliatedSettingsPermissions` | 2 | Affiliated passes `getSetting`/`getSettings(keys)` at `READ` and fails `READ_FULL`. |
| §11.1 #20 | `PlatformAuthoriserTest.disabledProfileResolvesNone`; real-data `OrganisationRepoTest.disabledOrMissingCallerResolvesNone` | 2 | Authoriser mocked; repository query real-data. |
| §11.1 #21 | Phase 1 review of annotation changes against §10.3; technical writer's static page | 1 | Includes `UserProfile.settings` (`read = FULL`, `update = NORMAL`); no generator or documentation test is in scope (F17, §12.4). |
| §11.1 #22 | `PlatformAuthoriserTest.disabledAuthenticationProfileSelfOwner`, `SecurityHelpersTest.disabledProfileClaimSyncRefresh`, `AuthResourcesTest.disabledProfileLoginRejected` | 2 | Disabled `AuthenticationProfile` still resolves `OWNER` on self; claim sync refreshes; login endpoint rejects with 403/logout. |
| §11.1 #23 | `PlatformAuthoriserTest.userProfileAffiliatedResolvesWithBothEnabled`; real-data `UserProfileRepoTest.enabledTargetAndCallerResolvesAffiliated` | 2 | Both `UserProfile` rows enabled in the enabled organisation; target disabled `AuthenticationProfile` does not remove it. |
| §11.1 #24 | `PlatformAuthoriserTest.disabledUserProfileSelfAuthenticationProfileOwner`; real-data `AuthenticationProfileRepoTest` (`evaluateRelationship`: self with disabled/missing caller → `OWNER`) | 2 | Disabled caller `UserProfile` still resolves `OWNER` on own platform `AuthenticationProfile`: the default-organisation repository query evaluates `selfOwner` via the left outer join, and non-default/platform routing uses id equality. |
| §11.2 #1 | `PlatformAuthoriserTest.nonePrincipalDenied` | 2 | — |
| §11.2 #2 | `PlatformAuthoriserTest.affiliatedReadOnly`, `userProfileAffiliatedReadOnly` | 2 | — |
| §11.2 #3 | `PlatformAuthoriserTest.absentPermissionDenied` | 2 | — |
| §11.2 #4 | `PlatformAuthoriserTest.nullIdentifierNonCreateRejected` | 2 | — |
| §11.2 #5 | `PlatformAuthoriserTest.failedCheckReturnsSecurityException` | 2 | — |
| §11.2 #6 | `PlatformAuthoriserTest.teamHeldOwnerRowDoesNotResolve`, `teamHeldUserAdminRowDoesNotResolve`; real-data `OrganisationRepoTest.teamHeldOwnerResolvesAffiliated`, `AuthenticationProfileRepoTest.teamHeldRoleResolvesNone`, `UserProfileRepoTest.teamHeldRoleIgnored` | 2 | Authoriser mocked; repository queries real-data and filter team rows. |
| §11.2 #7 | `PlatformAuthoriserTest.userAdminScopedToOrganisation`; real-data `UserProfileRepoTest.crossOrganisationResolvesNone` | 2 | Repository cross-organisation test uses the real second-schema fixture (risk R2). |
| §11.2 #8 | `PlatformAuthoriserTest.nonDefaultOrganisationPlatformRowInert`; real-data `OrganisationRepoTest.provisioningNonDefaultResolvesAffiliated`, `AuthenticationProfileRepoTest.nonDefaultOrgResolvesNone` | 2 | Authoriser mocked; repository query real-data. |
| §11.2 #9 | `PlatformAuthoriserTest.bareSystemIdentityDenied`, `systemProvisioningStewardGrants` | 2 | `ConfigurationService` stubs set multi-organisation/self-provisioning flags `false` so conditional `Organisation.NONE` `CREATE` / `Organisation.OWNER` `DELETE` are absent. |
| §11.2 #10 | `PlatformAuthoriserTest.systemRoleTenantScoped` | 2 | — |
| §11.2 #11 | None — known gap (spec §12.2 I2) | — | Non-test; `createOrganisation` remains `internal` with its tracked `TODO`. |
| §11.2 #12 | `PlatformAuthoriserTest.platformAdminRowOnlyInDefaultTenant` | 2 | F19/F20: no disable/delete operation exists to test. |
| §11.2 #13 | `PlatformAuthoriserTest.noOrganisationTenantNoPlatformRole` | 2 | Non-default tenant (string inequality against the `defaultOrganisationId` field, including platform schema): the default organisation's rows are not read and no organisation-context query runs; no API-group check is performed. |
| §11.2 #14 | `PlatformAuthoriserTest.authenticationProfileStewardDeniedOnDisabledDefaultOrganisation`, `selfOwnerWhenNoSteward`; real-data `AuthenticationProfileRepoTest.disabledDefaultOrgResolvesNone` | 2 | Default-organisation `PFM_AUTHENTICATION_PROFILE_ADMIN` row does not resolve `STEWARD` when the default organisation is disabled: the repository aggregate's STEWARD branch requires `o.enabled = true`, so a self target resolves `OWNER` (never `STEWARD`) while another target identity resolves `NONE`. |
| §11.2 #15 | `PlatformAuthoriserTest.selfOwnerCannotCreateForAnotherIdentity` | 2 | — |
| §11.2 #16 | `PlatformAuthoriserTest.stewardPassesDisabledMemberProfile`; real-data `UserProfileRepoTest.disabledTargetWithStewardResolvesSteward` | 2 | Permission checks only; no management operation. |
| §11.2 #17 | `PlatformAuthoriserTest.personProvisioningStewardOnDisabledOrganisation`, `systemProvisioningStewardGrants`; real-data `OrganisationRepoTest.disabledOrganisationResolvesNone` | 2 | Person Steward resolves `NONE` on a disabled organisation (enabled-organisation condition); a system context passing the provisioning role keeps `STEWARD`. |
| §11.2 #18 | `PlatformAuthoriserTest.agentIdentityResolvesNone`, `userIdentityRolesInert` | 2 | — |
| §11.2 #19 | `PlatformAuthoriserTest.systemMemberDeniedReadFull`, `systemOwnerDeniedCreateDelete` | 2 | `ConfigurationService` stubs set multi-organisation/self-provisioning flags `false` so conditional grants are absent. |
| §11.2 #20 | `PlatformAuthoriserTest.systemPassedOrganisationRoles` | 2 | — |
| §11.2 #21 | `PlatformAuthoriserTest.disabledOrganisation`, `systemProvisioningStewardGrants`; real-data `OrganisationRepoTest.disabledOrganisationResolvesNone` | 2 | Person Owner/standard-user Steward resolve `NONE` and deny; a system context passing the provisioning role keeps `STEWARD`. |
| §11.2 #22 | `PlatformAuthoriserTest.disabledProfileResolvesNone`; real-data `OrganisationRepoTest.disabledOrMissingCallerResolvesNone` | 2 | Authoriser mocked; repository query real-data. |
| §11.2 #23 | `PlatformAuthoriserTest.userProfileAffiliatedDeniedWhenNotEnabled`, `userProfileNoOrganisationTenant`; real-data `UserProfileRepoTest.disabledTargetNonStewardResolvesNone`, `disabledOrgOrCallerResolvesNone` | 2 | Either `UserProfile` disabled, organisation disabled, or no organisation tenant resolves `NONE`; the no-organisation-tenant case stubs `tenantResolver.isRoot` true and verifies the repository is not called. |
| §11.2 #24 | `PlatformAuthoriserTest.userProfileAffiliatedCrossOrganisation`; real-data `UserProfileRepoTest.crossOrganisationResolvesNone` | 2 | Repository cross-organisation test uses the real second-schema fixture (risk R2). |

**Supporting tests not in §11.** Phase 1: `OrganisationRoleTest` (converter code
mapping and grant-tuple equality), `UserProfileTest` (empty settings key
structure and fixture persistence), `OrganisationRolePersistenceTest`,
`GeneratedOrganisationSchemaTest`, `OrganisationServiceTest.getHydrateOptionReadLevel`
and `OrganisationServiceTest.createHandlesSuppliedRoles`. Phase 2:
`PlatformAuthoriserTest` mocked `getRoles()` coverage — every denial/no-access
path (system identity, root/no-organisation tenant, missing caller id,
`NOT_CREATED`/`NOT_INITIALISED`/`DISABLED`/`ERROR` state, failed
`getOrganisationState`, empty `getRolesHeld` result) expects a failed `Uni`
carrying the common `SecurityException` (403), never `emptySet()`; allowed
cases assert the effective role sets from stubbed rows (`{member}` no-roles
result, individual owner → `{member, owner, user_admin}`, `ORG_USER_ADMIN` →
`{member, user_admin}`, PFM roles when present); `DISABLED`/`ERROR`/state-call
failure assert loud JBoss Logging warnings while
`NOT_CREATED`/`NOT_INITIALISED` assert silent failure;
real-data `OrganisationRepoTest` `getRolesHeld` coverage — no-role sentinel
`[ORG_ORGANISATION_MEMBER]`, individual owner and `ORG_USER_ADMIN` rows, PFM
roles in enabled default organisation and ignored in non-default organisation,
`PFM_PLATFORM_ADMIN` not returned, team-held roles excluded, disabled
organisation / missing or disabled caller → empty list;
`PlatformAuthoriserTest.authenticationProfileAffiliatedHasNoPermissions`
asserts the AuthenticationProfile map’s `AFFILIATED` set is empty / the §10.2.2
rows; `PlatformAuthoriserTest.authenticationProfileStewardWinsOverSelfOwner` and
`selfOwnerWhenNoSteward` cover the default-organisation `STEWARD`-over-self
precedence and the self-`OWNER` result without the elevated role; and the
conditional-grant composition tests cover both `true` and `false`
`ConfigurationService` stub states for the §10.2.1 footnotes.
These map to spec §6.2, §6.2.2, §10.2.1 and §10.3, not to a §11 scenario.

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
| R1 | Fixing the test `ID_ATTRIBUTE_ON_BEHALF_OF` to a `Principal` moves existing service tests from the legacy standard branch to the system branch; any existing test that relied on the old path could change outcome. | Existing tests fail or need fixture adjustment before Phase 2 is green. | Medium | Medium |
| R2 | Scenario §11.2 #7 (and #24) needs a second organisation schema in the real-data repository tests (`UserProfileRepoTest.crossOrganisationResolvesNone`); `WithDatabaseProfile` migrates only the default organisation, so the repository test fixture must create and migrate a second schema. | Cross-organisation coverage is missing or the fixture is complex/slow. | Medium | Medium |
| R3 | Regenerating the schema at the current application version overwrites the build-output `V1.0.0` script; if a release classpath already carries a `V1.0.0` migration, Flyway rejects the duplicate version until the build and release team advances the version (ADR-0067). | Release build cannot apply the generated migration until the version is bumped by the owning team. | Medium | Medium |

### 4.2 Issues

| # | Issue | Impact | Rating |
| --- | --- | --- | --- |
| I1 | At baseline the test augmentor sets `ID_ATTRIBUTE_ON_BEHALF_OF` to a `SecurityIdentity` rather than a `Principal`, so `isCurrentUserSystem()` is false for `@TestSecurityRoles` system identities; existing tests pass only because the legacy authoriser's standard branch reads `SecurityIdentity.roles`. Phase 1/2 test support must fix the marker. | System tests take the standard branch and fail once the standard branch stops reading `SecurityIdentity.roles`. | Medium |
| I2 | At baseline `ControlRoomTest.resetData()` names the platform index table `identity_provider_index`, while the entity table is `idpindex`; its cleanup is silently skipped. Phase 2 test support fixes the name while adding the new tables. | Stale platform index rows may leak between tests once tests assert relationship rows. | Low |
| I3 | The Approved spec §11.1 #12 wording says `ORG_ORGANISATION_MEMBER` covers `getSettings(keys)`, while the unchanged code calls `getSetting(HighlightFirstAuthenticationMethod)` in the member branch and `getSettings(keys)` in the owner branch; no spec text is edited here. | Spec wording does not match the unchanged call sites; tests cover the actual `getSetting`/`getSettings(keys)` calls rather than a nonexistent member-branch call, and the discrepancy is flagged for the user. | Low |

### 4.3 Open questions

None.

## 5 · Architecture review record

The architect's feedback on this approach that the BA did not take, with the
resolution, so a re-review does not loop. Do not record feedback that was
accepted. If the requirement changes and an entry is no longer relevant, remove
it.

| Architect feedback | Resolution |
| --- | --- |
