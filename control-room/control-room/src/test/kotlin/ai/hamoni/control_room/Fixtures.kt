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
package ai.hamoni.control_room

import ai.hamoni.control_room.data.AuthenticationProfile
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.data.OrganisationRole
import ai.hamoni.control_room.data.RoleHolderType
import ai.hamoni.control_room.data.UserProfile
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.smallrye.mutiny.Uni
import java.time.Instant
import java.util.UUID

/**
 * A role grant row declared by a repository test fixture.
 */
data class RoleFixture(val role: Role, val holderId: UUID, val holderType: RoleHolderType)

/**
 * The timestamp used for rows inserted directly by repository test fixtures.
 */
private val FIXTURE_CREATED: Instant = Instant.parse("2026-01-01T00:00:00Z")

/**
 * An authentication profile row for a repository test fixture.
 */
internal fun fixtureAuthenticationProfile(id: UUID, enabled: Boolean): AuthenticationProfile =
    AuthenticationProfile(
        familyName = "Person",
        givenName = "Test",
        name = "Test Person",
        email = "person@example.test",
        issuer = "https://issuer.example.test",
        issuerSubject = "subject-1",
        enabled = enabled,
    ).apply {
        this.id = id
        created = FIXTURE_CREATED
        updated = FIXTURE_CREATED
    }

/**
 * An organisation row for a repository test fixture.
 */
internal fun fixtureOrganisation(id: UUID, enabled: Boolean): Organisation =
    Organisation(name = "Test organisation", enabled = enabled).apply {
        this.id = id
        created = FIXTURE_CREATED
        updated = FIXTURE_CREATED
    }

/**
 * An organisation role row for a repository test fixture.
 */
internal fun fixtureOrganisationRole(role: RoleFixture): OrganisationRole =
    OrganisationRole(
        role = role.role,
        holderId = role.holderId,
        holderType = role.holderType,
    ).apply {
        created = FIXTURE_CREATED
        updated = FIXTURE_CREATED
    }

/**
 * A user profile row for a repository test fixture.
 */
internal fun fixtureUserProfile(id: UUID, enabled: Boolean): UserProfile =
    UserProfile(enabled = enabled).apply {
        this.id = id
        created = FIXTURE_CREATED
        updated = FIXTURE_CREATED
    }

/**
 * Insert the present fixture rows in the order organisation, authentication profile,
 * caller user profile, target user profile and organisation roles.
 *
 * The authentication profile repository is required when [authenticationProfile] is present.
 * Role rows are inserted into [organisation].
 */
internal fun insertFixture(
    organisationRepository: Organisation.Repo,
    userProfileRepository: UserProfile.Repo,
    authenticationProfileRepository: AuthenticationProfile.Repo? = null,
    organisation: Organisation? = null,
    authenticationProfile: AuthenticationProfile? = null,
    callerUserProfile: UserProfile? = null,
    targetUserProfile: UserProfile? = null,
    roles: List<OrganisationRole> = emptyList(),
): Uni<Unit> =
    insertFixtureRows(
        buildList<() -> Uni<*>> {
            organisation?.let { row ->
                add { organisationRepository.insert(row) }
            }
            authenticationProfile?.let { row ->
                val repository = requireNotNull(authenticationProfileRepository) {
                    "authenticationProfileRepository is required to insert an authentication profile"
                }
                add { repository.insert(row) }
            }
            callerUserProfile?.let { row ->
                add { userProfileRepository.insert(row) }
            }
            targetUserProfile?.let { row ->
                add { userProfileRepository.insert(row) }
            }
            if (roles.isNotEmpty()) {
                val organisationId = requireNotNull(organisation?.id) {
                    "organisation is required to insert organisation roles"
                }
                roles.forEach { role ->
                    add { organisationRepository.insertRole(organisationId, role) }
                }
            }
        },
    )

/**
 * Execute the declared fixture inserts sequentially inside one stateless transaction.
 */
internal fun insertFixtureRows(inserts: List<() -> Uni<*>>): Uni<Unit> =
    SessionOperations.withStatelessTransaction { _ ->
        inserts.fold(Uni.createFrom().item(Unit)) { previous, insert ->
            previous.onItem().transformToUni {
                insert().onItem().transform { Unit }
            }
        }
    }

/**
 * Insert a role row directly for the persistence fixture, independent of the create-path mutation.
 */
internal fun insertRoleRow(
    organisationRepository: Organisation.Repo,
    organisationId: UUID,
    role: Role,
    holderId: UUID,
    holderType: RoleHolderType,
    created: Instant,
    updated: Instant,
): Uni<Int> =
    SessionOperations.withStatelessTransaction { _ ->
        organisationRepository.session
            .onItem().transformToUni { session ->
                session
                    .createNativeMutationQuery(
                        """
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
                        """.trimIndent()
                    )
                    .setParameter("organisationId", organisationId)
                    .setParameter("role", role.name)
                    .setParameter("holderId", holderId)
                    .setParameter("holderType", holderType.name)
                    .setParameter("created", created)
                    .setParameter("updated", updated)
                    .executeUpdate()
            }
    }
