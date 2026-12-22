/*
 * Hamoni: Cloud workflow platform
 * Copyright (C) 2026 Hamoni Limited
 *
 * Unless you have received this program directly from Hamoni Limited pursuant to
 * the terms of a commercial license agreement with Hamoni Limited, then this
 * program is licensed to you under the terms of version 3 of the GNU Affero
 * General Public License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package ai.hamoni.control_room.data

import ai.hamoni.common.core.Relationship
import ai.hamoni.control_room.ControlRoomTest
import ai.hamoni.control_room.Role
import ai.hamoni.control_room.RoleFixture
import ai.hamoni.control_room.TestTenant
import ai.hamoni.control_room.WithDatabaseProfile
import ai.hamoni.control_room.fixtureOrganisation
import ai.hamoni.control_room.fixtureOrganisationRole
import ai.hamoni.control_room.fixtureUserProfile
import ai.hamoni.control_room.initialisers.DatabaseUpdater
import ai.hamoni.control_room.insertFixture
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.quarkus.test.security.TestSecurity
import io.quarkus.test.vertx.DefaultUniAsserter
import io.quarkus.test.vertx.RunOnVertxContext
import io.quarkus.test.vertx.UniAsserter
import io.quarkus.vertx.VertxContextSupport
import jakarta.inject.Inject
import jakarta.persistence.Convert
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.time.Instant
import java.util.UUID
import java.util.stream.Stream

/**
 * Behaviour of [OrganisationRole].
 */
class OrganisationRoleTest {
    @Test
    fun `role equality and hashCode use the full grant tuple`() {
        // Given
        val holderId = UUID.fromString("11111111-1111-1111-1111-111111111111")
        val role = OrganisationRole(Role.ORG_ORGANISATION_OWNER, holderId, RoleHolderType.INDIVIDUAL).apply {
            created = Instant.parse("2026-01-01T00:00:00Z")
            updated = created
        }
        val sameGrant = OrganisationRole(Role.ORG_ORGANISATION_OWNER, holderId, RoleHolderType.INDIVIDUAL).apply {
            created = Instant.parse("2026-02-01T00:00:00Z")
            updated = created
        }

        // When / Then
        assertThat(role).isEqualTo(sameGrant)
        assertThat(role.hashCode()).isEqualTo(sameGrant.hashCode())
        assertThat(role).isNotEqualTo(
            OrganisationRole(Role.ORG_ORGANISATION_MEMBER, holderId, RoleHolderType.INDIVIDUAL)
        )
        assertThat(role).isNotEqualTo(
            OrganisationRole(Role.ORG_ORGANISATION_OWNER, UUID.randomUUID(), RoleHolderType.INDIVIDUAL)
        )
        assertThat(role).isNotEqualTo(
            OrganisationRole(Role.ORG_ORGANISATION_OWNER, holderId, RoleHolderType.TEAM)
        )
    }

    @Test
    fun `the role grant enums are mapped as enum strings`() {
        // When / Then
        assertThat(
            OrganisationRole::class.java.getDeclaredField("role").getAnnotation(Enumerated::class.java)?.value
        ).isEqualTo(EnumType.STRING)
        assertThat(
            OrganisationRole::class.java.getDeclaredField("holderType").getAnnotation(Enumerated::class.java)?.value
        ).isEqualTo(EnumType.STRING)
        assertThat(
            OrganisationRole::class.java.getDeclaredField("role").getAnnotation(Convert::class.java)
        ).isNull()
        assertThat(
            OrganisationRole::class.java.getDeclaredField("holderType").getAnnotation(Convert::class.java)
        ).isNull()
    }
}

/**
 * Behaviour of the [UserProfile] membership entity and its empty settings structure.
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
class UserProfileTest : ControlRoomTest() {
    @Inject
    internal lateinit var userProfileRepository: UserProfile.Repo

    @Test
    @DisplayName("userProfileSettingKey/empty: define no concrete setting key")
    @TestSecurity
    fun definesNoConcreteSettingKey() {
        // When / Then
        assertThat(UserProfileSettingKey::class.java.permittedSubclasses?.toList()).isNullOrEmpty()
    }

    @Test
    @DisplayName("userProfileSettingKey/fromCode: reject every code")
    @TestSecurity
    fun fromCodeRejectsEveryCode() {
        // Given
        val codes = listOf("locale", "language", "timezone", "unknown", "")

        // When / Then
        codes.forEach { code ->
            assertThatThrownBy { UserProfileSettingKey.fromCode(code) }
                .isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Test
    @DisplayName("userProfile/persist: read back an enabled user profile by its identifier")
    @TestSecurity
    @RunOnVertxContext
    fun persistsAndReadsBack(asserter: UniAsserter) {
        // Given
        val id = UUID.randomUUID()
        val profile = UserProfile(enabled = true).apply {
            this.id = id
            created = Instant.parse("2026-01-01T00:00:00Z")
            updated = created
        }
        asserter.execute<Void> {
            SessionOperations.withStatelessTransaction { _ ->
                userProfileRepository.insert(profile)
            }
        }

        // When
        val supplier = {
            SessionOperations.withStatelessSession { _ ->
                userProfileRepository.findById(id)
            }
        }

        // Then
        asserter.assertThat(supplier) { result ->
            val found = result ?: error("user profile was not found")
            assertThat(found.id).isEqualTo(id)
            assertThat(found.enabled).isTrue()
        }
    }
}

/**
 * Behaviour of the persistence mapping for [Organisation.roles].
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
class OrganisationRolePersistenceTest : ControlRoomTest() {
    @Inject
    internal lateinit var organisationRepository: Organisation.Repo

    @Inject
    internal lateinit var userProfileRepository: UserProfile.Repo

    private val organisationId = ControlRoomTest.defaultOrganisationUuid

    @Test
    @DisplayName("organisationRole/persist: read back the mapped grant and its timestamps")
    @TestSecurity
    @RunOnVertxContext
    fun readsBackMappedRoleRow(asserter: UniAsserter) {
        // Given
        val created = Instant.parse("2026-01-01T00:00:00Z")
        val updated = Instant.parse("2026-01-02T00:00:00Z")
        val holderId = UUID.fromString("22222222-2222-2222-2222-222222222222")
        val organisation = fixtureOrganisation(organisationId, true).apply {
            this.created = created
            this.updated = updated
        }
        val role = fixtureOrganisationRole(
            RoleFixture(Role.ORG_ORGANISATION_OWNER, holderId, RoleHolderType.INDIVIDUAL),
            created = created,
            updated = updated,
        )
        asserter.execute<Unit> {
            insertFixture(
                organisationRepository = organisationRepository,
                userProfileRepository = userProfileRepository,
                organisation = organisation,
                roles = listOf(role),
            )
        }

        // When
        val supplier = {
            SessionOperations.withStatelessSession { _ ->
                organisationRepository.dynamicScopeFind(organisationId, setOf(OrganisationHydration.ROLES))
            }
        }

        // Then
        asserter.assertThat(supplier) { result ->
            assertThat(result.roles).hasSize(1)
            val stored = result.roles.single()
            assertThat(stored.role).isEqualTo(Role.ORG_ORGANISATION_OWNER)
            assertThat(stored.holderId).isEqualTo(holderId)
            assertThat(stored.holderType).isEqualTo(RoleHolderType.INDIVIDUAL)
            assertThat(stored.created).isEqualTo(created)
            assertThat(stored.updated).isEqualTo(updated)
        }
    }
}

/**
 * The fixture data and expected outcome for one [Organisation.Repo.evaluateRelationship] case.
 */
data class OrganisationRelationshipCase(
    val description: String,
    val organisationId: UUID,
    val organisationEnabled: Boolean,
    val identityId: UUID,
    val callerUserProfileEnabled: Boolean?,
    val roles: List<RoleFixture>,
    val defaultOrganisationId: UUID,
    val expectedRelationship: Relationship,
)

/**
 * The fixture data and expected outcome for one [Organisation.Repo.getRolesHeld] case.
 */
data class OrganisationRolesCase(
    val description: String,
    val organisationId: UUID,
    val organisationEnabled: Boolean,
    val identityId: UUID,
    val callerUserProfileEnabled: Boolean?,
    val roles: List<RoleFixture>,
    val defaultOrganisationId: UUID,
    val expectedRoles: List<Role>,
)

/**
 * The fixture data and expected outcome for one [UserProfile.Repo.evaluateRelationship] case.
 */
data class UserProfileRelationshipCase(
    val description: String,
    val organisationEnabled: Boolean,
    val identityId: UUID,
    val callerUserProfileEnabled: Boolean?,
    val targetUserProfileEnabled: Boolean?,
    val roles: List<RoleFixture>,
    val objectId: UUID?,
    val expectedRelationship: Relationship,
    val crossOrganisation: Boolean = false,
    val callerUserProfileInSecondSchema: Boolean = false,
)

/**
 * Behaviour of [Organisation.Repo.evaluateRelationship] and [Organisation.Repo.getRolesHeld].
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
class OrganisationRepoTest : ControlRoomTest() {
    @Inject
    internal lateinit var organisationRepository: Organisation.Repo

    @Inject
    internal lateinit var userProfileRepository: UserProfile.Repo

    @ParameterizedTest(name = "evaluateRelationship/{0}")
    @MethodSource("relationshipCases")
    @RunOnVertxContext
    @TestSecurity
    fun returnsExpectedRelationship(testCase: OrganisationRelationshipCase) {
        val asserter = DefaultUniAsserter()

        // Given
        asserter.execute<Unit> {
            insertFixture(
                organisationRepository = organisationRepository,
                userProfileRepository = userProfileRepository,
                organisation = fixtureOrganisation(testCase.organisationId, testCase.organisationEnabled),
                callerUserProfile = testCase.callerUserProfileEnabled?.let { enabled ->
                    fixtureUserProfile(testCase.identityId, enabled)
                },
                roles = testCase.roles.map { fixtureOrganisationRole(it) },
            )
        }

        // When
        val provider = {
            SessionOperations.withStatelessSession { _ ->
                organisationRepository.evaluateRelationship(
                    testCase.organisationId,
                    testCase.identityId,
                    testCase.defaultOrganisationId,
                )
            }
        }

        // Then
        asserter.assertThat(provider) { relationship ->
            assertThat(relationship).isEqualTo(testCase.expectedRelationship)
        }

        VertxContextSupport.subscribeAndAwait {
            asserter.asUni()
        }
    }

    @ParameterizedTest(name = "getRolesHeld/{0}")
    @MethodSource("rolesCases")
    @RunOnVertxContext
    @TestSecurity
    fun returnsExpectedRoles(testCase: OrganisationRolesCase) {
        val asserter = DefaultUniAsserter()

        // Given
        asserter.execute<Unit> {
            insertFixture(
                organisationRepository = organisationRepository,
                userProfileRepository = userProfileRepository,
                organisation = fixtureOrganisation(testCase.organisationId, testCase.organisationEnabled),
                callerUserProfile = testCase.callerUserProfileEnabled?.let { enabled ->
                    fixtureUserProfile(testCase.identityId, enabled)
                },
                roles = testCase.roles.map { fixtureOrganisationRole(it) },
            )
        }

        // When
        val provider = {
            SessionOperations.withStatelessSession { _ ->
                organisationRepository.getRolesHeld(testCase.identityId, testCase.defaultOrganisationId)
            }
        }

        // Then
        asserter.assertThat(provider) { roles ->
            assertThat(roles).containsExactlyInAnyOrderElementsOf(testCase.expectedRoles)
        }

        VertxContextSupport.subscribeAndAwait {
            asserter.asUni()
        }
    }

    companion object {
        @JvmStatic
        private fun relationshipCases(): Stream<OrganisationRelationshipCase> {
            val defaultOrganisationId = ControlRoomTest.defaultOrganisationUuid
            val nonDefaultOrganisationId = UUID.fromString("11111111-1111-1111-1111-111111111111")
            val identityId = UUID.fromString("22222222-2222-2222-2222-222222222222")
            val ownerRole = RoleFixture(Role.ORG_ORGANISATION_OWNER, identityId, RoleHolderType.INDIVIDUAL)
            val provisioningRole =
                RoleFixture(Role.PFM_ORGANISATION_PROVISIONING, identityId, RoleHolderType.INDIVIDUAL)
            return Stream.of(
                OrganisationRelationshipCase(
                    description = "enabled default organisation owner: owner",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(ownerRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.OWNER,
                ),
                OrganisationRelationshipCase(
                    description = "enabled default organisation provisioning: steward",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(provisioningRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.STEWARD,
                ),
                OrganisationRelationshipCase(
                    description = "enabled default organisation owner and provisioning: steward",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(ownerRole, provisioningRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.STEWARD,
                ),
                OrganisationRelationshipCase(
                    description = "enabled default organisation no role: affiliated",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = emptyList(),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.AFFILIATED,
                ),
                OrganisationRelationshipCase(
                    description = "provisioning in non-default organisation: affiliated",
                    organisationId = nonDefaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(provisioningRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.AFFILIATED,
                ),
                OrganisationRelationshipCase(
                    description = "owner in non-default organisation: owner",
                    organisationId = nonDefaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(ownerRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.OWNER,
                ),
                OrganisationRelationshipCase(
                    description = "disabled organisation with owner role: none",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = false,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(ownerRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
                OrganisationRelationshipCase(
                    description = "missing caller profile with owner role: none",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = null,
                    roles = listOf(ownerRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
                OrganisationRelationshipCase(
                    description = "disabled caller profile with owner role: none",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = false,
                    roles = listOf(ownerRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
                OrganisationRelationshipCase(
                    description = "team-held owner role: affiliated",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(ownerRole.copy(holderType = RoleHolderType.TEAM)),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.AFFILIATED,
                ),
                OrganisationRelationshipCase(
                    description = "unrelated platform role with membership: affiliated",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(
                        RoleFixture(
                            Role.PFM_AUTHENTICATION_PROFILE_ADMIN,
                            identityId,
                            RoleHolderType.INDIVIDUAL,
                        )
                    ),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.AFFILIATED,
                ),
            )
        }

        @JvmStatic
        private fun rolesCases(): Stream<OrganisationRolesCase> {
            val defaultOrganisationId = ControlRoomTest.defaultOrganisationUuid
            val nonDefaultOrganisationId = UUID.fromString("11111111-1111-1111-1111-111111111111")
            val identityId = UUID.fromString("22222222-2222-2222-2222-222222222222")
            val ownerRole = RoleFixture(Role.ORG_ORGANISATION_OWNER, identityId, RoleHolderType.INDIVIDUAL)
            val userAdminRole = RoleFixture(Role.ORG_USER_ADMIN, identityId, RoleHolderType.INDIVIDUAL)
            val provisioningRole =
                RoleFixture(Role.PFM_ORGANISATION_PROVISIONING, identityId, RoleHolderType.INDIVIDUAL)
            val authenticationProfileAdminRole = RoleFixture(
                Role.PFM_AUTHENTICATION_PROFILE_ADMIN,
                identityId,
                RoleHolderType.INDIVIDUAL,
            )
            val platformAdminRole = RoleFixture(Role.PFM_PLATFORM_ADMIN, identityId, RoleHolderType.INDIVIDUAL)
            return Stream.of(
                OrganisationRolesCase(
                    description = "enabled caller with no roles: member sentinel",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = emptyList(),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = listOf(Role.ORG_ORGANISATION_MEMBER),
                ),
                OrganisationRolesCase(
                    description = "individual owner role: owner",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(ownerRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = listOf(Role.ORG_ORGANISATION_OWNER),
                ),
                OrganisationRolesCase(
                    description = "individual user admin role: user admin",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(userAdminRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = listOf(Role.ORG_USER_ADMIN),
                ),
                OrganisationRolesCase(
                    description = "individual owner and user admin roles: both",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(ownerRole, userAdminRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = listOf(Role.ORG_ORGANISATION_OWNER, Role.ORG_USER_ADMIN),
                ),
                OrganisationRolesCase(
                    description = "platform roles in enabled default organisation: both",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(provisioningRole, authenticationProfileAdminRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = listOf(
                        Role.PFM_ORGANISATION_PROVISIONING,
                        Role.PFM_AUTHENTICATION_PROFILE_ADMIN,
                    ),
                ),
                OrganisationRolesCase(
                    description = "platform roles in non-default organisation: member sentinel",
                    organisationId = nonDefaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(provisioningRole, authenticationProfileAdminRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = listOf(Role.ORG_ORGANISATION_MEMBER),
                ),
                OrganisationRolesCase(
                    description = "platform admin role only: member sentinel",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(platformAdminRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = listOf(Role.ORG_ORGANISATION_MEMBER),
                ),
                OrganisationRolesCase(
                    description = "team-held owner role: member sentinel",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(ownerRole.copy(holderType = RoleHolderType.TEAM)),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = listOf(Role.ORG_ORGANISATION_MEMBER),
                ),
                OrganisationRolesCase(
                    description = "owner role in non-default organisation: owner",
                    organisationId = nonDefaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(ownerRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = listOf(Role.ORG_ORGANISATION_OWNER),
                ),
                OrganisationRolesCase(
                    description = "disabled organisation with owner role: empty",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = false,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(ownerRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = emptyList(),
                ),
                OrganisationRolesCase(
                    description = "missing caller profile with owner role: empty",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = null,
                    roles = listOf(ownerRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = emptyList(),
                ),
                OrganisationRolesCase(
                    description = "disabled caller profile with owner role: empty",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = false,
                    roles = listOf(ownerRole),
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRoles = emptyList(),
                ),
            )
        }
    }
}

/**
 * Behaviour of [UserProfile.Repo.evaluateRelationship].
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
class UserProfileRepoTest : ControlRoomTest() {
    @Inject
    internal lateinit var organisationRepository: Organisation.Repo

    @Inject
    internal lateinit var userProfileRepository: UserProfile.Repo

    @Inject
    internal lateinit var databaseUpdater: DatabaseUpdater

    private val secondOrganisationId = UUID.fromString("55555555-5555-5555-5555-555555555555")
    private var secondOrganisationCreated = false

    @AfterEach
    fun resetTenantAndSecondOrganisation() {
        if (secondOrganisationCreated) {
            dataSource.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.execute("DROP SCHEMA IF EXISTS \"$secondOrganisationId\" CASCADE")
                }
            }
            secondOrganisationCreated = false
        }
        TestTenant.id = ControlRoomTest.defaultOrganisationId
    }

    @ParameterizedTest(name = "evaluateRelationship/{0}")
    @MethodSource("relationshipCases")
    @RunOnVertxContext
    @TestSecurity
    fun returnsExpectedRelationship(testCase: UserProfileRelationshipCase) {
        val asserter = DefaultUniAsserter()

        // Given
        val callerUserProfile = testCase.callerUserProfileEnabled?.let { enabled ->
            fixtureUserProfile(testCase.identityId, enabled)
        }
        val roles = testCase.roles.map { fixtureOrganisationRole(it) }
        if (testCase.crossOrganisation) {
            asserter.execute<Unit> {
                insertFixture(
                    organisationRepository = organisationRepository,
                    userProfileRepository = userProfileRepository,
                    organisation = fixtureOrganisation(
                        ControlRoomTest.defaultOrganisationUuid,
                        testCase.organisationEnabled,
                    ),
                    callerUserProfile = callerUserProfile,
                    roles = roles,
                )
            }
            asserter.execute<Unit> {
                secondOrganisationCreated = true
                databaseUpdater.updateOrganisation(secondOrganisationId.toString())
            }
            asserter.execute<Unit> {
                TestTenant.id = secondOrganisationId.toString()
                val secondCallerUserProfile =
                    if (testCase.callerUserProfileInSecondSchema &&
                        testCase.callerUserProfileEnabled != null
                    ) {
                        fixtureUserProfile(testCase.identityId, testCase.callerUserProfileEnabled)
                    } else {
                        null
                    }
                val targetUserProfile =
                    if (testCase.objectId != null && testCase.targetUserProfileEnabled != null) {
                        fixtureUserProfile(testCase.objectId, testCase.targetUserProfileEnabled)
                    } else {
                        null
                    }
                insertFixture(
                    organisationRepository = organisationRepository,
                    userProfileRepository = userProfileRepository,
                    organisation = fixtureOrganisation(secondOrganisationId, testCase.organisationEnabled),
                    callerUserProfile = secondCallerUserProfile,
                    targetUserProfile = targetUserProfile,
                )
            }
        } else {
            val targetUserProfile =
                if (testCase.objectId != null &&
                    testCase.objectId != testCase.identityId &&
                    testCase.targetUserProfileEnabled != null
                ) {
                    fixtureUserProfile(testCase.objectId, testCase.targetUserProfileEnabled)
                } else {
                    null
                }
            asserter.execute<Unit> {
                insertFixture(
                    organisationRepository = organisationRepository,
                    userProfileRepository = userProfileRepository,
                    organisation = fixtureOrganisation(
                        ControlRoomTest.defaultOrganisationUuid,
                        testCase.organisationEnabled,
                    ),
                    callerUserProfile = callerUserProfile,
                    targetUserProfile = targetUserProfile,
                    roles = roles,
                )
            }
        }

        // When
        val provider = {
            if (testCase.crossOrganisation) {
                TestTenant.id = secondOrganisationId.toString()
            }
            SessionOperations.withStatelessSession { _ ->
                userProfileRepository.evaluateRelationship(
                    testCase.objectId,
                    testCase.identityId,
                    ControlRoomTest.defaultOrganisationUuid,
                )
            }
        }

        // Then
        asserter.assertThat(provider) { relationship ->
            assertThat(relationship).isEqualTo(testCase.expectedRelationship)
        }

        VertxContextSupport.subscribeAndAwait {
            asserter.asUni()
        }
    }

    companion object {
        @JvmStatic
        private fun relationshipCases(): Stream<UserProfileRelationshipCase> {
            val identityId = UUID.fromString("22222222-2222-2222-2222-222222222222")
            val targetId = UUID.fromString("33333333-3333-3333-3333-333333333333")
            val ownerRole = RoleFixture(Role.ORG_ORGANISATION_OWNER, identityId, RoleHolderType.INDIVIDUAL)
            val userAdminRole = RoleFixture(Role.ORG_USER_ADMIN, identityId, RoleHolderType.INDIVIDUAL)
            return Stream.of(
                UserProfileRelationshipCase(
                    description = "individual organisation owner role and enabled target: steward",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = true,
                    roles = listOf(ownerRole),
                    objectId = targetId,
                    expectedRelationship = Relationship.STEWARD,
                ),
                UserProfileRelationshipCase(
                    description = "individual user admin role and enabled target: steward",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = true,
                    roles = listOf(userAdminRole),
                    objectId = targetId,
                    expectedRelationship = Relationship.STEWARD,
                ),
                UserProfileRelationshipCase(
                    description = "organisation owner role and self: steward",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = null,
                    roles = listOf(ownerRole),
                    objectId = identityId,
                    expectedRelationship = Relationship.STEWARD,
                ),
                UserProfileRelationshipCase(
                    description = "enabled self and organisation without steward role: owner",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = null,
                    roles = emptyList(),
                    objectId = identityId,
                    expectedRelationship = Relationship.OWNER,
                ),
                UserProfileRelationshipCase(
                    description = "enabled target caller and organisation: affiliated",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = true,
                    roles = emptyList(),
                    objectId = targetId,
                    expectedRelationship = Relationship.AFFILIATED,
                ),
                UserProfileRelationshipCase(
                    description = "organisation owner role with disabled target: steward",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = false,
                    roles = listOf(ownerRole),
                    objectId = targetId,
                    expectedRelationship = Relationship.STEWARD,
                ),
                UserProfileRelationshipCase(
                    description = "disabled target without steward role: none",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = false,
                    roles = emptyList(),
                    objectId = targetId,
                    expectedRelationship = Relationship.NONE,
                ),
                UserProfileRelationshipCase(
                    description = "disabled organisation with owner role: none",
                    organisationEnabled = false,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = true,
                    roles = listOf(ownerRole),
                    objectId = targetId,
                    expectedRelationship = Relationship.NONE,
                ),
                UserProfileRelationshipCase(
                    description = "disabled organisation and self: none",
                    organisationEnabled = false,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = null,
                    roles = emptyList(),
                    objectId = identityId,
                    expectedRelationship = Relationship.NONE,
                ),
                UserProfileRelationshipCase(
                    description = "disabled caller profile with owner role: none",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = false,
                    targetUserProfileEnabled = true,
                    roles = listOf(ownerRole),
                    objectId = targetId,
                    expectedRelationship = Relationship.NONE,
                ),
                UserProfileRelationshipCase(
                    description = "disabled caller profile and self: none",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = false,
                    targetUserProfileEnabled = null,
                    roles = emptyList(),
                    objectId = identityId,
                    expectedRelationship = Relationship.NONE,
                ),
                UserProfileRelationshipCase(
                    description = "missing caller profile with owner role: none",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = null,
                    targetUserProfileEnabled = true,
                    roles = listOf(ownerRole),
                    objectId = targetId,
                    expectedRelationship = Relationship.NONE,
                ),
                UserProfileRelationshipCase(
                    description = "null object identifier with user admin role: steward",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = null,
                    roles = listOf(userAdminRole),
                    objectId = null,
                    expectedRelationship = Relationship.STEWARD,
                ),
                UserProfileRelationshipCase(
                    description = "null object identifier without steward role: none",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = null,
                    roles = emptyList(),
                    objectId = null,
                    expectedRelationship = Relationship.NONE,
                ),
                UserProfileRelationshipCase(
                    description = "team-held user admin role ignored: affiliated",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = true,
                    roles = listOf(userAdminRole.copy(holderType = RoleHolderType.TEAM)),
                    objectId = targetId,
                    expectedRelationship = Relationship.AFFILIATED,
                ),
                UserProfileRelationshipCase(
                    description = "second organisation schema with missing caller profile: none",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = true,
                    roles = listOf(userAdminRole),
                    objectId = targetId,
                    expectedRelationship = Relationship.NONE,
                    crossOrganisation = true,
                ),
                UserProfileRelationshipCase(
                    description = "second organisation schema with caller, target and role only in default: affiliated",
                    organisationEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    targetUserProfileEnabled = true,
                    roles = listOf(userAdminRole),
                    objectId = targetId,
                    expectedRelationship = Relationship.AFFILIATED,
                    crossOrganisation = true,
                    callerUserProfileInSecondSchema = true,
                ),
            )
        }
    }
}
