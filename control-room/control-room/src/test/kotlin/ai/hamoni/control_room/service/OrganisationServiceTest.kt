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
import ai.hamoni.common.core.exception.NotAuthorisedException
import ai.hamoni.common.core.exception.RepositoryValidationException
import ai.hamoni.common.core.exception.SecurityException
import ai.hamoni.common.core.exception.ServiceException
import ai.hamoni.control_room.ControlRoomTest
import ai.hamoni.control_room.IDENTITY_DEFAULT
import ai.hamoni.control_room.IdType
import ai.hamoni.control_room.PlatformAuthoriser
import ai.hamoni.control_room.Role
import ai.hamoni.control_room.RoleFixture
import ai.hamoni.control_room.TestSecurityRoles
import ai.hamoni.control_room.TestTenant
import ai.hamoni.control_room.WithDatabaseProfile
import ai.hamoni.control_room.data.AuthenticationProfile
import ai.hamoni.control_room.data.IdentityProviderIndex
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.data.OrganisationHydration
import ai.hamoni.control_room.data.OrganisationIdentityProvider
import ai.hamoni.control_room.data.OrganisationRole
import ai.hamoni.control_room.data.OrganisationSetting
import ai.hamoni.control_room.data.OrganisationSettingKey
import ai.hamoni.control_room.data.OrganisationState
import ai.hamoni.control_room.data.RoleHolderType
import ai.hamoni.control_room.data.UserProfile
import ai.hamoni.control_room.fixtureOrganisation
import ai.hamoni.control_room.fixtureOrganisationRole
import ai.hamoni.control_room.fixtureUserProfile
import ai.hamoni.control_room.insertFixture
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.quarkus.hibernate.orm.runtime.tenant.TenantResolver
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.quarkus.security.identity.CurrentIdentityAssociation
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.quarkus.test.security.TestSecurity
import io.quarkus.test.vertx.RunOnVertxContext
import io.quarkus.test.vertx.UniAsserter
import io.smallrye.mutiny.Uni
import jakarta.inject.Inject
import jakarta.persistence.Tuple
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
 * The profile creates the schema; tests create their organisation placeholder through the service or with
 * direct repository fixtures, and the parent resets the data afterwards.
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
class OrganisationServiceTest : ControlRoomTest() {

    @Inject
    lateinit var service: OrganisationService

    @Inject
    internal lateinit var organisationRepository: Organisation.Repo

    @Inject
    internal lateinit var userProfileRepository: UserProfile.Repo

    @Inject
    lateinit var currentIdentityAssociation: CurrentIdentityAssociation

    private val organisationId: UUID = ControlRoomTest.defaultOrganisationUuid
    private val callerId: UUID = ControlRoomTest.defaultIdentityUuid

    private companion object {
        private val FIXTURE_TIME: Instant = Instant.parse("2026-01-01T00:00:00Z")
    }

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
    @TestSecurity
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
    @TestSecurity
    @TestSecurityRoles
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
    @TestSecurity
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
    @TestSecurity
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
    @TestSecurity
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
    @TestSecurity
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
    @TestSecurity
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
    @TestSecurity
    @TestSecurityRoles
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
    @TestSecurity
    @TestSecurityRoles
    @RunOnVertxContext
    fun stateUnauthorisedRejected(asserter: UniAsserter) {
        // Given

        // When
        val supplier = { service.state() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(NotAuthorisedException::class.java)
        }
    }

    @Test
    @DisplayName("state/authorised: not created for an unknown organisation")
    @TestSecurity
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
    @TestSecurity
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
    @TestSecurity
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
    @TestSecurity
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
    @TestSecurity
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

    @Test
    @DisplayName("create/authorised: store the supplied roles and restore the supplied collections")
    @TestSecurity
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createHandlesSuppliedRoles(asserter: UniAsserter) {
        // Given
        val holderId = UUID.randomUUID()
        val ownerRole = OrganisationRole(
            role = Role.ORG_ORGANISATION_OWNER,
            holderId = holderId,
            holderType = RoleHolderType.INDIVIDUAL,
        )
        val organisation = organisation().apply {
            identityProviders = mutableListOf(provider())
            roles = mutableListOf(ownerRole)
        }
        asserter.execute<Unit> {
            insertFixture(
                organisationRepository = organisationRepository,
                userProfileRepository = userProfileRepository,
                holderUserProfile = fixtureUserProfile(holderId, true),
            )
        }

        // When
        val supplier = {
            service.create(organisation)
                .onItem().transformToUni { created ->
                    service.get(setOf(OrganisationHydration.ROLES))
                        .onItem().transform { hydrated -> created to hydrated }
                }
        }

        // Then
        asserter.assertThat(supplier) { (created, hydrated) ->
            assertThat(created.roles).containsExactly(ownerRole)
            assertThat(created.identityProviders).hasSize(1)
            assertThat(created.identityProviders.single().id).isNotNull()
            assertThat(hydrated.roles).hasSize(1)
            val stored = hydrated.roles.single()
            assertThat(stored.role).isEqualTo(Role.ORG_ORGANISATION_OWNER)
            assertThat(stored.holderId).isEqualTo(holderId)
            assertThat(stored.holderType).isEqualTo(RoleHolderType.INDIVIDUAL)
            assertThat(stored.created).isEqualTo(hydrated.created)
            assertThat(stored.updated).isEqualTo(hydrated.updated)
        }
    }

    @Test
    @DisplayName("create/missing-holder: reject an unknown individual role holder without persisting the organisation")
    @TestSecurity
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createRejectsMissingIndividualHolder(asserter: UniAsserter) {
        // Given
        val organisation = organisation().apply {
            roles = mutableListOf(
                OrganisationRole(
                    role = Role.ORG_ORGANISATION_OWNER,
                    holderId = UUID.randomUUID(),
                    holderType = RoleHolderType.INDIVIDUAL,
                )
            )
        }

        // When
        val supplier = { service.create(organisation) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(RepositoryValidationException::class.java)
        }
        asserter.assertThat({ service.state() }) { state ->
            assertThat(state).isEqualTo(OrganisationState.NOT_INITIALISED)
        }
    }

    @Test
    @DisplayName("create/team-holder: reject a team role holder while no Team model exists")
    @TestSecurity
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun createRejectsTeamHolder(asserter: UniAsserter) {
        // Given
        val organisation = organisation().apply {
            roles = mutableListOf(
                OrganisationRole(
                    role = Role.ORG_ORGANISATION_OWNER,
                    holderId = UUID.randomUUID(),
                    holderType = RoleHolderType.TEAM,
                )
            )
        }

        // When
        val supplier = { service.create(organisation) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(RepositoryValidationException::class.java)
        }
        asserter.assertThat({ service.state() }) { state ->
            assertThat(state).isEqualTo(OrganisationState.NOT_INITIALISED)
        }
    }

    @Test
    @DisplayName("get/read-level: every hydration option requires full read and normal update")
    @TestSecurity
    @RunOnVertxContext
    fun getHydrateOptionReadLevel(asserter: UniAsserter) {
        // Given
        val organisationRepository = mockk<Organisation.Repo>()
        val platformAuthoriser = mockk<PlatformAuthoriser>()
        val tenantResolver = mockk<TenantResolver>()
        val returned = organisation().apply { id = organisationId }
        every { tenantResolver.resolveTenantId() } returns organisationId.toString()
        every {
            platformAuthoriser.checkObjectPermission(any(), Organisation::class, any())
        } returns Uni.createFrom().item(Unit)
        every {
            organisationRepository.dynamicScopeFind(organisationId, any())
        } returns Uni.createFrom().item(returned)
        val mockedService = OrganisationService(
            organisationRepository,
            mockk<OrganisationIdentityProvider.Repo>(),
            mockk<IdentityProviderIndex.Repo>(),
            platformAuthoriser,
            tenantResolver,
        )

        // When
        asserter.execute<Unit> {
            mockedService.get(setOf(OrganisationHydration.SETTINGS, OrganisationHydration.ROLES))
                .onItem().transformToUni { mockedService.get(emptySet()) }
                .onItem().transform { Unit }
        }

        // Then
        OrganisationHydration.entries.forEach { option ->
            assertThat(option.readRequiresFull).isTrue()
            assertThat(option.updateRequiresFull).isFalse()
        }
        asserter.execute {
            verify(exactly = 1) {
                platformAuthoriser.checkObjectPermission(
                    Permission.READ_FULL,
                    Organisation::class,
                    organisationId,
                )
            }
            verify(exactly = 1) {
                platformAuthoriser.checkObjectPermission(
                    Permission.READ,
                    Organisation::class,
                    organisationId,
                )
            }
        }
    }

    @Test
    @DisplayName("state/read-level: require full read to determine the organisation state")
    @TestSecurity(user = IDENTITY_DEFAULT)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun stateRequiresReadFull(asserter: UniAsserter) {
        // Given
        asserter.execute<Unit> { insertCallerFixture() }

        // When
        val supplier = { service.state() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
        }
    }

    @Test
    @DisplayName("state/lookup-failure: wrap a non-security lookup failure as a service exception")
    @TestSecurity
    @RunOnVertxContext
    fun stateWrapsNonSecurityLookupFailure(asserter: UniAsserter) {
        // Given
        val mockedRepository = mockk<Organisation.Repo>()
        val platformAuthoriser = mockk<PlatformAuthoriser>()
        val tenantResolver = mockk<TenantResolver>()
        val cause = IllegalStateException("state lookup failed")
        every { tenantResolver.resolveTenantId() } returns organisationId.toString()
        every {
            platformAuthoriser.checkObjectPermission(Permission.READ_FULL, Organisation::class, organisationId)
        } returns Uni.createFrom().item(Unit)
        every { mockedRepository.getOrganisationState(organisationId) } returns
            Uni.createFrom().failure(cause)
        val mockedService = OrganisationService(
            mockedRepository,
            mockk<OrganisationIdentityProvider.Repo>(),
            mockk<IdentityProviderIndex.Repo>(),
            platformAuthoriser,
            tenantResolver,
        )

        // When
        val supplier = { mockedService.state() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
            assertThat(failure.cause).isSameAs(cause)
        }
    }

    @Test
    @DisplayName("state/lookup-failure: propagate a service exception lookup failure")
    @TestSecurity
    @RunOnVertxContext
    fun statePropagatesServiceException(asserter: UniAsserter) {
        // Given
        val mockedRepository = mockk<Organisation.Repo>()
        val platformAuthoriser = mockk<PlatformAuthoriser>()
        val tenantResolver = mockk<TenantResolver>()
        val stateFailure = ServiceException(OrganisationService::state, "state lookup failed")
        every { tenantResolver.resolveTenantId() } returns organisationId.toString()
        every {
            platformAuthoriser.checkObjectPermission(Permission.READ_FULL, Organisation::class, organisationId)
        } returns Uni.createFrom().item(Unit)
        every { mockedRepository.getOrganisationState(organisationId) } returns
            Uni.createFrom().failure(stateFailure)
        val mockedService = OrganisationService(
            mockedRepository,
            mockk<OrganisationIdentityProvider.Repo>(),
            mockk<IdentityProviderIndex.Repo>(),
            platformAuthoriser,
            tenantResolver,
        )

        // When
        val supplier = { mockedService.state() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isSameAs(stateFailure)
        }
    }

    @Test
    @DisplayName("get/settings-hydration: require full read for the settings hydration")
    @TestSecurity(user = IDENTITY_DEFAULT)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun settingsHydrationRequiresReadFull(asserter: UniAsserter) {
        // Given
        asserter.execute<Unit> { insertCallerFixture() }

        // When
        val hydrated = { service.get(setOf(OrganisationHydration.SETTINGS)) }

        // Then
        asserter.assertFailedWith(hydrated) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
        }
        asserter.assertThat({ service.get() }) { organisation ->
            assertThat(organisation.id).isEqualTo(organisationId)
        }
    }

    @Test
    @DisplayName("affiliated/settings: pass setting reads and fail full read")
    @TestSecurity(user = IDENTITY_DEFAULT)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun affiliatedSettingsPermissions(asserter: UniAsserter) {
        // Given
        asserter.execute<Unit> { insertCallerFixture() }
        asserter.execute<Int> {
            SessionOperations.withStatelessTransaction { _ ->
                organisationRepository.insertSetting(
                    organisationId,
                    OrganisationSetting(OrganisationSettingKey.Country, "GB").apply {
                        created = FIXTURE_TIME
                        updated = FIXTURE_TIME
                    },
                )
            }
        }

        // When / Then
        asserter.assertThat({ service.getSetting(OrganisationSettingKey.Country) }) { value ->
            assertThat(value).isEqualTo("GB")
        }
        asserter.assertThat({
            service.getSettings(setOf(OrganisationSettingKey.Country, OrganisationSettingKey.Language))
        }) { values ->
            assertThat(values[OrganisationSettingKey.Country]).isEqualTo("GB")
            assertThat(values[OrganisationSettingKey.Language]).isEqualTo("en")
        }
        asserter.assertFailedWith({ service.get(setOf(OrganisationHydration.SETTINGS)) }) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
        }
    }

    @Test
    @DisplayName("owner/authorised: grant the organisation owner matrix row")
    @TestSecurity(user = IDENTITY_DEFAULT)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun ownerRoleGrantChecks(asserter: UniAsserter) {
        // Given
        val ownerRole = RoleFixture(Role.ORG_ORGANISATION_OWNER, callerId, RoleHolderType.INDIVIDUAL)
        asserter.execute<Unit> { insertCallerFixture(roles = listOf(ownerRole)) }
        val conditionalDelete = authoriserFor(multiOrganisation = true, selfProvisioning = true)
        val withoutSelfProvisioning = authoriserFor(multiOrganisation = true, selfProvisioning = false)
        val withoutMultiOrganisation = authoriserFor(multiOrganisation = false, selfProvisioning = true)
        val withoutConditionalDelete = authoriserFor(multiOrganisation = false, selfProvisioning = false)

        // When / Then
        asserter.assertThat({ service.get() }) { organisation ->
            assertThat(organisation.id).isEqualTo(organisationId)
        }
        asserter.assertThat({ service.state() }) { state ->
            assertThat(state).isEqualTo(OrganisationState.ACTIVE)
        }
        asserter.assertThat({ service.addIdentityProvider(provider()) }) { added ->
            assertThat(added.id).isNotNull()
            assertThat(added.name).isEqualTo("Example provider")
        }
        asserter.assertFailedWith({ service.create(organisation()) }) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
        }
        asserter.assertFailedWith({
            checkOrganisationPermission(conditionalDelete, Permission.UPDATE_FULL)
        }) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
        }
        asserter.assertThat({
            checkOrganisationPermission(conditionalDelete, Permission.DELETE)
        }) { result ->
            assertThat(result).isEqualTo(Unit)
        }
        listOf(withoutSelfProvisioning, withoutMultiOrganisation, withoutConditionalDelete).forEach { authoriser ->
            asserter.assertFailedWith({
                checkOrganisationPermission(authoriser, Permission.DELETE)
            }) { failure ->
                assertThat(failure).isInstanceOf(SecurityException::class.java)
            }
        }
    }

    @Test
    @DisplayName("getSetting/read-level: check read permission for a setting")
    @TestSecurity
    @RunOnVertxContext
    fun getSettingRequiresRead(asserter: UniAsserter) {
        // Given
        val mockedRepository = mockk<Organisation.Repo>()
        val platformAuthoriser = mockk<PlatformAuthoriser>()
        val tenantResolver = mockk<TenantResolver>()
        every { tenantResolver.resolveTenantId() } returns organisationId.toString()
        every {
            platformAuthoriser.checkObjectPermission(Permission.READ, Organisation::class, organisationId)
        } returns Uni.createFrom().item(Unit)
        every { mockedRepository.getSetting(OrganisationSettingKey.Country) } returns
            Uni.createFrom().item("GB")
        val mockedService = OrganisationService(
            mockedRepository,
            mockk<OrganisationIdentityProvider.Repo>(),
            mockk<IdentityProviderIndex.Repo>(),
            platformAuthoriser,
            tenantResolver,
        )

        // When
        val supplier = { mockedService.getSetting(OrganisationSettingKey.Country) }

        // Then
        asserter.assertThat(supplier) { value ->
            assertThat(value).isEqualTo("GB")
            verify(exactly = 1) {
                platformAuthoriser.checkObjectPermission(Permission.READ, Organisation::class, organisationId)
            }
            verify(exactly = 0) {
                platformAuthoriser.checkObjectPermission(Permission.READ_FULL, Organisation::class, organisationId)
            }
        }
    }

    @Test
    @DisplayName("getSettings/read-level: check read permission for a set of settings")
    @TestSecurity
    @RunOnVertxContext
    fun getSettingsKeysRequiresRead(asserter: UniAsserter) {
        // Given
        val mockedRepository = mockk<Organisation.Repo>()
        val platformAuthoriser = mockk<PlatformAuthoriser>()
        val tenantResolver = mockk<TenantResolver>()
        val keys = setOf(OrganisationSettingKey.Country, OrganisationSettingKey.Language)
        every { tenantResolver.resolveTenantId() } returns organisationId.toString()
        every {
            platformAuthoriser.checkObjectPermission(Permission.READ, Organisation::class, organisationId)
        } returns Uni.createFrom().item(Unit)
        every { mockedRepository.getSettings(keys) } returns Uni.createFrom().item(emptyList<Tuple>())
        val mockedService = OrganisationService(
            mockedRepository,
            mockk<OrganisationIdentityProvider.Repo>(),
            mockk<IdentityProviderIndex.Repo>(),
            platformAuthoriser,
            tenantResolver,
        )

        // When
        val supplier = { mockedService.getSettings(keys) }

        // Then
        asserter.assertThat(supplier) { values ->
            assertThat(values[OrganisationSettingKey.Country]).isEqualTo(OrganisationSettingKey.Country.default)
            assertThat(values[OrganisationSettingKey.Language]).isEqualTo(OrganisationSettingKey.Language.default)
            verify(exactly = 1) {
                platformAuthoriser.checkObjectPermission(Permission.READ, Organisation::class, organisationId)
            }
            verify(exactly = 0) {
                platformAuthoriser.checkObjectPermission(Permission.READ_FULL, Organisation::class, organisationId)
            }
        }
    }

    private fun checkOrganisationPermission(authoriser: PlatformAuthoriser, permission: Permission): Uni<Unit> =
        SessionOperations.withStatelessSession { _ ->
            authoriser.checkObjectPermission(permission, Organisation::class, organisationId)
        }

    private fun insertCallerFixture(
        roles: List<RoleFixture> = emptyList(),
        organisationEnabled: Boolean = true,
        callerProfileEnabled: Boolean = true,
    ): Uni<Unit> =
        insertFixture(
            organisationRepository = organisationRepository,
            userProfileRepository = userProfileRepository,
            organisation = fixtureOrganisation(organisationId, organisationEnabled),
            callerUserProfile = fixtureUserProfile(callerId, callerProfileEnabled),
            roles = roles.map { fixtureOrganisationRole(it) },
        )

    private fun authoriserFor(multiOrganisation: Boolean, selfProvisioning: Boolean): PlatformAuthoriser {
        val configurationService = mockk<ConfigurationService>()
        every { configurationService.defaultOrganisationId } returns organisationId
        every { configurationService.isMultiOrganisation } returns multiOrganisation
        every { configurationService.isMultiOrganisationSelfProvisioning } returns selfProvisioning
        return PlatformAuthoriser(
            configurationService,
            currentIdentityAssociation.identity,
            object : TenantResolver {
                override fun getDefaultTenantId(): String = organisationId.toString()

                override fun resolveTenantId(): String = organisationId.toString()

                override fun isRoot(tenantId: String?): Boolean = false
            },
            organisationRepository,
            mockk<AuthenticationProfile.Repo>(relaxed = true),
            userProfileRepository,
        )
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
