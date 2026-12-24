# Review — Platform authorisation model (feature 0001)

| Field | Value |
| --- | --- |
| Feature | `0001` — Platform authorisation model |
| Review owner | Build Lead |
| Started | 2026-12-18 |
| Finalised | 2026-12-24 |

**Status log.**

| Date/time | Status | Who |
| --- | --- | --- |
| 2026-12-18 | Not built | Build Lead |
| 2026-12-18 | Phase 1 built | Build Lead |
| 2026-12-18 | Phase 1 approved | Build Lead |
| 2026-12-23 | Phase 2 built | Build Lead |
| 2026-12-24 13:27 | Phase 2 approved | Tim Hurman |
| 2026-12-24 13:27 | Complete | Tim Hurman |

**Scope.** The build review and quality record for feature `0001`: accepted build
deviations, findings in the approved spec and implementation approach,
build-process observations, quality-control considered items and follow-up
proposals. The spec and implementation approach remain frozen unless the user
explicitly re-opens or directs a change.

## 1 · Build summary

Phase 1 was built and approved. Phase 2 (platform authoriser and service
checkpoints) is implemented, including QA remediation, the missed organisation
role prerequisite validation identified during review, and the layer-correct
exception and validation-method corrections. The full control-room suite passes
(261 tests, 0 failures); Spotless passes (Kotlin and Java). The final
quality-control gate passed and the feature is complete.

## 2 · Accepted build deviations

| Date | Area / document | Deviation | Reason / user decision |
| --- | --- | --- | --- |
| 2026-12-21 | `Relationship`, `Permission` | Moved from nested enums in `PlatformAuthoriser` to top-level enums in `common/common-core/.../Security.kt`. | Hibernate HQL cannot resolve nested enum literals; user accepted. |
| 2026-12-21 | `PermissibleRepo` | Lives in `common/common-core/.../data/Objects.kt`, not `Security.kt`/`data/Entity.kt`, as a single `evaluateRelationship(objectId: UUID?, identityId: UUID, defaultOrganisationId: UUID? = null): Uni<Relationship>` contract. The nullable default-organisation parameter is bound directly by the Organisation/AuthenticationProfile queries; null makes that condition false. | Data-layer contract belongs in common data; user accepted unified nullable signature. |
| 2026-12-21 | Repository queries | Relationship and role queries are dynamically registered/executed at startup rather than declared through compile-time `@Query` annotations; they still return `Relationship`/`Role` directly and are validated by real-data repository tests. The processor limitation and workaround reason are kept in inline comments at the repository registration/query sites (not in `ISSUES.md`). | Hibernate 8.0.0.CR2 annotation processor rejects the required qualified enum literals with joins; user accepted workaround and inline documentation. |
| 2026-12-21 | `PlatformAuthoriser.getRoles()` | Returns `Uni<Set<Role>>`: system identity returns mapped passed roles; standard handling starts with invalid tenant → `ServiceException`, missing caller → `SecurityException`, not-created/not-initialised → `ServiceException`, disabled/error → logged `ResourceLogger.authorisationError` plus `SecurityException`, empty rows → `NotAuthorisedException`, success builds the effective role set. The outer failure handler logs `rolesError`, maps handled `ServiceException`s to `NotAuthorisedException` (403) and other failures (including repository exceptions) to `Exception("unknown error", cause)` (500) to avoid organisation enumeration. This intentionally breaks the general propagate-handled-exception rule and is documented inline at the transform. | User rewrote `getRoles()`; the approach's blanket `SecurityException` contract was wrong (review finding 22), and the boundary handler must hide internal failure detail. |
| 2026-12-21 | `getObjectRelationshipOrganisation` | A bare/unmatched system identity is denied with `NotAuthorisedException`; a system identity outside its minted tenant fails with `SecurityException`; the `id == null` guard applies before the system branch. Other system branches may still resolve `NONE`. | User approved explicit failure for system identities without a matching role/scope. Organisation ids are always preassigned as the tenant id, so null is invalid for Organisation for every caller. |
| 2026-12-21 | `Organisation.roles` / `RoleEntity.roles` | Changed from `MutableSet` to `MutableList`; `PlatformAuthoriser.getRoles()` remains a `Set<Role>`. | Organisation.roles manages an ordered list of role grants; `getRoles` returns the set of effective roles a caller holds. User directed this. |
| 2026-12-21 | `OrganisationService.state()` | Propagates any `ServiceException` (or subclass) unchanged; wraps only unmapped technical failures as `ServiceException` with the original cause. | User: `ServiceException` is the handled application-exception root; already-handled failures must not be rewrapped. |
| 2026-12-22 | Test identities and identifiers | `@TestSecurityRoles` has no `id` parameter; standard-user tests use `@TestSecurity(user = IDENTITY_DEFAULT\|IDENTITY_ALTERNATE)` with `IdType.USER`, and `Base.kt` maps those labels to the base default/alternate identity UUIDs. System identities retain passed roles and the on-behalf-of principal. Tests use base `default*`/`alternate*` organisation/identity values and per-test `UUID.randomUUID()` ids, with no shared fixed UUID constants. | User-led test setup correction; fixed UUID constants risk cross-test pollution. Documented in `CODING-STANDARDS.md` §16.5/§16.6. |
| 2026-12-21 | `resource/OrganisationResources.kt` | The `GET /organisation/roles` endpoint and hydration changes to `identityProviders`/`settings` are not part of Phase 2; they are the user's separate work under separate checking. | User decision; spec/approach Phase 2 remains without API/resource changes. |
| 2026-12-24 | Organisation role-holder validation | `OrganisationService.create` now validates supplied role-holder prerequisites before persistence through `Organisation.Repo.createValidatePrerequisiteUsersAndTeams(userIds: Set<UUID>, teamIds: Set<UUID>): Uni<Unit>`. Individual holders need an existing `UserProfile` row (enabled state not filtered); any Team holder fails until the Team model/table exists. The check query returns a database boolean internally; the repository maps failure to `RepositoryValidationException` and success to `Unit`. `SecurityHelpers.createOrganisation` platform-user/UserProfile creation remains a documented TODO for the future platform-user path. | QA-spotted missed requirement; user directed service validation before persistence, repository data-access check/pass-through and a separate exception hierarchy (`RepositoryException`/`RepositoryValidationException`); accepted as an addition to the frozen plan. |
| 2026-12-24 | `OrganisationIdentityProvider` attribute scopes | `url` and `order` use read `NORMAL`, while `spec §10.3.2` lists `FULL`; `enabled` uses read `FULL` and matches the spec. | User confirmed `url` is needed for sign-in and `order` is read back, so both are `NORMAL`; `enabled` is not read back by the sign-in methods and remains `FULL`. Spec finding 7 records the plan-side correction. |

## 3 · Spec and approach findings

### Phase 1 — role and membership data model, hydration and schema

1. **Enum persistence specified through converters and `@SerialName` codes.**
   `spec §6.2.2` and `impl Phase 1 Data changes` mapped `role` and `holderType` as stable
   `@SerialName` code strings through `RoleConverter` and `RoleHolderTypeConverter`, with the
   implementation also invoking the converter methods directly. The coding rules require a
   persisted `enum class` to use `@Enumerated(EnumType.STRING)` storing the enum constant name;
   `@SerialName` is the wire representation only. The spec §14 proposal for a stable-code
   converter standard was also wrong.

2. **Element-collection equality described as a keyless natural-key exception.**
   `spec §6.2.2`, `spec §14` and the `impl` described an `@ElementCollection` row as the
   documented exception using its natural key. It should be stated as equality on its compound
   business key — for `OrganisationRole`, `(role, holderId, holderType)`.

3. **Wrong file placement for `OrganisationRole`.**
   `impl Phase 1 Data changes` placed `OrganisationRole` in `data/Entity.kt`. It is
   organisation-specific and belongs in `data/Organisation.kt` beside the owning aggregate.

4. **Unique constraint omitted `organisation_id`.**
   `spec §6.2.2` and `impl` defined `uk_organisation_role` on `(role, holder_type, holder_id)`
   and the spec explicitly said including `organisation_id` was pointless overhead. The unique
   constraint must include `organisation_id`.

5. **Singular foreign-key names.**
   `spec §6.2.2` and `impl` named the collection foreign keys `fk_organisation_role` and
   `fk_user_profile_setting`. They must be plural: `fk_organisation_roles` and
   `fk_user_profile_settings`.

6. **Redundant index and wrong unique-column order.**
   `spec §6.2.2` and `impl` added `idx_organisation_role_holder` on
   `(holder_type, holder_id)` and ordered `uk_organisation_role` as
   `(role, holder_type, holder_id)`. A unique constraint creates its own index; the separate
   index should not have been specified, and the unique constraint should be ordered
   `(organisation_id, holder_type, holder_id, role)` so it serves the holder lookup while
   enforcing the full grant tuple, with an inline comment explaining the order.

7. **Wrong read scope for `OrganisationIdentityProvider.url` and `.order`.**
   `spec §10.3.2` specified read scope `FULL` for `url` and `order`. The URL is
   needed for sign-in and `order` is read back, so both should be `NORMAL`; the
   entity annotations use `NORMAL` for both. `enabled` is `FULL` in the spec and
   annotations (confirmed not read back by the sign-in methods). The spec remains
   frozen; the read-scope correction is recorded for the plan team.

8. **Create-flow sequence and `!!` in the Phase 1 pseudocode.**
   `impl Phase 1 Service changes` showed `checkObjectCreate(organisation)` and used
   `organisation.id!!` in the setting and role inserts. The flow should use the id-taking
   `checkObjectCreate<Organisation>(organisationId)` and assign `organisation.id` only
   immediately before `insert`, with no `!!`.

9. **Collection gate versus row-field read scope.**
   `spec §10.3.5` sets `OrganisationRole` row fields to read `NORMAL` while
   `Organisation.roles` and `OrganisationHydration.ROLES` require `READ_FULL`. Assessed as
   consistent because the collection gate governs, but the attribute documentation needs to
   keep the collection-gate rule explicit so an individual role row is not read as independently
   readable with `READ`.

### Phase 2 — platform authoriser and service checkpoints

10. **Repository relationship API specified as two methods with manual string mapping.**
    `impl Phase 2 Data changes` prescribed `@Query relationshipCode(...): Uni<String>` plus a
    default `evaluateRelationship` wrapper that mapped `'STEWARD'`/`'OWNER'`/`'AFFILIATED'`/
    `'NONE'` through `Relationship.valueOf` with a `NONE` fallback. This makes the
    implementation do Hibernate's enum mapping, conflicts with the coding standards, and the
    approach wording did not make the concrete two-method shape clear enough to be challenged
    at review. Each repository should have one `@Query evaluateRelationship(objectId,
    identityId, defaultOrganisationId): Uni<PlatformAuthoriser.Relationship>` whose HQL returns
    the `Relationship` enum directly.

11. **Non-common `selfOwner` query parameter.**
    The `AuthenticationProfile` relationship query introduced a Kotlin-derived
    `selfOwner: Boolean` parameter, outside the common three parameters `(objectId, identityId,
    defaultOrganisationId)`. This should have been rejected at review; only the three common
    parameters should exist.

12. **"Agreed" HQL was not validated against the Hibernate version in use.**
    The Phase 2 HQL in the approach used shorthand enum literals (`INDIVIDUAL`, `PFM_*`,
    `ORG_*`), entity joins (`join UserProfile caller`, `left outer join UserProfile target`)
    and join `ON` conditions that Hibernate 8.0.0.CR2 compile-time tooling rejects. The
    approach presented the HQL as agreed but gave no indication that it had been compiled or
    tested.

13. **Nested `Relationship` enum cannot be resolved by Hibernate HQL enum literals.**
    The approach specified repository `@Query` HQL returning `PlatformAuthoriser.Relationship`
    values directly, but `Relationship` is an inner enum of `PlatformAuthoriser`. Hibernate
    resolves an HQL enum literal prefix with `classForName`; the dotted prefix
    `ai.hamoni.control_room.PlatformAuthoriser.Relationship` is not its JVM binary name
    (`ai.hamoni.control_room.PlatformAuthoriser$Relationship`), so named-query validation fails
    with `Could not interpret path expression '…Relationship.OWNER'` at startup and during
    schema export. For direct HQL enum mapping, `Relationship` must be a top-level enum
    (moving `Permission` with it is a consistency choice, not required by HQL); the approach
    placed both as nested enums and did not account for this.

14. **`PermissibleRepo` placed in `Security.kt` rather than `data/Entity.kt`.**
    `impl Phase 2 Data changes` directed the `PermissibleRepo` interface to be declared in
    `Security.kt` beside `PlatformAuthoriser`. It is the repository contract implemented by the
    entity repositories and belongs with the other common entity/repository definitions in
    `data/Entity.kt`. Placing it in the security file coupled the data layer upward and was not
    challenged at review. The developer followed the approach literally.

15. **Phase 2 data-backed tests were not written alongside the repository queries.**
    The `AuthenticationProfileRepoTest` specified for `data/PlatformTest.kt` was absent, along
    with the other Phase 2 tests and the `Base.kt` test-support changes. The constant-query
    enum-mapping probe was also not backed by a data test. The developer instead spent
    roughly 1h20m inspecting Hibernate internals and mutating the queries experimentally before
    being stopped. (Remediation: a data-backed probe test,
    `AuthenticationProfileRepoTest` in `data/PlatformTest.kt`, has been added.)

28. **Organisation role-holder prerequisites were not validated on creation.**
    The approved spec deferred holder validation to future role-management interfaces, but
    `OrganisationService.create` could persist supplied role rows whose individual `holderId`
    had no `UserProfile` (or whose Team id could not exist yet). QA spotted the gap during
    close-out. It is now implemented on the create path as recorded in accepted deviation
    `2026-12-24`: the service validates holder prerequisites before persistence through an
    `Organisation.Repo` existence check, while `SecurityHelpers.createOrganisation` platform
    user/UserProfile creation remains a separately documented `TODO` awaiting the platform-user
    design. The approved spec was not edited.

## 4 · Build process and standards observations

16. **Out-of-scope decomposition from a QC `!!` proposal.**
    In Phase 1, a quality-control proposal to remove `!!` led to extracting a private
    `insertIdentityProvider` helper from the public `addIdentityProvider`. This violated the
    decomposition rule and changed an out-of-scope method. The relative precedence of the
    `!!` rule (which has narrow legitimate uses) and the decomposition rule remains
    unresolved.

17. **No build review or deviation record.**
    Corrections required by review (for example the single-method repository return) diverge
    from the approved implementation approach. There was no build review, change or deviation
    record in place, so deviations were being agreed directly with the user and captured here.
    (Resolved by introducing `specs/REVIEW-TEMPLATE.md` and this feature review record.)

18. **File locations were specified incorrectly in the plan.**
    Two placements had to be corrected during review: `OrganisationRole` was placed in
    `data/Entity.kt` instead of the organisation-specific `data/Organisation.kt` (Phase 1),
    and `PermissibleRepo` was placed in `Security.kt` instead of the common data contracts in
    `data/Entity.kt` (Phase 2). Files must be located properly and the implementation approach
    must state accurate locations; otherwise the user has to correct basic file placement and
    it is quicker for the user to do the work directly.

19. **Parameterised Quarkus reactive tests need the `DefaultUniAsserter` pattern.**
    Quarkus's `@RunOnVertxContext` `UniAsserter` injection does not support parameterised test
    methods (its test-method invoker accepts only zero parameters or a single `UniAsserter`
    parameter), and changing Quarkus core is not an option. The working default is to create a
    `DefaultUniAsserter`, drive the fixture and assertions through `asserter.execute` /
    `asserter.assertThat`, and await the combined `asserter.asUni()` once via
    `VertxContextSupport.subscribeAndAwait { asserter.asUni() }`. (Now recorded in
    `CODING-STANDARDS.md` §16.1.)

20. **Use the expanded Mutiny operator form, never the Uni/Multi shortcuts.**
    Reactive chains must use the explicit operator form — for example `onItem().transform()`
    rather than `Uni.map()`, `onItem().transformToUni()` rather than `flatMap()`, and the
    matching expanded operators instead of other shortcut methods such as `replaceWith`.
    This was not followed in Phase 2 work: `AuthenticationProfileRepoTest`'s fixture chain
    used `replaceWith(Unit)` and was converted to the expanded form during cleanup.
    (Now recorded in `CODING-STANDARDS.md` §12/§17.)

21. **Log through the message-logger interface; never create a raw `Logger` instance.**
    Logging is registered as `@LogMessage` methods on the Java `@MessageLogger` interface
    (the Control Room's `ResourceLogger` in `src/main/java/ai/hamoni/control_room`) and called
    through its `.LOGGER` constant (`ResourceLogger.LOGGER`). Do not create a
    `Logger.getLogger(...)` field in a class. Phase 2 added a raw logger to
    `PlatformAuthoriser` for the `getRoles()` state diagnostics; the pre-existing
    `SchemaExportCommand` and `JsonSchemaGenerateCommand` also used raw loggers. The
    Phase 2 raw logger was replaced with registered `ResourceLogger` message methods and
    the standards were updated in `CODING-STANDARDS.md` §14.

22. **`getRoles()` exception contract wrongly wraps technical failures as `SecurityException`.**
    `impl Phase 2` specified that every denial/no-access path in `getRoles()`, including a
    failed organisation-state lookup, returns the common `SecurityException` with an optional
    cause. That conflates an authorisation decision with an unexpected database/technical
    failure. `SecurityException` represents an actual security concern or access denial, not
    any exception raised inside a security-related method; database and technical failures
    should propagate so the framework maps them as technical errors. The implementation was
    corrected during the build to distinguish denial outcomes from technical failures; the
    final `getRoles()` boundary handler hides handled failures as 403 and lets unmapped
    failures become 500 (accepted deviation above). The exception taxonomy was added to
    `CODING-STANDARDS.md` §1.2.

23. **Test identity setup planned through a new `TestSecurityRoles.id` parameter and fixed UUID constants.**
    The Phase 2 testing approach proposed adding an `id` value to the custom
    `@TestSecurityRoles` annotation to set `ID_ATTRIBUTE_ID`, and the initial tests used
    hard-coded UUID constants widely for default/alternate organisations and identities.
    Fixed test identifiers risk cross-test pollution and encourage constants where data should
    be generated, while `@TestSecurity` already has a `user` attribute for the caller label.
    The accepted build approach is to keep `@TestSecurityRoles` unchanged, use
    `@TestSecurity(user = IDENTITY_DEFAULT|IDENTITY_ALTERNATE)` with `@TestSecurityRoles(type =
    IdType.USER)` and have the test augmentor map those labels to the base default/alternate
    identity UUIDs; the base class supplies the shared default/alternate organisation and
    identity values, and other test ids are generated per test/case. (Recorded in
    `CODING-STANDARDS.md` §16.5/§16.6.)

24. **Implementation approach over-specified implementation mechanics.**
    The Phase 2 approach named a private `denied()` helper and prescribed exception wrapping
    and control-flow code in pseudocode, which the build implemented literally even though the
    approach was meant to be directional. Pseudocode should state conditions, required order
    and failure outcomes, not helper signatures or exception mechanics. The implementation
    approach template now has a companion `IMPL-TEMPLATE-GUIDE.md` defining the directional
    bounds and pseudocode rules.

25. **Implementation approach test map prescribed exact test method names.**
    The Phase 2 approach's §3 test map locked test method names, data classes and
    parameterisation details; many drifted from the resulting tests. The accepted approach is
    to scope tests by spec scenario, required behaviour/cases and layer, leaving test
    implementation names/parameterisation to the build. Recorded in
    `IMPL-TEMPLATE-GUIDE.md`.

26. **Repository validation failed with a service-layer exception, and the missing type was
    not escalated.**
    The new repository prerequisite check originally failed with `ServiceException`, which
    violates the layer-correct exception rule and hid the fact that no repository-layer
    exception type existed. This should have been a stop-and-ask point rather than borrowing
    an existing service type. The user introduced `LocationAwareApplicationException`,
    `RepositoryException` and `RepositoryValidationException`; `PlatformAuthoriser.getRoles()`
    now hides only handled `ServiceException`s as 403 and leaves repository exceptions to the
    generic failure path. `CODING-STANDARDS.md` §1.2/§7 now require layer-owned exception types
    and stopping to propose a type when none exists.

27. **Validation checks return failed `Uni`/`Uni<Unit>`, not a Boolean for the service to
    branch on.**
    The prerequisite check was reworked from `Uni<Boolean>`/count comparisons to a repository
    check that returns `Uni<Unit>` on success and fails the `Uni` with a repository exception,
    using argument sets so distinctness is the caller's responsibility. The database boolean
    existence query remains internal. `OrganisationService.create` chains the check before
    the flattened create body. `CODING-STANDARDS.md` §12/§17 records the validation-method
    contract and anti-pattern; `API-AND-DATABASE.md` §4.8 records the API/service/repository/
    database boundary ownership (with the API-input validation rule restored after an initial
    over-narrow deletion). The conditional/polymorphic foreign-key proposal was dropped as
    out of scope.

## 5 · QA considered items

Quality-control proposals that were **not** actioned. Acted or accepted proposals are not
recorded. Quality-control reads this section before proposing; a deferred item may be
re-proposed when its trigger applies, a rejected item must not be repeated otherwise. This
section is the quality-control considered-items log for this feature.

One quality-control proposal is deferred; none are rejected.

| Date | Phase | Item | Resolution | Trigger / reason |
| --- | --- | --- | --- | --- |
| 2026-12-24 | Phase 2 | Add HTTP exception mapping for `RepositoryValidationException`. | Deferred | Not reachable on a request path today: the validation check is wrapped on the create path and only called from internal provisioning. Re-propose when provisioning or role management is exposed on a request path. |

## 6 · Follow-up proposals

- **Workaround documentation consistency.** `CODING-STANDARDS.md` §5 still states that a
  temporary upstream workaround is recorded in `ISSUES.md` with a removal condition, while
  the Phase 2 query workaround uses inline comments (user decision). Decide whether §5 should
  be generalised or retain the `ISSUES.md` requirement for upstream issues that have a
  tracked resolution.
- **Feature 0002 documents.** The plan team should apply the split template/guide rules to
  feature 0002 before completion; they were intentionally not touched in this change.
