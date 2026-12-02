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

import ai.hamoni.common.core.exception.ServiceException
import ai.hamoni.control_room.ControlRoomTest
import ai.hamoni.control_room.ID_ATTRIBUTE_SYSTEM
import ai.hamoni.control_room.Role
import ai.hamoni.control_room.TestSecurityRoles
import ai.hamoni.control_room.TestTenant
import ai.hamoni.control_room.WithDatabaseProfile
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.data.OrganisationIdentityProvider
import ai.hamoni.control_room.data.OrganisationSetting
import ai.hamoni.control_room.data.OrganisationSettingKey
import ai.hamoni.control_room.data.OrganisationState
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.quarkus.test.security.TestSecurity
import io.quarkus.test.vertx.RunOnVertxContext
import io.quarkus.test.vertx.UniAsserter
import io.smallrye.mutiny.Uni
import jakarta.inject.Inject
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/**
 * Behaviour of the organisation service against the data test database.
 *
 * The profile creates the schema; each test creates its organisation placeholder through the service
 * and the parent resets the data afterwards.
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
class OrganisationServiceTest : ControlRoomTest() {

    @Inject
    lateinit var service: OrganisationService

    @Inject
    internal lateinit var organisationRepository: Organisation.Repo

    private val organisationId: UUID = ControlRoomTest.defaultOrganisationUuid

    @BeforeEach
    fun clearOrganisation() {
        resetData()
    }

    @AfterEach
    fun resetTenant() {
        TestTenant.id = ControlRoomTest.defaultOrganisationId
    }

    @Test
    @DisplayName("addIdentityProvider/authorised: provider is stored and can be read back")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun addIdentityProviderAuthorised(asserter: UniAsserter) {
        asserter.execute { service.create(organisation()) }

        var providerId: UUID? = null
        asserter.execute {
            service.addIdentityProvider(provider())
                .onItem().invoke { created -> providerId = created.id }
        }

        asserter.assertThat({ service.getIdentityProvider(providerId!!) }) { result ->
            assertThat(result.id).isEqualTo(providerId)
            assertThat(result.name).isEqualTo("Example provider")
        }
    }

    @Test
    @DisplayName("addIdentityProvider/unauthorised: rejected")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @RunOnVertxContext
    fun addIdentityProviderUnauthorised(asserter: UniAsserter) {
        asserter.assertFailedWith({ service.addIdentityProvider(provider()) }) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
        }
    }

    @Test
    @DisplayName("create/authorised: organisation id is taken from the tenant")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createAuthorisedTenantIdentifier(asserter: UniAsserter) {
        asserter.assertThat({ service.create(organisation()) }) { result ->
            assertThat(result.id).isEqualTo(organisationId)
        }
    }

    @Test
    @DisplayName("create/authorised: timestamps are set for the organisation and its settings")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createAuthorisedTimestamps(asserter: UniAsserter) {
        val organisation = organisation().apply {
            settings = mutableListOf(OrganisationSetting(OrganisationSettingKey.Country, "GB"))
        }

        asserter.assertThat({ service.create(organisation) }) { result ->
            assertThat(result.created).isNotNull()
            assertThat(result.updated).isNotNull()
            assertThat(result.settings.single().created).isEqualTo(result.created)
            assertThat(result.settings.single().updated).isEqualTo(result.updated)
        }
    }

    @Test
    @DisplayName("create/authorised: providers are stored with the organisation")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createAuthorisedProviders(asserter: UniAsserter) {
        val organisation = organisation().apply {
            identityProviders = mutableListOf(provider())
        }

        asserter.assertThat({ service.create(organisation) }) { result ->
            assertThat(result.identityProviders).hasSize(1)
            assertThat(result.identityProviders.single().id).isNotNull()
        }
    }

    @Test
    @DisplayName("create/unauthorised: organisation is not persisted")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @RunOnVertxContext
    fun createUnauthorised(asserter: UniAsserter) {
        asserter.assertFailedWith({ service.create(organisation()) }) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
        }
    }

    @Test
    @DisplayName("state/unauthorised: rejected")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @RunOnVertxContext
    fun stateUnauthorisedRejected(asserter: UniAsserter) {
        asserter.assertFailedWith({ service.state() }) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
        }
    }

    @Test
    @DisplayName("state/authorised: not created")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stateAuthorisedNotCreated(asserter: UniAsserter) {
        TestTenant.id = UUID.randomUUID().toString()

        asserter.assertThat({ service.state() }) { state ->
            assertThat(state).isEqualTo(OrganisationState.NOT_CREATED)
        }
    }

    @Test
    @DisplayName("state/authorised: not initialised")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stateAuthorisedNotInitialised(asserter: UniAsserter) {
        asserter.assertThat({ service.state() }) { state ->
            assertThat(state).isEqualTo(OrganisationState.NOT_INITIALISED)
        }
    }

    @Test
    @DisplayName("state/authorised: active")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stateAuthorisedActive(asserter: UniAsserter) {
        asserter.execute { service.create(organisation()) }

        asserter.assertThat({ service.state() }) { state ->
            assertThat(state).isEqualTo(OrganisationState.ACTIVE)
        }
    }

    @Test
    @DisplayName("state/authorised: disabled")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stateAuthorisedDisabled(asserter: UniAsserter) {
        asserter.execute { service.create(organisation(enabled = false)) }

        asserter.assertThat({ service.state() }) { state ->
            assertThat(state).isEqualTo(OrganisationState.DISABLED)
        }
    }

    @Test
    @DisplayName("state/authorised: error")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stateAuthorisedError(asserter: UniAsserter) {
        asserter.execute { service.create(organisation()) }
        asserter.execute {
            SessionOperations.withStatelessTransaction { _ ->
                organisationRepository.insert(
                    organisation(UUID.randomUUID(), enabled = true)
                )
            }
        }

        asserter.assertThat({ service.state() }) { state ->
            assertThat(state).isEqualTo(OrganisationState.ERROR)
        }
    }

    private fun organisation(enabled: Boolean = true): Organisation = organisation(organisationId, enabled)

    private fun organisation(id: UUID, enabled: Boolean): Organisation =
        Organisation(name = "Organisation $id", enabled = enabled).apply {
            this.id = id
            created = Instant.now()
            updated = created
        }

    private fun provider(): OrganisationIdentityProvider =
        OrganisationIdentityProvider(
            name = "Example provider",
            url = "https://issuer.example.com",
            clientId = "client-id",
            enabled = true,
            order = 0,
        )
}
