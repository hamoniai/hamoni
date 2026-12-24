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
import ai.hamoni.control_room.WithDatabaseProfile
import ai.hamoni.control_room.fixtureAuthenticationProfile
import ai.hamoni.control_room.fixtureOrganisation
import ai.hamoni.control_room.fixtureOrganisationRole
import ai.hamoni.control_room.fixtureUserProfile
import ai.hamoni.control_room.insertFixture
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.quarkus.test.security.TestSecurity
import io.quarkus.test.vertx.DefaultUniAsserter
import io.quarkus.test.vertx.RunOnVertxContext
import io.quarkus.vertx.VertxContextSupport
import jakarta.inject.Inject
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.util.UUID
import java.util.stream.Stream

/**
 * The fixture data and expected outcome for one [AuthenticationProfile.Repo.evaluateRelationship] case.
 */
data class AuthenticationProfileRelationshipCase(
    val description: String,
    val organisationId: UUID,
    val organisationEnabled: Boolean,
    val authenticationProfileId: UUID,
    val authenticationProfileEnabled: Boolean,
    val identityId: UUID,
    val callerUserProfileEnabled: Boolean?,
    val roles: List<RoleFixture>,
    val objectId: UUID?,
    val defaultOrganisationId: UUID,
    val expectedRelationship: Relationship,
)

/**
 * Behaviour of [AuthenticationProfile.Repo.evaluateRelationship].
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
class AuthenticationProfileRepoTest : ControlRoomTest() {
    @Inject
    internal lateinit var authenticationProfileRepository: AuthenticationProfile.Repo

    @Inject
    internal lateinit var organisationRepository: Organisation.Repo

    @Inject
    internal lateinit var userProfileRepository: UserProfile.Repo

    @ParameterizedTest(name = "evaluateRelationship/{0}")
    @MethodSource("relationshipCases")
    @RunOnVertxContext
    @TestSecurity
    fun returnsExpectedRelationship(testCase: AuthenticationProfileRelationshipCase) {
        // The fixture seeds the default organisation (which always exists in production) and the
        // caller/role rows the query reads. The AuthenticationProfile row is seeded for fixture
        // parity and is not read by this relationship query.
        val asserter = DefaultUniAsserter()

        // Given
        asserter.execute<Unit> {
            insertFixture(
                organisationRepository = organisationRepository,
                authenticationProfileRepository = authenticationProfileRepository,
                userProfileRepository = userProfileRepository,
                organisation = fixtureOrganisation(testCase.organisationId, testCase.organisationEnabled),
                authenticationProfile = fixtureAuthenticationProfile(
                    testCase.authenticationProfileId,
                    testCase.authenticationProfileEnabled,
                ),
                callerUserProfile = testCase.callerUserProfileEnabled?.let { enabled ->
                    fixtureUserProfile(testCase.identityId, enabled)
                },
                roles = testCase.roles.map { fixtureOrganisationRole(it) },
            )
        }

        // When
        val provider = {
            SessionOperations.withStatelessSession { _ ->
                authenticationProfileRepository.evaluateRelationship(
                    testCase.objectId,
                    testCase.identityId,
                    testCase.defaultOrganisationId,
                )
            }
        }

        // Then
        asserter.assertThat(provider) { relationship ->
            assertThat(relationship)
                .isEqualTo(testCase.expectedRelationship)
        }

        VertxContextSupport.subscribeAndAwait {
            asserter.asUni()
        }
    }

    companion object {
        @JvmStatic
        private fun relationshipCases(): Stream<AuthenticationProfileRelationshipCase> =
            Stream.of(
                authenticationProfileRelationshipCase(
                    description = "enabled default organisation and admin role non-self: steward",
                    roles = { identityId, _ ->
                        listOf(individualRole(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, identityId))
                    },
                    objectId = { _, otherIdentityId -> otherIdentityId },
                    expectedRelationship = Relationship.STEWARD,
                ),
                authenticationProfileRelationshipCase(
                    description = "enabled default organisation and admin role self: steward",
                    roles = { identityId, _ ->
                        listOf(individualRole(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, identityId))
                    },
                    objectId = { identityId, _ -> identityId },
                    expectedRelationship = Relationship.STEWARD,
                ),
                authenticationProfileRelationshipCase(
                    description = "enabled default organisation and no role self: owner",
                    roles = { _, _ -> emptyList() },
                    objectId = { identityId, _ -> identityId },
                    expectedRelationship = Relationship.OWNER,
                ),
                authenticationProfileRelationshipCase(
                    description = "disabled default organisation and no role self: owner",
                    organisationEnabled = false,
                    roles = { _, _ -> emptyList() },
                    objectId = { identityId, _ -> identityId },
                    expectedRelationship = Relationship.OWNER,
                ),
                authenticationProfileRelationshipCase(
                    description = "disabled default organisation and admin role non-self: none",
                    organisationEnabled = false,
                    roles = { identityId, _ ->
                        listOf(individualRole(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, identityId))
                    },
                    objectId = { _, otherIdentityId -> otherIdentityId },
                    expectedRelationship = Relationship.NONE,
                ),
                authenticationProfileRelationshipCase(
                    description = "disabled caller profile and no role self: owner",
                    callerUserProfileEnabled = false,
                    roles = { _, _ -> emptyList() },
                    objectId = { identityId, _ -> identityId },
                    expectedRelationship = Relationship.OWNER,
                ),
                authenticationProfileRelationshipCase(
                    description = "disabled caller profile and admin role non-self: none",
                    callerUserProfileEnabled = false,
                    roles = { identityId, _ ->
                        listOf(individualRole(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, identityId))
                    },
                    objectId = { _, otherIdentityId -> otherIdentityId },
                    expectedRelationship = Relationship.NONE,
                ),
                authenticationProfileRelationshipCase(
                    description = "missing caller profile and no role self: owner",
                    callerUserProfileEnabled = null,
                    roles = { _, _ -> emptyList() },
                    objectId = { identityId, _ -> identityId },
                    expectedRelationship = Relationship.OWNER,
                ),
                authenticationProfileRelationshipCase(
                    description = "missing caller profile and admin role non-self: none",
                    callerUserProfileEnabled = null,
                    roles = { identityId, _ ->
                        listOf(individualRole(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, identityId))
                    },
                    objectId = { _, otherIdentityId -> otherIdentityId },
                    expectedRelationship = Relationship.NONE,
                ),
                authenticationProfileRelationshipCase(
                    description = "enabled default organisation and no role non-self: none",
                    roles = { _, _ -> emptyList() },
                    objectId = { _, otherIdentityId -> otherIdentityId },
                    expectedRelationship = Relationship.NONE,
                ),
                authenticationProfileRelationshipCase(
                    description = "team-held admin role non-self: none",
                    roles = { identityId, _ ->
                        listOf(
                            RoleFixture(
                                Role.PFM_AUTHENTICATION_PROFILE_ADMIN,
                                identityId,
                                RoleHolderType.TEAM,
                            )
                        )
                    },
                    objectId = { _, otherIdentityId -> otherIdentityId },
                    expectedRelationship = Relationship.NONE,
                ),
                authenticationProfileRelationshipCase(
                    description = "team-held admin role self: owner",
                    roles = { identityId, _ ->
                        listOf(
                            RoleFixture(
                                Role.PFM_AUTHENTICATION_PROFILE_ADMIN,
                                identityId,
                                RoleHolderType.TEAM,
                            )
                        )
                    },
                    objectId = { identityId, _ -> identityId },
                    expectedRelationship = Relationship.OWNER,
                ),
                authenticationProfileRelationshipCase(
                    description = "admin role held by another identity non-self: none",
                    roles = { _, otherIdentityId ->
                        listOf(individualRole(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, otherIdentityId))
                    },
                    objectId = { _, otherIdentityId -> otherIdentityId },
                    expectedRelationship = Relationship.NONE,
                ),
                authenticationProfileRelationshipCase(
                    description = "disabled authentication profile self: owner",
                    authenticationProfileEnabled = false,
                    roles = { _, _ -> emptyList() },
                    objectId = { identityId, _ -> identityId },
                    expectedRelationship = Relationship.OWNER,
                ),
                authenticationProfileRelationshipCase(
                    description = "null object identifier and admin role: steward",
                    roles = { identityId, _ ->
                        listOf(individualRole(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, identityId))
                    },
                    objectId = { _, _ -> null },
                    expectedRelationship = Relationship.STEWARD,
                ),
                authenticationProfileRelationshipCase(
                    description = "null object identifier and no role: none",
                    roles = { _, _ -> emptyList() },
                    objectId = { _, _ -> null },
                    expectedRelationship = Relationship.NONE,
                ),
                authenticationProfileRelationshipCase(
                    description = "non-default organisation mismatch: none",
                    organisationId = ControlRoomTest.alternateOrganisationUuid,
                    roles = { identityId, _ ->
                        listOf(individualRole(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, identityId))
                    },
                    objectId = { identityId, _ -> identityId },
                    expectedRelationship = Relationship.NONE,
                ),
            )

        private fun authenticationProfileRelationshipCase(
            description: String,
            organisationId: UUID = ControlRoomTest.defaultOrganisationUuid,
            organisationEnabled: Boolean = true,
            authenticationProfileEnabled: Boolean = true,
            callerUserProfileEnabled: Boolean? = true,
            roles: (UUID, UUID) -> List<RoleFixture>,
            objectId: (UUID, UUID) -> UUID?,
            expectedRelationship: Relationship,
        ): AuthenticationProfileRelationshipCase {
            val identityId = UUID.randomUUID()
            val otherIdentityId = UUID.randomUUID()
            return AuthenticationProfileRelationshipCase(
                description = description,
                organisationId = organisationId,
                organisationEnabled = organisationEnabled,
                authenticationProfileId = identityId,
                authenticationProfileEnabled = authenticationProfileEnabled,
                identityId = identityId,
                callerUserProfileEnabled = callerUserProfileEnabled,
                roles = roles(identityId, otherIdentityId),
                objectId = objectId(identityId, otherIdentityId),
                defaultOrganisationId = ControlRoomTest.defaultOrganisationUuid,
                expectedRelationship = expectedRelationship,
            )
        }

        private fun individualRole(role: Role, holderId: UUID): RoleFixture =
            RoleFixture(role, holderId, RoleHolderType.INDIVIDUAL)
    }
}
