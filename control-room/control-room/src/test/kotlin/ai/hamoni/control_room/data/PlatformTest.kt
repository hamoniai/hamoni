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
        private fun relationshipCases(): Stream<AuthenticationProfileRelationshipCase> {
            val defaultOrganisationId = ControlRoomTest.defaultOrganisationUuid
            val nonDefaultOrganisationId = UUID.randomUUID()
            val identityId = UUID.randomUUID()
            val otherIdentityId = UUID.randomUUID()
            val adminRole = RoleFixture(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, identityId, RoleHolderType.INDIVIDUAL)
            return Stream.of(
                AuthenticationProfileRelationshipCase(
                    description = "enabled default organisation and admin role non-self: steward",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(adminRole),
                    objectId = otherIdentityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.STEWARD,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "enabled default organisation and admin role self: steward",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(adminRole),
                    objectId = identityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.STEWARD,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "enabled default organisation and no role self: owner",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = emptyList(),
                    objectId = identityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.OWNER,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "disabled default organisation and no role self: owner",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = false,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = emptyList(),
                    objectId = identityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.OWNER,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "disabled default organisation and admin role non-self: none",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = false,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(adminRole),
                    objectId = otherIdentityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "disabled caller profile and no role self: owner",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = false,
                    roles = emptyList(),
                    objectId = identityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.OWNER,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "disabled caller profile and admin role non-self: none",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = false,
                    roles = listOf(adminRole),
                    objectId = otherIdentityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "missing caller profile and no role self: owner",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = null,
                    roles = emptyList(),
                    objectId = identityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.OWNER,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "missing caller profile and admin role non-self: none",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = null,
                    roles = listOf(adminRole),
                    objectId = otherIdentityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "enabled default organisation and no role non-self: none",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = emptyList(),
                    objectId = otherIdentityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "team-held admin role non-self: none",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(
                        RoleFixture(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, identityId, RoleHolderType.TEAM)
                    ),
                    objectId = otherIdentityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "team-held admin role self: owner",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(
                        RoleFixture(Role.PFM_AUTHENTICATION_PROFILE_ADMIN, identityId, RoleHolderType.TEAM)
                    ),
                    objectId = identityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.OWNER,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "admin role held by another identity non-self: none",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(
                        RoleFixture(
                            Role.PFM_AUTHENTICATION_PROFILE_ADMIN,
                            otherIdentityId,
                            RoleHolderType.INDIVIDUAL,
                        )
                    ),
                    objectId = otherIdentityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "disabled authentication profile self: owner",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = false,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = emptyList(),
                    objectId = identityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.OWNER,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "null object identifier and admin role: steward",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(adminRole),
                    objectId = null,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.STEWARD,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "null object identifier and no role: none",
                    organisationId = defaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = emptyList(),
                    objectId = null,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
                AuthenticationProfileRelationshipCase(
                    description = "non-default organisation mismatch: none",
                    organisationId = nonDefaultOrganisationId,
                    organisationEnabled = true,
                    authenticationProfileId = identityId,
                    authenticationProfileEnabled = true,
                    identityId = identityId,
                    callerUserProfileEnabled = true,
                    roles = listOf(adminRole),
                    objectId = identityId,
                    defaultOrganisationId = defaultOrganisationId,
                    expectedRelationship = Relationship.NONE,
                ),
            )
        }
    }
}
