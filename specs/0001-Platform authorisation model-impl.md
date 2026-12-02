# Implementation approach — Platform authorisation model

| Field | Value |
| --- | --- |
| Feature | `0001` — Platform authorisation model |
| Spec | `specs/0001-Platform authorisation model-spec.md` |
| Approach | `specs/0001-Platform authorisation model-impl.md` |
| Screens | none — backend and documentation only |
| State | Draft |
| Updated | 2026-12-01 |
| Author | Technical planner |

This approach is the prescriptive plan for the rewritten spec. It is deliberately
narrower than the previous draft: caching, HTTP/exception rendering, provisioning,
audit and platform-role assignment are **not** designed here. The spec's proposed
changes to the governing documents are carried in §2.7, not applied.

## 1 · Approach summary

One `PlatformAuthoriser` bean. A service calls a check before an operation. The
authoriser:

1. validates the identifier (a null identifier is allowed for `CREATE` only);
2. resolves the caller's single `Relationship` to the object;
3. reads the permission from an explicit, closed-world matrix keyed by
   `(governing entity, permission, relationship)`;
4. returns permitted (`Uni<Unit>`) or not permitted (`SecurityException`).

The relationship resolution is the costly part and is the **only** part that a
later cache will wrap. It is a separate method, `resolveRelationship`, that
returns a `Relationship`; `checkObjectPermission` consumes it but does not
compute it inline. This feature does **not** add a cache.

Two flows only:

- **A — platform-scoped.** The caller is the principal; the relationship is self
  or a platform role carried on `SecurityIdentity.roles`. Used for
  `AuthenticationProfile`.
- **B/C — organisation-scoped.** `checkOrganisationAccess()` first (an enabled
  `UserProfile`), then the relationship to the current organisation, then the
  matrix. Used for `Organisation` and every entity governed by it.

There is no row-level authorisation: for a governed entity the object identifier
is validated but the relationship is evaluated against the current organisation,
never the row.

The attribute sets are documented by `@PermissionScope` / `@AttributeScope` on
the entities (already present in `common/common-core`); the documentor reads them
to generate and validate the attribute documentation. The matrices remain
authoritative.

**Phasing.** The authoriser, the new data model and the annotations land in
Phase 1; service checkpoints in Phase 2; documentation in Phase 3. The cache is a
later spec. See §8.

## 2 · Backend changes

### 2.1 `PlatformAuthoriser` — `control-room/control-room/src/main/kotlin/ai/hamoni/control_room/Security.kt`

`PlatformAuthoriser` remains `@ApplicationScoped` and `@Authenticated`. It injects
`SecurityIdentity`, the tenant resolver and the repositories it reads. It holds
no request state.

#### 2.1.1 Vocabulary

- `Permission`: exactly `CREATE`, `READ`, `READ_FULL`, `UPDATE`, `UPDATE_FULL`,
  `DELETE`. No other value. No implication between grants: each lookup is
  explicit.
- `Relationship`: exactly `STEWARD`, `OWNER`, `AFFILIATED`, `NONE`. No fifth
  value and no "level". Order the enum highest first if the code needs a
  comparison; do not derive a permission from the order.
- Outcome: permitted is `Uni<Unit>`; not permitted is a failed `Uni` carrying
  `SecurityException`. There is no third wire outcome.

#### 2.1.2 Identity and authentication

- `getAuthenticationProfileId(): UUID?` **reads `ID_ATTRIBUTE_ID`**, not
  `ID_ATTRIBUTE_SYSTEM`. This is the defect fix.
- `checkAuthenticatedUser()` accepts a non-anonymous identity that carries
  `ID_ATTRIBUTE_ID` as a `UUID` **or** is the existing system identity
  (`ID_ATTRIBUTE_SYSTEM == true`). The system identity is the one used by the
  existing escalation for sign-in reads; do not add another system path and do
  not describe how roles are assigned.
- Platform roles are read **only** from `securityIdentity.roles`. Role assignment
  is out of scope; the authoriser never queries a role table.

#### 2.1.3 `checkOrganisationAccess(): Uni<Unit>` — admission

Implements spec §4.5. It checks the current organisation only; it takes no
object identifier.

- The current tenant must be an organisation (not the platform schema).
- The caller must carry a `ID_ATTRIBUTE_ID`.
- A `UserProfile` row must exist in the current tenant for that identity and
  `enabled` must be `true`. The enabled profile is the authoritative membership.
- A missing or disabled profile fails with `SecurityException` and a neutral
  detail.
- It does **not** read the `Organisation.enabled` column. The spec defines
  admission as an enabled organisation-scoped user profile; enabling/disabling
  the organisation is an object permission (`UPDATE_FULL`), and a Steward must be
  able to reach it. This is recorded as an open question in §10.
- It runs before the relationship and matrix for organisation-scoped checks. It
  is not `getRoles` and a `READ` check is not a substitute.

`checkOrganisationAccess` reads through `SessionOperations.withStatelessSession`
when it is not already inside a service session. It never opens a transaction.

#### 2.1.4 `resolveRelationship` — the cache seam

This is the separable, costly method required by spec §4.7. It is the only place
that resolves a relationship; it is not inlined in `checkObjectPermission`.

```
internal fun resolveRelationship(
    clazz: KClass<out PermissibleEntity>,
    id: UUID?,
): Uni<Relationship>
```

It returns one `Relationship` and nothing else. It does not look up the
permission and does not decide the outcome. A later cache wraps this method; this
feature does not.

Call path for a non-create check:

1. `checkObjectPermission(permission, clazz, id)` validates the id and the
   authenticated caller.
2. It calls `resolveRelationship(clazz, id)` once.
3. It looks up `(governingEntity(clazz), permission, relationship)` in the
   matrix.
4. It returns `Unit` or `SecurityException`.

For a create, it calls `resolveRelationship(clazz, id)` with the identifier that
is known (which may be `null`) and uses the same matrix path.

Resolution rules, in order:

1. **Registered type.** Map `clazz` to its governing entity. The registered map
   for this feature is: `Organisation` → itself; `AuthenticationProfile` → itself;
   `OrganisationIdentityProvider`, `UserProfile`, `OrganisationRole`,
   `IdentityProviderIndex` → `Organisation`. Any other `PermissibleEntity` is
   unregistered and resolves to `NONE` (fail closed). Do not keep a `when` with a
   catch-all that returns `Unit` or `STEWARD`.
2. **Platform-role short-circuit.** Before any database call, map the roles on
   `SecurityIdentity.roles`:
   - `PFM_ORGANISATION_PROVISIONING` → `STEWARD` on `Organisation` and the
     entities it governs;
   - `PFM_AUTHENTICATION_PROFILE_ADMIN` → `STEWARD` on `AuthenticationProfile`;
   - any other role, including `PFM_PLATFORM_ADMIN`, confers nothing until a
     decision exists (open question §10).
   A role present in the identity but not in this map confers nothing.
3. **Platform-scoped `AuthenticationProfile` (flow A).**
   - `id == getAuthenticationProfileId()` → `OWNER` (self).
   - otherwise, after the platform-role short-circuit, → `NONE`.
   - The matrix's `AFFILIATED` column for `AuthenticationProfile` is verified at
     the matrix level only. There is no peer-profile endpoint in this feature, so
     a peer relationship is not reachable from a production path. See §10.
4. **Organisation-scoped (flow B/C).**
   - For `Organisation`, a non-null `id` must equal the current tenant. A
     different identifier resolves to `NONE`; it must never evaluate another
     organisation. A null `id` is allowed for `CREATE` only.
   - For any governed entity, the object `id` is **not** used to resolve the
     relationship; the current organisation is the scope. This enforces "no
     row-level authorisation".
   - Call `checkOrganisationAccess()`. If it fails, the relationship resolution
     fails with the same `SecurityException`.
   - Run the one precursor query (below) and map the facts:
     - enabled profile and named `OWNER` → `OWNER`;
     - enabled profile and no named owner → `AFFILIATED`;
     - no profile or disabled profile → `NONE`.
   - The platform-role short-circuit runs before this query.
5. **Null identifier on a non-create** is rejected before resolution by
   `checkObjectPermission` (see §2.1.5). `resolveRelationship` itself treats a
   null id as "create or not known" and does not query by it.

#### 2.1.5 `checkObjectPermission(permission, clazz, id): Uni<Unit>`

- If `permission != CREATE` and `id == null`, fail with `IllegalArgumentException`
  (a caller defect, not an authorisation outcome). The helper
  `checkObjectDelete(id)` must pass `id`, not `null`; this is the defect fix.
- If the caller is not authenticated, fail with `SecurityException`.
- Call `resolveRelationship(clazz, id)` once.
- Look up the matrix for the governing entity:
  - permission absent → `SecurityException`;
  - relationship not granted that permission → `SecurityException`;
  - otherwise → `Unit`.
- There is no special case that returns `Unit` for a type other than the
  registered types. An unregistered type fails closed.

#### 2.1.6 The matrices

Declare both matrices once in code, keyed by the governing entity, then
`Permission`, then the set of relationships that hold it. A permission not in the
map is not permitted.

**Organisation** (spec §10.1):

| Permission | Relationships |
| --- | --- |
| `READ` | `STEWARD`, `OWNER`, `AFFILIATED` |
| `READ_FULL` | `STEWARD`, `OWNER` |
| `UPDATE` | `STEWARD`, `OWNER` |
| `UPDATE_FULL` | `STEWARD` |
| `CREATE` | `STEWARD` |
| `DELETE` | `STEWARD`, `OWNER` |

**AuthenticationProfile** (spec §10.2):

| Permission | Relationships |
| --- | --- |
| `READ` | `STEWARD`, `OWNER`, `AFFILIATED` |
| `READ_FULL` | `STEWARD`, `OWNER` |
| `UPDATE` | `STEWARD`, `OWNER` |
| `UPDATE_FULL` | `STEWARD` |
| `CREATE` | `STEWARD` |
| `DELETE` | `STEWARD` |

The Team, Project, Process and ProcessInstance matrices are **not** declared.

#### 2.1.7 `getRoles(): Uni<Set<Role>>` — presentation only

Fix the `FIXME` and make the `OWNER` branch reachable.

- Start with the platform roles present on `SecurityIdentity.roles`.
- If the current tenant is an organisation and `checkOrganisationAccess()` passes,
  add `ORG_ORGANISATION_USER`.
- If `resolveRelationship(Organisation::class, tenantId)` returns `OWNER`, add
  `ORG_ORGANISATION_OWNER`. A platform `STEWARD` does not fabricate an
  organisation-owner presentation role.
- Do not fabricate Project, Process or Team presentation roles.
- `getRoles` is never an authorisation input and is not used by any check.

#### 2.1.8 Helper family

Keep six top-level inline helpers, named by the base/full vocabulary:

- `checkObjectCreate(id: UUID? = null)`
- `checkObjectRead(id: UUID)`
- `checkObjectReadFull(id: UUID)`
- `checkObjectUpdate(id: UUID)`
- `checkObjectUpdateFull(id: UUID)`
- `checkObjectDelete(id: UUID)`

Also keep the object-argument overloads that derive the id and throw
`IllegalArgumentException` when it is missing. `checkObjectDelete(id)` passes
`id`; no helper passes `null`. Remove `checkObjectAccess` (it becomes
`checkOrganisationAccess()`). Do not add a helper that takes a parent object.
`checkObjectReadLimited` / `checkObjectUpdateLimited` do not exist.

### 2.2 Services and session style

All services use the **existing** persistence style:

- writes: `SessionOperations.withStatelessTransaction { session -> ... }`;
- reads: `SessionOperations.withStatelessSession { session -> ... }`;
- **never** `@Transactional` on a service or authoriser method (it starts a
  transaction for reads).

The authoriser is called inside the service's session and does not open its own
transaction. A permitted check changes no state.

The in-scope service changes are:

| File / method | Change |
| --- | --- |
| `OrganisationService.create` | `CREATE` on `Organisation`; the identifier may be null. Do not call the nested `addIdentityProvider` path, which would re-check `UPDATE` on an organisation that does not yet exist. Persist the organisation first, then add providers under the create privilege, or make provider creation part of the same create. The provisioning flow that calls this is out of scope. |
| `OrganisationService.get` | Replace the `TODO()`. Base `READ` on `Organisation`; additionally require `READ_FULL` when the request hydrates the identity-provider configuration. Return the base projection unless `READ_FULL` was established. |
| `OrganisationService.getSetting` / `getSettings(keys)` | Base `READ` on `Organisation`. |
| `OrganisationService.getSettings()` | `READ_FULL` on `Organisation` (the full settings collection). See the annotation question in §10. |
| `OrganisationService.state` | Base `READ` on `Organisation`; drop the `checkRole(ROLE_ORGANISATION_OWNER)` branch. The sign-in path uses the existing private escalation, not this service check. |
| `OrganisationService.addIdentityProvider` | Base `UPDATE` on `Organisation`. The current base `checkObjectUpdate` is correct; it must not become `UPDATE_FULL`. |
| `OrganisationService.getIdentityProviders` / `getIdentityProvider` | **`READ_FULL` on `Organisation`**, not base `READ` (defect fix). The existing private escalation covers the unauthenticated sign-in reads. |
| `OrganisationService` enable/disable | `UPDATE_FULL` on `Organisation` (Steward only), through the named `Organisation.enabled` update. |
| Owner management (`addOwner` / `removeOwner`) | Base `UPDATE` on `Organisation`; one transaction; advance the organisation version; refuse removing the last owner. This is a model invariant, not an authorisation rule. |
| `AuthenticationProfileService.get` / `getOrganisations` | **`READ_FULL` on the caller's own `AuthenticationProfile`**, not base `READ` (the own email is `READ_FULL`). Correct the inverted null check: return the found profile and fail only when it is absent. |
| `AuthenticationProfileService.create` | `CREATE` on `AuthenticationProfile`. Do not describe or add a provisioning caller. |
| `AuthenticationProfileService.updatePersonalInformation` | Base `UPDATE` on the caller's own profile. Apply only attributes whose `@AttributeScope.update` is `NORMAL` (for example `email`). Do not write `name` (`update = NONE`) or `enabled` (`update = FULL`). |
| `AuthenticationProfileService` delete (if present) | `DELETE` on `AuthenticationProfile` (Steward only). No delete endpoint is added by this feature. |
| `UserProfileService.getSetting` / `getSettings(keys)` | Self read constrained to the authenticated identity; the governing `Organisation` admission is still required. |
| `UserProfileService.updateSetting` | Self-service on the authenticated identity, or base `UPDATE` on `Organisation` for an administrator. |

**Email.** `AuthenticationProfile.email` is resolved like any other attribute:
the relationship and permission decide whether the caller may read or write it,
and `@AttributeScope(read = FULL, update = NORMAL)` records the scope. There is
no claim sync and no email escalation in this approach. The existing sign-in
helper may create or fetch the caller's own profile, but it must not add
claim-sync or email-precedence logic; if it is touched, correct the inverted
issuer/subject comparison and nothing more.

**Owner/member consequence.** On `Organisation`, an owner holds base `UPDATE`
(add an identity provider, manage owners) but not `UPDATE_FULL` (enable/disable
the organisation). A member holds `READ` only.

### 2.3 Data entities — existing entities

Apply the field annotations exactly as below. The annotation types already exist
at `common/common-core/src/main/kotlin/ai/hamoni/common/core/annotation/Security.kt`
(`@PermissionScope(governedBy = …)`, `AccessScope` and `@field:AttributeScope`);
do not change that file.

**`AuthenticationProfile`** — complete the partially applied scopes:

| Field | Read | Update |
| --- | --- | --- |
| `name` | `NORMAL` | `NONE` |
| `email` | `FULL` | `NORMAL` |
| `enabled` | `FULL` | `FULL` |
| `issuer`, `issuerSubject` | `NONE` (proposed; current code says `FULL`) | `NONE` |
| `organisations` | `FULL` | `NONE` |
| `id`, `created`, `updated` | inherited | `NONE` (from `KeyedEntity`) |
| `familyName`, `givenName` | uncertain | uncertain |

**`Organisation`** — add the missing field scopes:

| Field | Read | Update |
| --- | --- | --- |
| `name` | `NORMAL` | `NORMAL` |
| `enabled` | `NORMAL` | `FULL` |
| `settings` | `NORMAL` | `NORMAL` |
| `identityProviders` | `FULL` | `NORMAL` |
| `id`, `created`, `updated` | inherited | `NONE` (from `KeyedEntity`) |

**`OrganisationIdentityProvider`** — complete the field scopes:

| Field | Read | Update |
| --- | --- | --- |
| `name` | `NORMAL` | `NORMAL` |
| `url`, `clientId`, `enabled`, `order` | `FULL` | `NORMAL` |
| `clientSecret` | `NONE` (write-only) | `NORMAL` |
| `id`, `created`, `updated` | inherited | `NONE` |

Keep the existing `@PermissionScope(governedBy = Organisation::class)`.

**`IdentityProviderIndex`** — add `@PermissionScope(governedBy = Organisation::class)`.
Do not add attribute scopes; it is read only inside the sign-in escalation.

### 2.4 Data entities — new organisation-scoped model

**`UserProfile`** (`data/UserProfile.kt`) — one row per identity per organisation.
Extend `KeyedEntity` (assigned `id`, no generated value, `created`/`updated`) and
implement `PermissibleEntity` and `SettingsEntity<UserProfileSetting>`.

| Field | Type | Notes |
| --- | --- | --- |
| `id` | `UUID` | The UUIDv5 identity; assigned; no cross-schema foreign key. |
| `enabled` | `Boolean` | Authoritative membership; default true; written only by directory/provisioning sync (out of scope here). |
| `settings` | `MutableList<UserProfileSetting>` | Per-person locale components. |
| `created`, `updated` | `Instant` | Inherited. |

No name or email: those stay on the platform `AuthenticationProfile`. No
organisation id: the schema is the organisation.

**`UserProfileSetting`** — `@Embeddable`, implements
`SettingsHolderEntity<UserProfileSettingKey<*>>`: `key` (converted), `value`
(text), `created`, `updated`. `@CollectionTable(name = "user_profile_setting",
joinColumns = [JoinColumn(name = "user_profile_id")])`; unique
`(user_profile_id, key)`.

**`UserProfileSettingKey`** — a closed sealed hierarchy mirroring the
organisation locale keys: `Country` (`country`), `Language` (`language`),
`Timezone` (`timezone`), with the same codes, defaults, text conversion,
`fromCode`, converter and serializer pattern as `OrganisationSettingKey`. Do not
include the organisation sign-in keys.

**`OrganisationRole`** (`data/OrganisationRole.kt`) — the named owner record.
Extend `KeyedEntity`, implement `PermissibleEntity`, and annotate
`@PermissionScope(governedBy = Organisation::class)`.

| Field | Type | Notes |
| --- | --- | --- |
| `id` | `UUID` | Assigned technical identifier. |
| `identityId` | `UUID` | The named owner; no cross-schema foreign key. |
| `role` | `OrganisationRoleType` | Stored as a constrained string; only `OWNER` now. |
| `created`, `updated` | `Instant` | Inherited. |

`@Table(name = "organisation_role")`; unique `(identity_id, role)`. No separate
`identity_id` index (the unique index leads with it). Adding or removing a row
advances the owning organisation's `updated` in the same transaction.

**Annotations for the new entities:**

- `UserProfile`: `@PermissionScope(governedBy = Organisation::class)`;
  `enabled` is `read = NORMAL, update = FULL`; `settings` is
  `read = NORMAL, update = NORMAL`; `id`/`created`/`updated` are `update = NONE`.
- `OrganisationRole`: `@PermissionScope(governedBy = Organisation::class)`;
  `id`, `identityId`, `role` `update = NONE`; `identityId` and `role`
  `read = NORMAL`.

### 2.5 Repositories and the precursor query

Declare named queries on the owning entity and execute them from the repository
(CODING-STANDARDS §10); do not build JPQL inline in the service.

- `UserProfileRepository` (`RecordRepository.Reactive.CustomId<UserProfile,
  UUID>`): explicit `insert`/`update`/`delete`, `findByIdentity`, `isEnabled`,
  and the effective-setting query.
- `OrganisationRoleRepository`: `isOwner`, `findOwners`, explicit
  `add`/`remove` (insert/delete).
- **One precursor query** in the current tenant returns the caller's enabled-profile
  flag and named-owner role without loading a lazy collection. Map the facts as
  in §2.1.4. The platform-role short-circuit runs before it. A missing profile
  fails admission; an authentication-profile pointer is never proof of access.
  It may be used only as a cheap negative pre-filter.

The effective user setting is resolved in **one named query**: two left joins
(the profile's own setting and the organisation's setting) with `COALESCE`, and
`key.default` applied in the service when both are absent. It projects the value;
it does not hydrate the settings collection or join unrelated settings.

### 2.6 Documentor and the annotations

Add a build-time documentor (not an annotation processor now) that:

1. resolves each entity's governing scope — `@PermissionScope.governedBy`, else
   the type itself when it implements `PermissibleEntity`;
2. builds the base and full read/update sets from `@AttributeScope`, defaulting
   both axes to `NORMAL`;
3. emits the per-entity attribute table the authorisation page consumes, so prose
   and matrix cannot drift;
4. validates that a `FULL` attribute has a matching `READ_FULL` / `UPDATE_FULL`
   matrix row, and reports a non-permissible entity left unscoped (embeddables
   and value objects are skipped).

Because the annotations use `BINARY` retention, the scan reads **class files** at
build time; runtime reflection cannot see them. The documentor's output is
consumed by the docs build. Placement is the Build team's; the proposal is a task
beside the matrix code.

### 2.7 Proposed changes to the governing documents (spec §14)

These are carried by this plan and applied with the build. **Do not edit the
documents during design.**

- **`ARCHITECTURE-DECISIONS.md`** — add a record for the six data permissions and
  four relationships (base/full vocabulary; `STEWARD` / `OWNER` / `AFFILIATED` /
  `NONE`); add a record for the stateless `SessionOperations` persistence/session
  style (not `@Transactional`); refine ADR-0056 for the `email` scope
  (`READ_FULL`, person-owned update).
- **`CODING-STANDARDS.md`** — record the data-permission vocabulary, the
  attribute-scope annotations, and the `SessionOperations` session style.
- **`API-AND-DATABASE.md`** — update the email/identity-attribute wording and the
  attribute scopes. No change to isolation.

The existing ADRs this feature relies on are referenced, not restated: ADR-0022,
ADR-0023, ADR-0024, ADR-0041, ADR-0043, ADR-0047, ADR-0052, ADR-0054, ADR-0056,
ADR-0064 and ADR-0066.

## 3 · Screens

None. This is a backend and documentation feature; there is no
`specs/0001-Platform authorisation model-screens/` directory.

| Screen | File | What to implement |
| --- | --- | --- |
| — | — | None. |

## 4 · Frontend changes

None. No component, service, route or state changes. `getRoles` remains a
presentation projection; it is not an authorisation source. HTTP rendering of a
failed check is out of scope.

## 5 · Data model and migrations

All new tables are in the **organisation schema**; there is no global-schema
change. The entities follow the existing record model: assigned identifiers,
explicit `insert`/`update`/`delete`, explicit fetches, no lazy loading, no
cascades and no `orphanRemoval` reliance.

### 5.1 `user_profile`

| Column | Type | Notes |
| --- | --- | --- |
| `id` | UUID, primary key | Assigned (UUIDv5 identity); not generated; no cross-schema foreign key. |
| `enabled` | boolean, not null, default true | Authoritative membership; a change advances `updated` in the same transaction. |
| `created` | timestamp (UTC) | |
| `updated` | timestamp (UTC) | The version used by a later cache. |

`settings` is an `@ElementCollection` over `user_profile_setting`; the primary key
covers the identity lookup, so no separate `enabled` index is added.

### 5.2 `user_profile_setting`

| Column | Type | Notes |
| --- | --- | --- |
| `user_profile_id` | UUID | Join column to `user_profile`. |
| `key` | string | Converted `UserProfileSettingKey`; unique per profile. |
| `value` | text | Nullable; absent means inherit. |
| `created` | timestamp (UTC) | |
| `updated` | timestamp (UTC) | |

Unique `(user_profile_id, key)`. No global uniqueness.

### 5.3 `organisation_role`

| Column | Type | Notes |
| --- | --- | --- |
| `id` | UUID, primary key | Assigned technical identifier. |
| `identity_id` | UUID | The named owner; no cross-schema foreign key. |
| `role` | constrained string | `OWNER` now. |
| `created` | timestamp (UTC) | |
| `updated` | timestamp (UTC) | |

Unique `(identity_id, role)`. No separate `identity_id` index. Adding or removing
a row advances the owning organisation's `updated` in the same transaction.

### 5.4 Settings keys

`UserProfileSettingKey` mirrors `Country`, `Language` and `Timezone` from
`OrganisationSettingKey`, including `fromCode`, the JPA converter and the Kotlin
serializer. The effective value per key is **user profile setting → organisation
setting → key default**, resolved by one named query as in §2.5.

### 5.5 Migrations

- Forward-only, generated from the JPA model with the existing schema-export
  command (ADR-0067), for both database variants (H2 and MySQL/MariaDB).
- Applied to every organisation schema by the existing split; no global migration.
- Additive only (ADR-0058): the three new tables and their unique constraints; no
  destructive change. An applied migration is never edited.
- The provisioning flow that creates `user_profile` rows is **out of scope**; this
  feature provides the tables and the repository, not the flow.

## 6 · API changes

**No new REST resource, endpoint or OpenAPI shape.** The authoriser throws
`SecurityException`; how that is rendered is out of scope (spec §4.3 and §2). No
new problem type, exception or mapper is added. No endpoint is added for
`getRoles`. The services that already exist gain the checkpoints in §2.2; no
endpoint-to-permission table is invented.

## 7 · Tests to implement

Follow CODING-STANDARDS §16: `@QuarkusTest` with `@RunOnVertxContext` /
`UniAsserter` and AssertJ, RestAssured only where the API itself is under test,
`@TestSecurity` for service/repository tests, Given-When-Then, `@DisplayName`,
and an injected clock. Relationship derivation is tested **without caching**.

### 7.1 Authoriser behaviour — `SecurityTest.kt` / `PlatformAuthoriserTest.kt`

Positive:

- a Steward passes every permission on the entity they steward;
- an Owner passes `READ`, `READ_FULL` and `UPDATE`;
- an Affiliated principal passes `READ` and fails `READ_FULL`;
- a permitted check returns `Unit` and changes no state;
- `resolveRelationship` returns one relationship, and `checkObjectPermission`
  uses the matrix row for that relationship;
- creation with a null identifier is permitted where the matrix allows it;
- `getRoles` returns the derived subset and the `OWNER` branch is reachable.

Negative:

- a `NONE` principal is not permitted any permission;
- an Affiliated principal is not permitted `READ_FULL`;
- a permission absent from the matrix is denied, even for a higher relationship;
- a non-create check with a null identifier fails;
- a failed check returns `SecurityException`, not a special-cased response;
- an unregistered `PermissibleEntity` type fails closed;
- a platform role not in the map confers nothing.

### 7.2 Defect regression tests

- `getAuthenticationProfileId` reads `ID_ATTRIBUTE_ID`, not
  `ID_ATTRIBUTE_SYSTEM`.
- `checkObjectDelete(id)` passes the supplied id; a delete without an identifier
  fails as a caller defect.
- `checkObjectPermission` does not allow an unregistered non-`Organisation`
  type.
- `checkOrganisationAccess` is implemented: an enabled profile passes, a missing
  or disabled profile fails.
- `getRoles` no longer returns a hard-coded set; the named-owner branch is
  reachable.
- `getIdentityProviders` / `getIdentityProvider` require `READ_FULL`
  (`OrganisationIdentityProvider` uses the `Organisation` matrix).
- `AuthenticationProfileService.get` requires `READ_FULL` on the caller's own
  profile and returns the found profile (inverted null check corrected).

### 7.3 Matrices and annotations

- the Organisation and AuthenticationProfile matrices match spec §10;
- `email` is `read = FULL, update = NORMAL`; a person may update it, a peer may
  not read it;
- `name` is `update = NONE`; `enabled` is `update = FULL`;
- `clientSecret` is never read (`read = NONE`);
- a `FULL` attribute without a matching matrix row fails documentor validation;
- a non-permissible unscoped entity is reported; embeddables/value objects are
  skipped;
- absent `@AttributeScope` yields `NORMAL`/`NORMAL`; `governedBy` resolves the
  governing scope; an absent `@PermissionScope` on a `PermissibleEntity` governs
  itself.

### 7.4 Persistence and settings — integration

- `UserProfile` / `OrganisationRole` repositories: `findByIdentity`, `isEnabled`,
  `isOwner`, `findOwners`, explicit add/remove, last-owner refusal, version
  advance on role add/remove.
- Admission: enabled profile admitted; missing profile fails; disabled profile
  fails; a pointer present but profile missing/disabled grants nothing.
- Effective settings: user override wins; absent user value inherits the
  organisation value; both absent yield the key default; one component overridden
  while another is inherited; removing a setting reverts to the organisation.
- Named update: a normal entity update cannot change `Organisation.enabled`; the
  named update changes it and sets `updated`.
- Isolation: the authoriser evaluates only the request tenant; an organisation
  identifier that differs from the tenant resolves to `NONE`.

### 7.5 Service checkpoints

- `OrganisationService`: create with identity providers uses one create
  checkpoint and does not re-check `UPDATE` on a non-existent organisation; `get`
  replaces the `TODO` with base `READ` and full read only when hydrating identity
  providers; `getSetting`/`getSettings(keys)` are base `READ`; `getSettings()` is
  `READ_FULL`; `state` is base `READ` with no owner-role branch;
  `addIdentityProvider` is base `UPDATE`; enable/disable is `UPDATE_FULL` via the
  named update; owner management is base `UPDATE`, version-advancing and refuses
  the last owner.
- `AuthenticationProfileService`: `get` corrects the inverted null check and uses
  `READ_FULL`; `updatePersonalInformation` applies `email` under base `UPDATE`
  and refuses `name`/`enabled`; `create` uses `CREATE`.
- `UserProfileService`: self read/update constrained to the authenticated
  identity; administrator update is base `UPDATE` on `Organisation`; removing a
  setting reverts.
- A service that branches on a `Role` directly instead of calling the authoriser
  fails the guard.

### 7.6 Documentation

- The authorisation page renders per entity type and relationship, is generated
  from or verified against the code matrix, and the docs build completes without
  AsciiDoc errors or warnings.

### 7.7 Not tested here

- No relationship-cache tests: caching is a later spec.
- No row-level-authorisation tests: the framework has no row-level checks.
- No provisioning-flow tests: provisioning is out of scope.
- No HTTP/exception-rendering tests: rendering is out of scope.

## 8 · Sequencing

The current tree is the starting point. There is no migration/refactor gate and no
dependency on a future Quarkus version; the existing `SessionOperations` style is
used as it stands.

**Phase 1 — authoriser, data model and annotations (one reviewable change).**

1. `PlatformAuthoriser`: enums, identity fixes, `resolveRelationship`,
   `checkOrganisationAccess`, `checkObjectPermission`, the matrices, `getRoles`,
   the six helpers, removal of `checkObjectAccess`, and the defect fixes in
   §7.2.
2. The new `UserProfile`, `UserProfileSetting`, `UserProfileSettingKey`,
   `OrganisationRole`, `OrganisationRoleType`, repositories and forward-only
   migrations. The data model lands with the authoriser so no service is switched
   to a missing model.
3. Apply the field annotations to `AuthenticationProfile`, `Organisation`,
   `OrganisationIdentityProvider`, `IdentityProviderIndex`, `UserProfile` and
   `OrganisationRole`.
4. Unit and integration tests for the matrices, relationship seam, admission,
   projections, annotations and defects.

**Phase 2 — service checkpoints.**

1. Organisation-scoped service checkpoints (§2.2), including the `READ_FULL` fixes
   for identity providers and the `AuthenticationProfileService` own-profile read.
2. The effective-settings service and self-service settings.
3. Organisation `enabled` named update and owner management.
4. Service, repository and API-security tests.

**Phase 3 — documentation and the governing-document changes.**

1. The documentor (§2.6) emitting and validating the attribute table.
2. The authorisation page and the security documentation, with the generated or
   verified matrix.
3. Apply the proposed governing-document changes in §2.7 with the build.

Nothing in Phase 1 depends on Phase 2 or Phase 3. The relationship cache is **not**
a phase of this feature; it is a later spec.

## 9 · Risks and uncertainties

- **Relationship seam.** The resolution must stay a single method returning a
  `Relationship` and must not fold in the permission. If it is inlined again, the
  later cache cannot be added without duplication. Mitigation: the defect test
  asserts `checkObjectPermission` calls `resolveRelationship` and uses the matrix.
- **No cache.** The costly resolution runs per check. This is accepted for this
  feature; the cache is deferred and must not be pre-built.
- **AuthenticationProfile peer read.** The matrix has an `AFFILIATED` column, but
  this feature has no peer-profile endpoint and the platform-scoped flow resolves
  self or a platform role. The `AFFILIATED` column is verified at the matrix level
  and reserved for a later organisation-scoped peer read. See §10.
- **Admission and `Organisation.enabled`.** §2.1.3 follows the spec's wording
  (enabled `UserProfile`) and does not make `Organisation.enabled` an admission
  input. If the intent is that a disabled organisation blocks members but not a
  Steward, the admission rule needs an explicit decision. See §10.
- **Platform-role mapping.** Only the two mappings in §2.1.4 are defined;
  `PFM_PLATFORM_ADMIN` confers nothing. Mapping it is a security-model decision.
- **Base/full projections.** The concrete projection types are not fixed by the
  spec. `AuthenticationProfileHeader` currently includes `email` and must not be
  used for a base read. See §10.
- **Partial annotations.** `AuthenticationProfile.familyName`/`givenName`, the
  read scope of `issuer`/`issuerSubject`, and the `update` axis of the
  `OrganisationIdentityProvider` fields are not fully specified. Do not invent
  them; see §10.
- **Settings read scope.** The applied scope says `Organisation.settings` is
  `read = NORMAL`, while `OrganisationService.getSettings()` requires `READ_FULL`.
  Treat the service rule as the stronger service-level check; confirm the
  annotation (§10).
- **Documentor extraction.** `BINARY` retention is invisible to runtime
  reflection, so the documentor must scan class files at build time.
- **Stale tests.** Existing tests reference outdated authoriser method names.
  Rewrite them with the new shape; do not preserve them as evidence.
- **Scope creep.** The previous approach pulled in caching, provisioning,
  claim-sync and ADRs that do not exist in the governing documents. Those are
  removed; do not reintroduce them.

## 10 · Open questions

1. **Base/full mappings.** Which concrete projection types implement the base
   read? The proposal is a name-only Authentication Profile base projection
   (identifier and display name; **not** `AuthenticationProfileHeader`, which
   includes `email`), an Organisation base projection without identity-provider
   configuration, and an Organisation Identity Provider base projection of `name`
   only. Confirm the types and the settings rule (`settings` is annotated
   `NORMAL` but `getSettings()` requires `READ_FULL`).
2. **Partial annotations.** The approved set does not settle
   `AuthenticationProfile.familyName`/`givenName`, the read scope of
   `AuthenticationProfile.issuer`/`issuerSubject` (current code says `FULL`, this
   plan proposes `NONE`), or the `update` axis of the
   `OrganisationIdentityProvider` fields. Confirm before applying; do not rely on
   the `NORMAL` default for these.
3. **Phasing.** Confirm the proposed Phase 1 (authoriser + data model +
   annotations), Phase 2 (service checkpoints) and Phase 3 (documentation). The
   plan deliberately removes the earlier migration/refactor gate; if the team
   wants a smaller Phase 1, the data model can move to Phase 2, but then
   `checkOrganisationAccess` and organisation-scoped checks must stay unwired until
   it lands.
4. **AuthenticationProfile peer read.** Does the `AFFILIATED` column apply to a
   peer's profile in the current organisation, or is Authentication Profile
   self/platform-role only (flow A)? The spec's matrix includes Affiliated, but
   no peer-profile endpoint is in scope. This plan treats Affiliated as
   matrix-level verification only.
5. **Admission and the organisation state.** The spec's admission rule is an
   enabled `UserProfile`. Confirm that `Organisation.enabled` is **not** an
   admission input, so a Steward can still reach `UPDATE_FULL` on a disabled
   organisation.
6. **Platform-role mapping.** Confirm `PFM_ORGANISATION_PROVISIONING` → `STEWARD`
   on Organisation and `PFM_AUTHENTICATION_PROFILE_ADMIN` → `STEWARD` on
   Authentication Profile, and that `PFM_PLATFORM_ADMIN` confers no grant until a
   decision is made.


