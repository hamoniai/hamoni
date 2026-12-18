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

import ai.hamoni.control_room.ControlRoomTest
import ai.hamoni.control_room.Role
import ai.hamoni.control_room.WithDatabaseProfile
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.quarkus.test.security.TestSecurity
import io.quarkus.test.vertx.RunOnVertxContext
import io.quarkus.test.vertx.UniAsserter
import io.smallrye.mutiny.Uni
import jakarta.inject.Inject
import jakarta.persistence.Convert
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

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
        val organisation = Organisation(name = "Role organisation", enabled = true).apply {
            id = organisationId
            this.created = created
            this.updated = updated
        }
        asserter.execute<Void> {
            SessionOperations.withStatelessTransaction { _ ->
                organisationRepository.insert(organisation)
            }
        }
        asserter.execute<Int> {
            insertRoleRow(
                organisationId,
                Role.ORG_ORGANISATION_OWNER,
                holderId,
                RoleHolderType.INDIVIDUAL,
                created,
                updated,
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
            val role = result.roles.single()
            assertThat(role.role).isEqualTo(Role.ORG_ORGANISATION_OWNER)
            assertThat(role.holderId).isEqualTo(holderId)
            assertThat(role.holderType).isEqualTo(RoleHolderType.INDIVIDUAL)
            assertThat(role.created).isEqualTo(created)
            assertThat(role.updated).isEqualTo(updated)
        }
    }

    /**
     * Insert a role row directly for the persistence fixture, independent of the create-path mutation.
     */
    private fun insertRoleRow(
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
}
