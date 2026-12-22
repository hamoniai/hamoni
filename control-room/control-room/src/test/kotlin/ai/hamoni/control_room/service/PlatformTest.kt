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
package ai.hamoni.control_room.service

import ai.hamoni.common.core.Permission
import ai.hamoni.control_room.ControlRoomTest
import ai.hamoni.control_room.IdType
import ai.hamoni.control_room.PlatformAuthoriser
import ai.hamoni.control_room.TestSecurityRoles
import ai.hamoni.control_room.WithDatabaseProfile
import ai.hamoni.control_room.data.AuthenticationProfile
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.data.UserProfile
import ai.hamoni.control_room.fixtureAuthenticationProfile
import ai.hamoni.control_room.fixtureOrganisation
import ai.hamoni.control_room.insertFixture
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.quarkus.test.security.TestSecurity
import io.quarkus.test.vertx.RunOnVertxContext
import io.quarkus.test.vertx.UniAsserter
import io.smallrye.mutiny.Uni
import jakarta.inject.Inject
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Behaviour of [AuthenticationProfileService] against the data test database.
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
class AuthenticationProfileServiceTest : ControlRoomTest() {
    @Inject
    lateinit var authenticationProfileService: AuthenticationProfileService

    @Inject
    internal lateinit var authenticationProfileRepository: AuthenticationProfile.Repo

    @Inject
    internal lateinit var organisationRepository: Organisation.Repo

    @Inject
    internal lateinit var userProfileRepository: UserProfile.Repo

    private val callerId: UUID = UUID.fromString(CALLER_ID)

    @Test
    @DisplayName("get/read-level: require full read to read the caller's own profile")
    @TestSecurity(user = CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun getRequiresReadFull(asserter: UniAsserter) {
        // Given
        val repository = mockk<AuthenticationProfile.Repo>()
        val authoriser = mockk<PlatformAuthoriser>()
        val profile = fixtureAuthenticationProfile(callerId, enabled = true)
        every { authoriser.getAuthenticationProfileId() } returns callerId
        every {
            authoriser.checkObjectPermission(
                Permission.READ_FULL,
                AuthenticationProfile::class,
                callerId,
            )
        } returns Uni.createFrom().item(Unit)
        every { repository.dynamicScopeFind(callerId, emptySet()) } returns Uni.createFrom().item(profile)
        val serviceUnderTest = AuthenticationProfileService(repository, authoriser)

        // When
        val supplier = { serviceUnderTest.get() }

        // Then
        asserter.assertThat(supplier) { fetched ->
            assertThat(fetched.id).isEqualTo(callerId)
            verify(exactly = 1) {
                authoriser.checkObjectPermission(
                    Permission.READ_FULL,
                    AuthenticationProfile::class,
                    callerId,
                )
            }
            verify(exactly = 0) {
                authoriser.checkObjectPermission(
                    Permission.READ,
                    AuthenticationProfile::class,
                    callerId,
                )
            }
            verify(exactly = 1) { repository.dynamicScopeFind(callerId, emptySet()) }
        }
    }

    @Test
    @DisplayName("get/self-owner: resolve the caller's own authentication profile")
    @TestSecurity(user = CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun getOwnProfileResolvesSelfOwner(asserter: UniAsserter) {
        // Given
        val profile = fixtureAuthenticationProfile(callerId, enabled = true)
        asserter.execute<Unit> {
            insertFixture(
                organisationRepository = organisationRepository,
                userProfileRepository = userProfileRepository,
                authenticationProfileRepository = authenticationProfileRepository,
                organisation = fixtureOrganisation(ControlRoomTest.defaultOrganisationUuid, enabled = true),
                authenticationProfile = profile,
            )
        }

        // When
        val supplier = { authenticationProfileService.get() }

        // Then
        asserter.assertThat(supplier) { fetched ->
            assertThat(fetched.id).isEqualTo(callerId)
            assertThat(fetched.name).isEqualTo("Test Person")
            assertThat(fetched.email).isEqualTo("person@example.test")
        }
    }

    @Test
    @DisplayName("updatePersonalInformation/writes: update only the normal personal information fields")
    @TestSecurity(user = CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun updatePersonalInformationWritesOnlyNormalFields(asserter: UniAsserter) {
        // Given
        var storedProfile: AuthenticationProfile? = null
        asserter.execute<Unit> {
            insertFixture(
                organisationRepository = organisationRepository,
                userProfileRepository = userProfileRepository,
                authenticationProfileRepository = authenticationProfileRepository,
                organisation = fixtureOrganisation(ControlRoomTest.defaultOrganisationUuid, enabled = true),
                authenticationProfile = fixtureAuthenticationProfile(callerId, enabled = true),
            )
        }
        asserter.execute<Unit> {
            SessionOperations.withStatelessSession { _ ->
                authenticationProfileRepository.findById(callerId)
                    .onItem().transform { profile ->
                        storedProfile = profile
                        Unit
                    }
            }
        }

        // When
        val supplier = {
            val profile = checkNotNull(storedProfile) { "authentication profile was not found" }
            profile.familyName = "Updated family"
            profile.givenName = "Updated given"
            profile.name = "Updated name"
            profile.email = "updated@example.test"
            profile.enabled = false
            profile.issuer = "https://updated-issuer.example.test"
            profile.issuerSubject = "updated-subject"
            authenticationProfileService.updatePersonalInformation(profile)
                .onItem().transformToUni {
                    SessionOperations.withStatelessSession { _ ->
                        authenticationProfileRepository.findById(callerId)
                    }
                }
        }

        // Then
        asserter.assertThat(supplier) { result ->
            val persisted = checkNotNull(result) { "authentication profile was not found" }
            assertThat(persisted.familyName).isEqualTo("Updated family")
            assertThat(persisted.givenName).isEqualTo("Updated given")
            assertThat(persisted.name).isEqualTo("Updated name")
            assertThat(persisted.email).isEqualTo("updated@example.test")
            assertThat(persisted.enabled).isTrue()
            assertThat(persisted.issuer).isEqualTo("https://issuer.example.test")
            assertThat(persisted.issuerSubject).isEqualTo("subject-1")
        }
    }

    @Test
    @DisplayName("create/first-sign-in: create the caller's own authentication profile")
    @TestSecurity(user = CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun firstSignInCreatesProfile(asserter: UniAsserter) {
        // Given
        val profile = AuthenticationProfile(
            familyName = "New family",
            givenName = "New given",
            name = "New name",
            email = "new@example.test",
            issuer = "https://issuer.example.test",
            issuerSubject = "subject-1",
            enabled = true,
        ).apply { id = callerId }
        asserter.execute<Unit> {
            insertFixture(
                organisationRepository = organisationRepository,
                userProfileRepository = userProfileRepository,
                organisation = fixtureOrganisation(ControlRoomTest.defaultOrganisationUuid, enabled = true),
            )
        }

        // When
        val supplier = {
            authenticationProfileService.create(profile)
                .onItem().transformToUni { created ->
                    authenticationProfileService.get()
                        .onItem().transform { fetched -> created to fetched }
                }
        }

        // Then
        asserter.assertThat(supplier) { (created, fetched) ->
            assertThat(created.id).isEqualTo(callerId)
            assertThat(created.enabled).isTrue()
            assertThat(fetched.id).isEqualTo(callerId)
            assertThat(fetched.name).isEqualTo("New name")
            assertThat(fetched.email).isEqualTo("new@example.test")
        }
    }

    private companion object {
        private const val CALLER_ID = "66666666-6666-4666-8666-666666666666"
    }
}
