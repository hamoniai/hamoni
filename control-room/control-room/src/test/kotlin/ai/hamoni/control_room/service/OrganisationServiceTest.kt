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
    @DisplayName("addIdentityProvider/authorised: store and read back a provider")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun addIdentityProviderAuthorised(asserter: UniAsserter) {
        // Given
        asserter.execute<Organisation> { service.create(organisation()) }

        // When
        val supplier = {
            service.addIdentityProvider(provider())
                .onItem().transformToUni { created -> service.getIdentityProvider(created.id!!) }
        }

        // Then
        asserter.assertThat(supplier) { result ->
            assertThat(result.name).isEqualTo("Example provider")
        }
    }

    @Test
    @DisplayName("addIdentityProvider/unauthorised: reject an unauthorised provider creation")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @RunOnVertxContext
    fun addIdentityProviderUnauthorised(asserter: UniAsserter) {
        // Given

        // When
        val supplier = { service.addIdentityProvider(provider()) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
        }
    }

    @Test
    @DisplayName("create/authorised: take the organisation identifier from the tenant")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createAuthorisedTenantIdentifier(asserter: UniAsserter) {
        // Given

        // When
        val supplier = { service.create(organisation()) }

        // Then
        asserter.assertThat(supplier) { result ->
            assertThat(result.id).isEqualTo(organisationId)
        }
    }

    @Test
    @DisplayName("create/authorised: set timestamps on the organisation and its settings")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createAuthorisedTimestamps(asserter: UniAsserter) {
        // Given
        val organisation = organisation().apply {
            settings = mutableSetOf(OrganisationSetting(OrganisationSettingKey.Country, "GB"))
        }

        // When
        val supplier = { service.create(organisation) }

        // Then
        asserter.assertThat(supplier) { result ->
            assertThat(result.created).isNotNull()
            assertThat(result.updated).isNotNull()
            assertThat(result.settings.single().created).isEqualTo(result.created)
            assertThat(result.settings.single().updated).isEqualTo(result.updated)
        }
    }

    @Test
    @DisplayName("create/authorised: store the organisation's identity providers")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createAuthorisedProviders(asserter: UniAsserter) {
        // Given
        val organisation = organisation().apply {
            identityProviders = mutableListOf(provider())
        }

        // When
        val supplier = { service.create(organisation) }

        // Then
        asserter.assertThat(supplier) { result ->
            assertThat(result.identityProviders).hasSize(1)
            assertThat(result.identityProviders.single().id).isNotNull()
        }
    }

    @Test
    @DisplayName("create/authorised: store every identity provider")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createAuthorisedAllProviders(asserter: UniAsserter) {
        // Given
        val organisation = organisation().apply {
            identityProviders = mutableListOf(provider(), provider(name = "Second provider", order = 1))
        }

        // When
        val supplier = {
            service.create(organisation)
                .onItem().transformToUni { service.getIdentityProviders() }
        }

        // Then
        asserter.assertThat(supplier) { result ->
            assertThat(result).hasSize(2)
            assertThat(result.map { it.name }).containsExactly("Example provider", "Second provider")
            assertThat(result).allSatisfy { assertThat(it.id).isNotNull() }
        }
    }

    @Test
    @DisplayName("create/authorised: store every setting")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createAuthorisedAllSettings(asserter: UniAsserter) {
        // Given
        val organisation = organisation().apply {
            settings = mutableSetOf(
                OrganisationSetting(OrganisationSettingKey.Country, "GB"),
                OrganisationSetting(OrganisationSettingKey.Language, "fr"),
            )
        }

        // When
        val supplier = {
            service.create(organisation)
                .onItem().transformToUni {
                    service.getSettings(
                        setOf(OrganisationSettingKey.Country, OrganisationSettingKey.Language)
                    )
                }
        }

        // Then
        asserter.assertThat(supplier) { result ->
            assertThat(result[OrganisationSettingKey.Country]).isEqualTo("GB")
            assertThat(result[OrganisationSettingKey.Language]).isEqualTo("fr")
        }
    }

    @Test
    @DisplayName("create/unauthorised: not persist an unauthorised organisation")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @RunOnVertxContext
    fun createUnauthorised(asserter: UniAsserter) {
        // Given

        // When
        val supplier = { service.create(organisation()) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
        }
    }

    @Test
    @DisplayName("state/unauthorised: reject an unauthorised state read")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @RunOnVertxContext
    fun stateUnauthorisedRejected(asserter: UniAsserter) {
        // Given

        // When
        val supplier = { service.state() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
        }
    }

    @Test
    @DisplayName("state/authorised: not created for an unknown organisation")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stateAuthorisedNotCreated(asserter: UniAsserter) {
        // Given
        TestTenant.id = UUID.randomUUID().toString()

        // When
        val supplier = { service.state() }

        // Then
        asserter.assertThat(supplier) { state ->
            assertThat(state).isEqualTo(OrganisationState.NOT_CREATED)
        }
    }

    @Test
    @DisplayName("state/authorised: not initialised when the schema has no organisation")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stateAuthorisedNotInitialised(asserter: UniAsserter) {
        // Given

        // When
        val supplier = { service.state() }

        // Then
        asserter.assertThat(supplier) { state ->
            assertThat(state).isEqualTo(OrganisationState.NOT_INITIALISED)
        }
    }

    @Test
    @DisplayName("state/authorised: confirm the state of a newly created organisation is active.")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stateAuthorisedActive(asserter: UniAsserter) {
        // Given
        asserter.execute<Organisation> { service.create(organisation()) }

        // When
        val supplier = { service.state() }

        // Then
        asserter.assertThat(supplier) { state ->
            assertThat(state).isEqualTo(OrganisationState.ACTIVE)
        }
    }

    @Test
    @DisplayName("state/authorised: confirm the state of a newly created organisation is disabled.")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stateAuthorisedDisabled(asserter: UniAsserter) {
        // Given
        asserter.execute<Organisation> { service.create(organisation(enabled = false)) }

        // When
        val supplier = { service.state() }

        // Then
        asserter.assertThat(supplier) { state ->
            assertThat(state).isEqualTo(OrganisationState.DISABLED)
        }
    }

    @Test
    @DisplayName("state/authorised: report an error when more than one organisation row exists.")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stateAuthorisedError(asserter: UniAsserter) {
        // Given
        asserter.execute<Organisation> { service.create(organisation()) }
        asserter.execute<Void> {
            SessionOperations.withStatelessTransaction { _ ->
                organisationRepository.insert(
                    organisation(UUID.randomUUID(), enabled = true)
                )
            }
        }

        // When
        val supplier = { service.state() }

        // Then
        asserter.assertThat(supplier) { state ->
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

    private fun provider(name: String = "Example provider", order: Int = 0): OrganisationIdentityProvider =
        OrganisationIdentityProvider(
            name = name,
            url = "https://issuer.example.com/$order",
            clientId = "client-id",
            enabled = true,
            order = order,
        )
}
