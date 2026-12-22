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

import ai.hamoni.common.core.PLATFORM_SCHEMA
import ai.hamoni.common.core.Permission
import ai.hamoni.common.core.REQUEST_ORGANISATION_ID
import ai.hamoni.common.core.Relationship
import ai.hamoni.common.core.data.PermissibleEntity
import ai.hamoni.common.core.exception.EntityNotFoundException
import ai.hamoni.common.core.exception.InvalidParameterException
import ai.hamoni.common.core.exception.NotAuthorisedException
import ai.hamoni.common.core.exception.SecurityException
import ai.hamoni.common.core.exception.ServiceException
import ai.hamoni.common.platform.PlatformConfig
import ai.hamoni.control_room.data.AuthenticationProfile
import ai.hamoni.control_room.data.IdentityProviderIndex
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.data.OrganisationIdentityProvider
import ai.hamoni.control_room.data.OrganisationIdentityProviderHeaderWithDisplayPreference
import ai.hamoni.control_room.data.OrganisationSettingKey
import ai.hamoni.control_room.data.OrganisationState
import ai.hamoni.control_room.data.UserProfile
import ai.hamoni.control_room.initialisers.DatabaseUpdater
import ai.hamoni.control_room.service.AuthenticationProfileService
import ai.hamoni.control_room.service.ConfigurationService
import ai.hamoni.control_room.service.IdentityProviderIndexService
import ai.hamoni.control_room.service.OrganisationService
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.quarkus.arc.Arc
import io.quarkus.hibernate.orm.runtime.tenant.TenantResolver
import io.quarkus.oidc.OidcRequestContext
import io.quarkus.oidc.OidcTenantConfig
import io.quarkus.security.identity.CurrentIdentityAssociation
import io.quarkus.security.identity.SecurityIdentity
import io.quarkus.security.runtime.QuarkusSecurityIdentity
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.security.TestSecurity
import io.quarkus.test.vertx.DefaultUniAsserter
import io.quarkus.test.vertx.RunOnVertxContext
import io.quarkus.test.vertx.UniAsserter
import io.quarkus.vertx.VertxContextSupport
import io.smallrye.mutiny.Uni
import io.vertx.core.http.HttpServerRequest
import io.vertx.ext.web.RoutingContext
import jakarta.enterprise.inject.Instance
import jakarta.enterprise.util.TypeLiteral
import jakarta.inject.Inject
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.microprofile.jwt.Claims
import org.eclipse.microprofile.jwt.JsonWebToken
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.util.Optional
import java.util.UUID
import java.util.stream.Stream
import kotlin.reflect.KClass

private const val AUTHORISER_CALLER_ID = "99999999-9999-4999-8999-999999999999"

/**
 * A fixed [Instance] for mocked dependencies that avoids Mockk generic type hints for the returned type.
 */
private class TestInstance<T>(private val value: T, var resolvable: Boolean = false) : Instance<T> {
    override fun get(): T = value

    override fun isUnsatisfied(): Boolean = !resolvable

    override fun isAmbiguous(): Boolean = false

    override fun isResolvable(): Boolean = resolvable

    override fun destroy(instance: T) = Unit

    override fun getHandle(): Instance.Handle<T> = throw UnsupportedOperationException("not used in tests")

    override fun handles(): Iterable<Instance.Handle<T>> = emptyList()

    override fun iterator(): MutableIterator<T> = mutableListOf(value).iterator()

    override fun select(vararg qualifiers: Annotation): Instance<T> = this

    override fun <U : T> select(subtype: Class<U>, vararg qualifiers: Annotation): Instance<U> =
        throw UnsupportedOperationException("not used in tests")

    override fun <U : T> select(subtype: TypeLiteral<U>, vararg qualifiers: Annotation): Instance<U> =
        throw UnsupportedOperationException("not used in tests")
}

/**
 * Behaviour of the OIDC tenant configuration resolver.
 */
@QuarkusTest
class OidcTenantConfigResolverTest : ControlRoomTest() {

    private val securityHelpers = mockk<SecurityHelpers>()
    private val resolver = OidcTenantConfigResolver(securityHelpers)

    private val providerId = UUID.fromString("11111111-1111-1111-1111-111111111111")

    @BeforeEach
    fun resetSecurityHelpers() {
        clearMocks(securityHelpers)
    }

    @Test
    @TestSecurity
    @RunOnVertxContext
    @DisplayName("resolve/unauthorised: login without provider is rejected")
    fun resolveUnauthorisedLoginWithoutProvider(asserter: UniAsserter) {
        // Given
        val context = routingContextFor(LOGIN_PATH, null)

        // When
        val result = { resolver.resolve(context, requestContext()) }

        // Then
        asserter.assertFailedWith(result, InvalidParameterException::class.java)
    }

    @Test
    @TestSecurity
    @RunOnVertxContext
    @DisplayName("resolve/unauthorised: invalid provider identifier is rejected")
    fun resolveUnauthorisedInvalidProvider(asserter: UniAsserter) {
        // Given
        val context = routingContextFor(LOGIN_PATH, "not-a-uuid")

        // When
        val result = { resolver.resolve(context, requestContext()) }

        // Then
        asserter.assertFailedWith(result, InvalidParameterException::class.java)
    }

    @Test
    @TestSecurity
    @RunOnVertxContext
    @DisplayName("resolve/unauthorised: unknown provider is rejected")
    fun resolveUnauthorisedUnknownProvider(asserter: UniAsserter) {
        // Given
        every { securityHelpers.getIdentityProviderById(providerId) } returns
            Uni.createFrom().failure(
                ServiceException(SecurityHelpers::getIdentityProviderById, "identity provider not found"),
            )
        val context = routingContextFor(LOGIN_PATH, providerId.toString())

        // When
        val result = { resolver.resolve(context, requestContext()) }

        // Then
        asserter.assertFailedWith(result, ServiceException::class.java)
    }

    @Test
    @TestSecurity
    @RunOnVertxContext
    @DisplayName("resolve/unauthorised: known provider resolves configuration")
    fun resolveUnauthorisedKnownProvider(asserter: UniAsserter) {
        // Given
        every { securityHelpers.getIdentityProviderById(providerId) } returns
            Uni.createFrom().item(provider())
        val context = routingContextFor(LOGIN_PATH, providerId.toString())

        // When
        val result = { resolver.resolve(context, requestContext()) }

        // Then
        asserter.assertThat(result) { actual ->
            val configuration = checkNotNull(actual)
            assertThat(configuration.tenantId().get()).isEqualTo(providerId.toString())
            assertThat(configuration.authServerUrl().get()).isEqualTo("https://www.example.com")
            assertThat(configuration.clientId().get()).isEqualTo("client-id")
            assertThat(configuration.credentials().secret().get()).isEqualTo("secret-ref")
            assertThat(configuration.applicationType().get().toString()).isEqualTo("HYBRID")
            assertThat(configuration.discoveryEnabled().get()).isTrue()
        }
    }

    @Test
    @TestSecurity
    @RunOnVertxContext
    @DisplayName("resolve/unauthorised: non-login path resolves no tenant")
    fun resolveUnauthorisedNonLoginPath(asserter: UniAsserter) {
        // Given
        val context = routingContextFor("${API_PATH}organisation", null)

        // When
        val result = { resolver.resolve(context, requestContext()) }

        // Then
        asserter.assertNull(result)
    }

    private fun provider(): OrganisationIdentityProvider =
        OrganisationIdentityProvider(
            name = "Test provider",
            url = "https://www.example.com",
            clientId = "client-id",
            clientSecret = "secret-ref",
            enabled = true,
            order = 0,
        ).apply { id = providerId }

    private fun requestContext(): OidcRequestContext<OidcTenantConfig> = mockk<OidcRequestContext<OidcTenantConfig>>()

    private fun routingContextFor(path: String, provider: String?): RoutingContext {
        val request = mockk<HttpServerRequest>()
        every { request.path() } returns path
        every { request.getParam(OidcTenantConfigResolver.PROVIDER_QUERY_PARAMETER) } returns provider

        val context = mockk<RoutingContext>()
        every { context.request() } returns request
        return context
    }
}

/**
 * Behaviour of the organisation tenant resolver fallback.
 */
class OrganisationTenantResolverProducerTest {
    private val organisationId = UUID.fromString("22222222-2222-2222-2222-222222222222")
    private val platformConfig = mockk<PlatformConfig>(relaxed = true)

    @Test
    fun `an authentication path resolves the platform schema`() {
        // Given
        val producer = OrganisationTenantResolverProducer(platformConfig, routingContextFor("${AUTH_PATH}login"))

        // When
        val resolver = checkNotNull(producer.get())

        // Then
        assertThat(resolver.resolveTenantId()).isEqualTo(PLATFORM_SCHEMA)
        assertThat(resolver.defaultTenantId).isEqualTo(PLATFORM_SCHEMA)
        assertThat(resolver.isRoot(PLATFORM_SCHEMA)).isTrue()
    }

    @Test
    fun `an organisation header resolves the organisation tenant`() {
        // Given
        val producer =
            OrganisationTenantResolverProducer(
                platformConfig,
                routingContextFor(
                    "${API_PATH}organisation",
                    organisationId.toString()
                )
            )

        // When
        val resolver = checkNotNull(producer.get())

        // Then
        assertThat(resolver.resolveTenantId()).isEqualTo(organisationId.toString())
        assertThat(resolver.defaultTenantId).isEqualTo(organisationId.toString())
        assertThat(resolver.isRoot(organisationId.toString())).isFalse()
    }

    @Test
    fun `a missing organisation header is rejected`() {
        // Given
        val producer = OrganisationTenantResolverProducer(platformConfig, routingContextFor("${API_PATH}organisation"))

        // When / Then
        assertThrows<InvalidParameterException> { producer.get() }
    }

    @Test
    fun `an invalid organisation header is rejected`() {
        // Given
        val producer =
            OrganisationTenantResolverProducer(
                platformConfig,
                routingContextFor("${API_PATH}organisation", "not-a-uuid")
            )

        // When / Then
        assertThrows<InvalidParameterException> { producer.get() }
    }

    @Test
    fun `the fallback is used when there is no routing context`() {
        // Given
        val producer = OrganisationTenantResolverProducer(platformConfig, noRoutingContext())
        producer.tenantFallback = organisationId.toString()

        // When
        val resolver = checkNotNull(producer.get())

        // Then
        assertThat(resolver.resolveTenantId()).isEqualTo(organisationId.toString())
    }

    @Test
    fun `the routing context wins over the fallback`() {
        // Given
        val fallbackId = UUID.fromString("33333333-3333-3333-3333-333333333333")
        val producer =
            OrganisationTenantResolverProducer(
                platformConfig,
                routingContextFor("${API_PATH}organisation", organisationId.toString())
            )
        producer.tenantFallback = fallbackId.toString()

        // When
        val resolver = checkNotNull(producer.get())

        // Then
        assertThat(resolver.resolveTenantId()).isEqualTo(organisationId.toString())
    }

    @Test
    fun `no routing context and no fallback resolves no tenant`() {
        // Given
        val producer = OrganisationTenantResolverProducer(platformConfig, noRoutingContext())

        // When / Then
        assertThat(producer.get()).isNull()
    }

    private fun routingContextFor(path: String, organisationHeader: String? = null): RoutingContext {
        val request = mockk<HttpServerRequest>()
        every { request.path() } returns path
        every { request.getHeader(REQUEST_ORGANISATION_ID) } returns organisationHeader

        val context = mockk<RoutingContext>()
        every { context.request() } returns request
        return context
    }

    private fun noRoutingContext(): RoutingContext {
        val context = mockk<RoutingContext>()
        every { context.request() } throws IllegalStateException("no request")
        return context
    }
}

/**
 * Behaviour of the REST authentication challenge.
 */
class RestAuthenticationChallengeTest {
    private val challenge = RestAuthenticationChallenge()

    @Test
    fun `an unauthenticated REST call is challenged with 401`() {
        // Given
        val context = routingContextFor("${API_PATH}tasks/123")

        // When
        val isJavaScriptRequest = challenge.isJavaScriptRequest(context)
        val challengeData = challenge.getChallenge(context)

        // Then
        assertThat(isJavaScriptRequest).isTrue()
        assertThat(challengeData.status).isEqualTo(401)
    }

    @Test
    fun `the login entry point is allowed to start the authorization flow`() {
        // Given
        val loginContext = routingContextFor(LOGIN_PATH)
        val loginWithTrailingSlashContext = routingContextFor("$LOGIN_PATH/")

        // When
        val loginIsJavaScriptRequest = challenge.isJavaScriptRequest(loginContext)
        val trailingSlashIsJavaScriptRequest =
            challenge.isJavaScriptRequest(loginWithTrailingSlashContext)

        // Then
        assertThat(loginIsJavaScriptRequest).isFalse()
        assertThat(trailingSlashIsJavaScriptRequest).isFalse()
    }

    @Test
    fun `a non-API path is not treated as a REST challenge`() {
        // Given
        val context = routingContextFor("/auth/organisations")

        // When
        val isJavaScriptRequest = challenge.isJavaScriptRequest(context)

        // Then
        assertThat(isJavaScriptRequest).isFalse()
    }

    private fun routingContextFor(path: String): RoutingContext {
        val request = mockk<HttpServerRequest>()
        every { request.path() } returns path

        val context = mockk<RoutingContext>()
        every { context.request() } returns request
        return context
    }
}

/**
 * Behaviour of [SecurityHelpers] when merging the default organisation's
 * identity providers with the current organisation's providers.
 */
@QuarkusTest
@TestSecurity
class SecurityHelpersTest : ControlRoomTest() {

    private val defaultOrganisationId =
        UUID.fromString("11111111-1111-1111-1111-111111111111")
    private val otherOrganisationId =
        UUID.fromString("22222222-2222-2222-2222-222222222222")
    private val missingOrganisationId =
        UUID.fromString("55555555-5555-5555-5555-555555555555")

    private lateinit var authenticationProfileService: AuthenticationProfileService
    private lateinit var configurationService: ConfigurationService
    private lateinit var currentIdentityAssociation: CurrentIdentityAssociation
    private lateinit var databaseUpdater: DatabaseUpdater
    private lateinit var databaseUpdaterInstance: TestInstance<DatabaseUpdater>
    private lateinit var idToken: JsonWebToken
    private lateinit var identityProviderIndexService: IdentityProviderIndexService
    private lateinit var organisationService: OrganisationService
    private lateinit var organisationTenantResolverProducer: OrganisationTenantResolverProducer
    private lateinit var tenantResolver: TenantResolver
    private lateinit var helpers: SecurityHelpers

    private val organisations = mutableMapOf<String, OrgConfig>()

    @BeforeEach
    fun setUp() {
        authenticationProfileService = mockk(relaxed = true)
        configurationService = mockk()
        every { configurationService.defaultOrganisationId } returns defaultOrganisationId

        currentIdentityAssociation = mockk(relaxed = true)
        every { currentIdentityAssociation.deferredIdentity } returns Uni.createFrom().item(
            QuarkusSecurityIdentity.builder().setPrincipal { "test" }.build()
        )
        databaseUpdater = mockk(relaxed = true)
        databaseUpdaterInstance = TestInstance(databaseUpdater, resolvable = false)
        idToken = mockk(relaxed = true)
        identityProviderIndexService = mockk()
        organisationService = mockk()
        tenantResolver = mockk()
        organisationTenantResolverProducer =
            OrganisationTenantResolverProducer(
                mockk<PlatformConfig>(relaxed = true),
                mockk<RoutingContext>(relaxed = true),
            )

        helpers =
            SecurityHelpers(
                authenticationProfileService,
                configurationService,
                identityProviderIndexService,
                organisationService,
                organisationTenantResolverProducer,
                mockk(relaxed = true), // session factory
                idToken,
                currentIdentityAssociation,
                tenantResolver,
                databaseUpdaterInstance,
            )

        every { organisationService.getIdentityProviders(true) } answers {
            val tenant = organisationTenantResolverProducer.tenantFallback
            Uni.createFrom().item(organisations[tenant]?.providers ?: emptyList())
        }

        every {
            organisationService.getSetting(OrganisationSettingKey.HighlightFirstAuthenticationMethod)
        } answers {
            val tenant = organisationTenantResolverProducer.tenantFallback
            Uni.createFrom().item(organisations[tenant]?.highlight ?: false)
        }

        every {
            organisationService.getSetting(OrganisationSettingKey.IncludeDefaultAuthenticationMethods)
        } answers {
            val tenant = organisationTenantResolverProducer.tenantFallback
            Uni.createFrom().item(organisations[tenant]?.includeDefault ?: false)
        }

        every {
            organisationService.getSettings(
                setOf(
                    OrganisationSettingKey.IncludeDefaultAuthenticationMethods,
                    OrganisationSettingKey.HighlightFirstAuthenticationMethod
                )
            )
        } answers {
            val tenant = organisationTenantResolverProducer.tenantFallback
            val organisation = organisations[tenant]!!
            Uni.createFrom().item(
                mapOf(
                    OrganisationSettingKey.IncludeDefaultAuthenticationMethods to
                        organisation.includeDefault,
                    OrganisationSettingKey.HighlightFirstAuthenticationMethod to
                        organisation.highlight,
                )
            )
        }

        every { organisationService.state() } answers {
            val tenant = organisationTenantResolverProducer.tenantFallback
            Uni.createFrom().item(organisations[tenant]?.state ?: OrganisationState.NOT_INITIALISED)
        }

        organisations.clear()
    }

    @ParameterizedTest(name = "listIdentityProviders/single: {0}")
    @MethodSource("singleOrganisationCases")
    fun listIdentityProvidersSingle(testCase: ListCase) {
        assertListIdentityProviders(testCase)
    }

    @ParameterizedTest(name = "listIdentityProviders/multi/default: {0}")
    @MethodSource("multiOrganisationDefaultCases")
    fun listIdentityProvidersMultiDefault(testCase: ListCase) {
        assertListIdentityProviders(testCase)
    }

    @ParameterizedTest(name = "listIdentityProviders/multi/non-default: {0}")
    @MethodSource("multiOrganisationNonDefaultCases")
    fun listIdentityProvidersMultiNonDefault(testCase: ListCase) {
        assertListIdentityProviders(testCase)
    }

    private fun assertListIdentityProviders(testCase: ListCase) {
        // Given
        val defaultIdps = defaultProviders(testCase.defaultIdpCount)
        val otherIdps = otherProviders(testCase.otherIdpCount)

        organisations[defaultOrganisationId.toString()] =
            OrgConfig(defaultIdps, testCase.defaultHighlight, testCase.defaultIncludeDefault, OrganisationState.ACTIVE)
        organisations[otherOrganisationId.toString()] =
            OrgConfig(otherIdps, testCase.otherHighlight, testCase.otherIncludeDefault, OrganisationState.ACTIVE)
        organisations[missingOrganisationId.toString()] =
            OrgConfig(emptyList(), false, false, OrganisationState.NOT_INITIALISED)

        every { configurationService.isMultiOrganisation } returns testCase.multi
        every { tenantResolver.resolveTenantId() } returns when (testCase.target) {
            RequestTarget.DEFAULT -> defaultOrganisationId.toString()
            RequestTarget.OTHER -> otherOrganisationId.toString()
            RequestTarget.MISSING -> missingOrganisationId.toString()
        }

        // When / Then
        when (val expected = testCase.expected) {
            is ListExpected.Success -> {
                val expectedHeaders = expected.headers(defaultIdps, otherIdps)
                assertThat(identityProviders()).containsExactlyElementsOf(expectedHeaders)
            }

            is ListExpected.Failure -> {
                val failure = assertThrows<Throwable> { identityProviders() }
                assertThat(failure).isInstanceOf(expected.exception)
            }
        }
    }

    private fun identityProviders(): List<OrganisationIdentityProviderHeaderWithDisplayPreference> =
        VertxContextSupport.subscribeAndAwait { helpers.listIdentityProviders() }

    @Test
    @DisplayName("createOrganisation/authorised: provision a missing organisation through a privileged request")
    @RunOnVertxContext
    fun createOrganisationFlow(asserter: UniAsserter) {
        // Given
        val organisationId = UUID.fromString("44444444-4444-4444-8444-444444444444")
        val organisation =
            Organisation(name = "Test organisation", enabled = true).apply {
                id = organisationId
            }
        var provisioningTenant: String? = null

        databaseUpdaterInstance.resolvable = true
        every { organisationService.state() } answers {
            provisioningTenant = organisationTenantResolverProducer.tenantFallback
            Uni.createFrom().item(OrganisationState.NOT_CREATED)
        }
        every { databaseUpdater.updateOrganisation(organisationId.toString()) } returns
            Uni.createFrom().item(Unit)
        every { organisationService.create(organisation) } returns Uni.createFrom().item(organisation)

        // When
        val supplier = { helpers.createOrganisation(organisation) }

        // Then
        asserter.assertThat(supplier) { created ->
            assertThat(created).isSameAs(organisation)
            assertThat(provisioningTenant).isEqualTo(organisationId.toString())
            verify(exactly = 1) { databaseUpdater.updateOrganisation(organisationId.toString()) }
            verify(exactly = 1) { organisationService.create(organisation) }
        }
    }

    @Test
    @DisplayName("getAndSyncAuthenticationProfile/disabled: refresh personal information from the claims")
    @RunOnVertxContext
    fun disabledProfileClaimSyncRefresh(asserter: UniAsserter) {
        // Given
        val profileId = UUID.fromString("55555555-5555-4555-8555-555555555555")
        val profile =
            AuthenticationProfile(
                familyName = "Old family",
                givenName = "Old given",
                name = "Old name",
                email = "old@hamoni.ai",
                issuer = "https://issuer.example.test",
                issuerSubject = "subject-1",
                enabled = false,
            ).apply {
                id = profileId
            }

        every { idToken.issuer } returns "https://issuer.example.test"
        every { idToken.subject } returns "subject-1"
        every { idToken.claim<String>("name") } returns Optional.of("New name")
        every { idToken.claim<String>(Claims.family_name) } returns Optional.of("New family")
        every { idToken.claim<String>(Claims.given_name) } returns Optional.of("New given")
        every { idToken.claim<String>(Claims.email) } returns Optional.of("new@hamoni.ai")
        every { authenticationProfileService.get(emptySet()) } returns
            Uni.createFrom().item(profile)
        every { authenticationProfileService.updatePersonalInformation(any()) } answers {
            Uni.createFrom().item(profile)
        }

        // When
        val supplier = {
            Arc.container().instance(OrganisationTenantResolverProducer::class.java).get().tenantFallback =
                defaultOrganisationId.toString()
            helpers.getAndSyncAuthenticationProfile()
        }

        // Then
        asserter.assertThat(supplier) { actual ->
            assertThat(actual.enabled).isFalse()
            assertThat(actual.name).isEqualTo("New name")
            assertThat(actual.familyName).isEqualTo("New family")
            assertThat(actual.givenName).isEqualTo("New given")
            assertThat(actual.email).isEqualTo("new@hamoni.ai")
            verify(exactly = 1) { authenticationProfileService.updatePersonalInformation(profile) }
            verify(exactly = 0) { authenticationProfileService.create(any()) }
        }
    }

    private fun defaultProviders(count: Int): List<OrganisationIdentityProvider> =
        (0 until count).map { index ->
            provider(
                id = UUID(0, index.toLong() + 1),
                name = "Default $index",
                order = index,
            )
        }

    private fun otherProviders(count: Int): List<OrganisationIdentityProvider> =
        (0 until count).map { index ->
            provider(
                id = UUID(1, index.toLong() + 1),
                name = "Other $index",
                order = index,
            )
        }

    private fun provider(id: UUID, name: String, order: Int): OrganisationIdentityProvider =
        OrganisationIdentityProvider(
            name = name,
            url = "https://${name.lowercase().replace(' ', '-')}.example.com",
            clientId = "client-$id",
            enabled = true,
            order = order,
        ).apply { this.id = id }

    data class OrgConfig(
        val providers: List<OrganisationIdentityProvider>,
        val highlight: Boolean,
        val includeDefault: Boolean,
        val state: OrganisationState,
    )

    enum class RequestTarget {
        DEFAULT,
        OTHER,
        MISSING,
    }

    enum class IdpOrigin {
        DEFAULT,
        OTHER,
    }

    data class ExpectedIdp(val origin: IdpOrigin, val index: Int, val default: Boolean, val highlighted: Boolean)

    sealed interface ListExpected {
        data class Success(val providers: List<ExpectedIdp>) : ListExpected

        data class Failure(val exception: Class<out Throwable>) : ListExpected
    }

    data class ListCase(
        val number: Int,
        val description: String = "#$number",
        val multi: Boolean,
        val defaultIdpCount: Int,
        val defaultHighlight: Boolean,
        val defaultIncludeDefault: Boolean,
        val otherIdpCount: Int,
        val otherHighlight: Boolean,
        val otherIncludeDefault: Boolean,
        val target: RequestTarget,
        val expected: ListExpected,
    ) {
        override fun toString(): String = description
    }

    private fun ListExpected.Success.headers(
        defaultProviders: List<OrganisationIdentityProvider>,
        otherProviders: List<OrganisationIdentityProvider>,
    ): List<OrganisationIdentityProviderHeaderWithDisplayPreference> =
        providers.map { expected ->
            val provider = when (expected.origin) {
                IdpOrigin.DEFAULT -> defaultProviders[expected.index]
                IdpOrigin.OTHER -> otherProviders[expected.index]
            }

            OrganisationIdentityProviderHeaderWithDisplayPreference(
                id = provider.id!!,
                name = provider.name,
                default = expected.default,
                highlighted = expected.highlighted,
            )
        }

    companion object {
        private fun defaultIdp(index: Int, default: Boolean, highlighted: Boolean): ExpectedIdp =
            ExpectedIdp(IdpOrigin.DEFAULT, index, default, highlighted)

        private fun otherIdp(index: Int, default: Boolean, highlighted: Boolean): ExpectedIdp =
            ExpectedIdp(IdpOrigin.OTHER, index, default, highlighted)

        @JvmStatic
        private fun singleOrganisationCases(): Stream<ListCase> =
            Stream.of(
                ListCase(
                    number = 1,
                    description = "success (no preferred login method)",
                    multi = false,
                    defaultIdpCount = 2,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 0,
                    otherHighlight = false,
                    otherIncludeDefault = false,
                    target = RequestTarget.DEFAULT,
                    expected = ListExpected.Success(
                        listOf(defaultIdp(0, false, false), defaultIdp(1, false, false))
                    ),
                ),
                ListCase(
                    number = 2,
                    description = "success (with preferred login method)",
                    multi = false,
                    defaultIdpCount = 2,
                    defaultHighlight = true,
                    defaultIncludeDefault = false,
                    otherIdpCount = 0,
                    otherHighlight = false,
                    otherIncludeDefault = false,
                    target = RequestTarget.DEFAULT,
                    expected = ListExpected.Success(
                        listOf(defaultIdp(0, false, true), defaultIdp(1, false, false))
                    ),
                ),
                ListCase(
                    number = 3,
                    description = "success (with preferred login method), includeDefault set but not relevant",
                    multi = false,
                    defaultIdpCount = 2,
                    defaultHighlight = true,
                    defaultIncludeDefault = true,
                    otherIdpCount = 0,
                    otherHighlight = false,
                    otherIncludeDefault = false,
                    target = RequestTarget.DEFAULT,
                    expected = ListExpected.Success(
                        listOf(defaultIdp(0, false, true), defaultIdp(1, false, false))
                    ),
                ),
                ListCase(
                    number = 4,
                    description = "failure - request to non-default organisation in single organisation mode",
                    multi = false,
                    defaultIdpCount = 2,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = false,
                    target = RequestTarget.OTHER,
                    expected = ListExpected.Failure(EntityNotFoundException::class.java),
                ),
                ListCase(
                    number = 5,
                    description = "failure - no providers registered in the default organisation",
                    multi = false,
                    defaultIdpCount = 0,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = false,
                    target = RequestTarget.DEFAULT,
                    expected = ListExpected.Failure(ServiceException::class.java),
                ),
            )

        @JvmStatic
        private fun multiOrganisationDefaultCases(): Stream<ListCase> =
            Stream.of(
                ListCase(
                    number = 6,
                    description = "failure - no providers registered in the default organisation",
                    multi = true,
                    defaultIdpCount = 0,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = true,
                    target = RequestTarget.DEFAULT,
                    expected = ListExpected.Failure(ServiceException::class.java),
                ),
                ListCase(
                    number = 7,
                    description = "success (no preferred login method)",
                    multi = true,
                    defaultIdpCount = 2,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = true,
                    target = RequestTarget.DEFAULT,
                    expected = ListExpected.Success(
                        listOf(defaultIdp(0, true, false), defaultIdp(1, true, false))
                    ),
                ),
                ListCase(
                    number = 8,
                    description = "success (with preferred login method)",
                    multi = true,
                    defaultIdpCount = 2,
                    defaultHighlight = true,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = true,
                    target = RequestTarget.DEFAULT,
                    expected = ListExpected.Success(
                        listOf(defaultIdp(0, true, true), defaultIdp(1, true, false))
                    ),
                ),
                ListCase(
                    number = 9,
                    description = "success (no preferred login method), includeDefault set but not relevant",
                    multi = true,
                    defaultIdpCount = 2,
                    defaultHighlight = false,
                    defaultIncludeDefault = true,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = true,
                    target = RequestTarget.DEFAULT,
                    expected = ListExpected.Success(
                        listOf(defaultIdp(0, true, false), defaultIdp(1, true, false))
                    ),
                ),
                ListCase(
                    number = 10,
                    description = "failure - no providers registered in the default organisation",
                    multi = true,
                    defaultIdpCount = 0,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = true,
                    target = RequestTarget.DEFAULT,
                    expected = ListExpected.Failure(ServiceException::class.java),
                ),
            )

        @JvmStatic
        private fun multiOrganisationNonDefaultCases(): Stream<ListCase> =
            Stream.of(
                ListCase(
                    number = 11,
                    description =
                    "success (no preferred login method), organisation providers first, " +
                        "then the default organisation's providers",
                    multi = true,
                    defaultIdpCount = 2,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = true,
                    target = RequestTarget.OTHER,
                    expected = ListExpected.Success(
                        listOf(
                            otherIdp(0, false, false),
                            otherIdp(1, false, false),
                            defaultIdp(0, true, false),
                            defaultIdp(1, true, false),
                        )
                    ),
                ),
                ListCase(
                    number = 12,
                    description = "success (no preferred login method), organisation providers only",
                    multi = true,
                    defaultIdpCount = 2,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = false,
                    target = RequestTarget.OTHER,
                    expected = ListExpected.Success(listOf(otherIdp(0, false, false), otherIdp(1, false, false))),
                ),
                ListCase(
                    number = 13,
                    description =
                    "success (with preferred login method), organisation providers first, " +
                        "then the default organisation's providers",
                    multi = true,
                    defaultIdpCount = 2,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = true,
                    otherIncludeDefault = true,
                    target = RequestTarget.OTHER,
                    expected = ListExpected.Success(
                        listOf(
                            otherIdp(0, false, true),
                            otherIdp(1, false, false),
                            defaultIdp(0, true, false),
                            defaultIdp(1, true, false),
                        )
                    ),
                ),
                ListCase(
                    number = 14,
                    description =
                    "success (with preferred login method), " +
                        "the default organisation's preference does not apply",
                    multi = true,
                    defaultIdpCount = 2,
                    defaultHighlight = true,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = true,
                    otherIncludeDefault = true,
                    target = RequestTarget.OTHER,
                    expected = ListExpected.Success(
                        listOf(
                            otherIdp(0, false, true),
                            otherIdp(1, false, false),
                            defaultIdp(0, true, false),
                            defaultIdp(1, true, false),
                        )
                    ),
                ),
                ListCase(
                    number = 15,
                    description =
                    "success (no preferred login method), only the default organisation's " +
                        "providers because the organisation has none",
                    multi = true,
                    defaultIdpCount = 2,
                    defaultHighlight = true,
                    defaultIncludeDefault = false,
                    otherIdpCount = 0,
                    otherHighlight = true,
                    otherIncludeDefault = true,
                    target = RequestTarget.OTHER,
                    expected = ListExpected.Success(listOf(defaultIdp(0, true, false), defaultIdp(1, true, false))),
                ),
                ListCase(
                    number = 16,
                    description = "failure - no organisation providers and default providers excluded",
                    multi = true,
                    defaultIdpCount = 2,
                    defaultHighlight = true,
                    defaultIncludeDefault = false,
                    otherIdpCount = 0,
                    otherHighlight = true,
                    otherIncludeDefault = false,
                    target = RequestTarget.OTHER,
                    expected = ListExpected.Failure(ServiceException::class.java),
                ),
                ListCase(
                    number = 17,
                    description =
                    "success (no preferred login method), organisation providers only; " +
                        "the default organisation has none",
                    multi = true,
                    defaultIdpCount = 0,
                    defaultHighlight = true,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = false,
                    target = RequestTarget.OTHER,
                    expected = ListExpected.Success(listOf(otherIdp(0, false, false), otherIdp(1, false, false))),
                ),
                ListCase(
                    number = 18,
                    description = "failure - no providers in the organisation or the default organisation",
                    multi = true,
                    defaultIdpCount = 0,
                    defaultHighlight = true,
                    defaultIncludeDefault = false,
                    otherIdpCount = 0,
                    otherHighlight = false,
                    otherIncludeDefault = true,
                    target = RequestTarget.OTHER,
                    expected = ListExpected.Failure(ServiceException::class.java),
                ),
                ListCase(
                    number = 19,
                    description =
                    "success (no preferred login method), unknown organisation falls back " +
                        "to the default organisation's providers",
                    multi = true,
                    defaultIdpCount = 2,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = false,
                    target = RequestTarget.MISSING,
                    expected = ListExpected.Success(listOf(defaultIdp(0, true, false), defaultIdp(1, true, false))),
                ),
                ListCase(
                    number = 20,
                    description = "failure - unknown organisation and no providers in the default organisation",
                    multi = true,
                    defaultIdpCount = 0,
                    defaultHighlight = false,
                    defaultIncludeDefault = false,
                    otherIdpCount = 2,
                    otherHighlight = false,
                    otherIncludeDefault = false,
                    target = RequestTarget.MISSING,
                    expected = ListExpected.Failure(ServiceException::class.java),
                ),
            )
    }
}

/**
 * Behaviour of [SecurityHelpers.getIdentityProviderById].
 */
@QuarkusTest
class SecurityHelpersIdentityProviderTest : ControlRoomTest() {

    private val defaultOrganisationId =
        UUID.fromString("11111111-1111-1111-1111-111111111111")
    private val otherOrganisationId =
        UUID.fromString("22222222-2222-2222-2222-222222222222")
    private val providerId =
        UUID.fromString("33333333-3333-3333-3333-333333333333")

    private lateinit var configurationService: ConfigurationService
    private lateinit var currentIdentityAssociation: CurrentIdentityAssociation
    private lateinit var identityProviderIndexService: IdentityProviderIndexService
    private lateinit var organisationService: OrganisationService
    private lateinit var organisationTenantResolverProducer: OrganisationTenantResolverProducer
    private lateinit var tenantResolver: TenantResolver
    private lateinit var helpers: SecurityHelpers

    private val providerCalls = mutableListOf<String?>()
    private val indexScopes = mutableListOf<Set<UUID>>()

    @BeforeEach
    fun setUp() {
        configurationService = mockk()
        every { configurationService.defaultOrganisationId } returns defaultOrganisationId

        currentIdentityAssociation = mockk(relaxed = true)
        every { currentIdentityAssociation.deferredIdentity } returns Uni.createFrom().item(
            QuarkusSecurityIdentity.builder().setPrincipal { "test" }.build()
        )
        identityProviderIndexService = mockk()
        organisationService = mockk()
        tenantResolver = mockk()
        organisationTenantResolverProducer =
            OrganisationTenantResolverProducer(
                mockk<PlatformConfig>(relaxed = true),
                mockk<RoutingContext>(relaxed = true),
            )

        every { tenantResolver.resolveTenantId() } returns otherOrganisationId.toString()

        helpers =
            SecurityHelpers(
                mockk(relaxed = true), // authentication profile service
                configurationService,
                identityProviderIndexService,
                organisationService,
                organisationTenantResolverProducer,
                mockk(relaxed = true), // session factory
                mockk(relaxed = true), // id token
                currentIdentityAssociation,
                tenantResolver,
                mockk(relaxed = true), // database updater instance
            )

        providerCalls.clear()
        indexScopes.clear()
    }

    @Test
    @DisplayName("getIdentityProviderById/current-organisation: provider is resolved in the current scope")
    @RunOnVertxContext
    fun providerInCurrentOrganisation(asserter: UniAsserter) {
        // Given
        val provider = provider("Current provider")
        givenIndexEntry(otherOrganisationId)
        every { organisationService.getIdentityProvider(providerId, true) } answers {
            providerCalls.add(organisationTenantResolverProducer.tenantFallback)
            Uni.createFrom().item(provider)
        }

        // When
        val result = { helpers.getIdentityProviderById(providerId) }

        // Then
        asserter.assertThat(result) { actual ->
            assertThat(actual).isEqualTo(provider)
            assertThat(indexScopes).containsExactly(
                setOf(defaultOrganisationId, otherOrganisationId),
            )
            assertThat(providerCalls).containsExactly(otherOrganisationId.toString())
        }
    }

    @Test
    @DisplayName("getIdentityProviderById/default-organisation: provider is resolved in the default scope")
    @RunOnVertxContext
    fun providerInDefaultOrganisation(asserter: UniAsserter) {
        // Given
        val provider = provider("Default provider")
        givenIndexEntry(defaultOrganisationId)
        every { organisationService.getIdentityProvider(providerId, true) } answers {
            providerCalls.add(organisationTenantResolverProducer.tenantFallback)
            Uni.createFrom().item(provider)
        }

        // When
        val result = { helpers.getIdentityProviderById(providerId) }

        // Then
        asserter.assertThat(result) { actual ->
            assertThat(actual).isEqualTo(provider)
            assertThat(indexScopes).containsExactly(
                setOf(defaultOrganisationId, otherOrganisationId),
            )
            assertThat(providerCalls).containsExactly(defaultOrganisationId.toString())
        }
    }

    @Test
    @DisplayName("getIdentityProviderById/not-found: provider is rejected")
    @RunOnVertxContext
    fun providerNotFound(asserter: UniAsserter) {
        // Given
        every { identityProviderIndexService.get(providerId, any()) } answers {
            indexScopes.add(secondArg())
            Uni.createFrom().nullItem()
        }

        // When
        val result = { helpers.getIdentityProviderById(providerId) }

        // Then
        asserter.assertFailedWith(result) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
            assertThat(indexScopes).containsExactly(
                setOf(defaultOrganisationId, otherOrganisationId),
            )
            verify(exactly = 0) { organisationService.getIdentityProvider(providerId, true) }
        }
    }

    @Test
    @DisplayName("getIdentityProviderById/disabled: provider is rejected")
    @RunOnVertxContext
    fun providerDisabled(asserter: UniAsserter) {
        // Given
        givenIndexEntry(otherOrganisationId)
        every { organisationService.getIdentityProvider(providerId, true) } answers {
            providerCalls.add(organisationTenantResolverProducer.tenantFallback)
            Uni.createFrom().failure(
                ServiceException(OrganisationService::getIdentityProvider, "identity provider not found"),
            )
        }

        // When
        val result = { helpers.getIdentityProviderById(providerId) }

        // Then
        asserter.assertFailedWith(result) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
            assertThat(providerCalls).containsExactly(otherOrganisationId.toString())
        }
    }

    private fun givenIndexEntry(organisationId: UUID) {
        every { identityProviderIndexService.get(providerId, any()) } answers {
            indexScopes.add(secondArg())
            Uni.createFrom().item(
                IdentityProviderIndex(
                    organisationId = organisationId,
                ).apply { id = providerId },
            )
        }
    }

    private fun provider(name: String): OrganisationIdentityProvider =
        OrganisationIdentityProvider(
            name = name,
            url = "https://$name.example.com",
            clientId = "client-$providerId",
            enabled = true,
            order = 0,
        ).apply { id = providerId }
}

/**
 * Behaviour of [PlatformAuthoriser] with mocked repositories and identities.
 *
 * Where the current implementation deviates from the original implementation approach, the tests below
 * follow the code:
 * - [Relationship] and [Permission] are top-level enums in `common-core`.
 * - A bare or unmatched system identity fails [PlatformAuthoriser] organisation relationship resolution
 *   with [NotAuthorisedException]; the AuthenticationProfile and UserProfile system branches still resolve
 *   [Relationship.NONE].
 * - [PlatformAuthoriser.getRoles] returns the mapped passed roles for a system identity. A standard caller
 *   distinguishes an invalid organisation identifier ([ServiceException]), a missing caller identifier
 *   ([SecurityException]), non-active organisation states, empty role rows ([NotAuthorisedException]) and the
 *   effective role projection; a state lookup failure currently propagates unchanged.
 */
@QuarkusTest
class PlatformAuthoriserTest : ControlRoomTest() {

    @Inject
    lateinit var currentIdentityAssociation: CurrentIdentityAssociation

    private val defaultOrganisationUuid: UUID = ControlRoomTest.defaultOrganisationUuid
    private val defaultOrganisationId: String = ControlRoomTest.defaultOrganisationId
    private val organisationId: UUID = UUID.fromString("22222222-2222-4222-8222-222222222222")
    private val otherOrganisationId: UUID = UUID.fromString("33333333-3333-4333-8333-333333333333")
    private val callerId: UUID = UUID.fromString(AUTHORISER_CALLER_ID)
    private val targetId: UUID = UUID.fromString("44444444-4444-4444-8444-444444444444")

    private lateinit var configurationService: ConfigurationService
    private lateinit var tenantResolver: TenantResolver
    private lateinit var organisationRepository: Organisation.Repo
    private lateinit var authenticationProfileRepository: AuthenticationProfile.Repo
    private lateinit var userProfileRepository: UserProfile.Repo

    @BeforeEach
    fun setUp() {
        configurationService = mockk()
        every { configurationService.defaultOrganisationId } returns defaultOrganisationUuid
        every { configurationService.isMultiOrganisation } returns false
        every { configurationService.isMultiOrganisationSelfProvisioning } returns false

        tenantResolver = mockk()
        every { tenantResolver.resolveTenantId() } returns defaultOrganisationId
        every { tenantResolver.isRoot(any()) } returns false

        organisationRepository = mockk()
        authenticationProfileRepository = mockk()
        userProfileRepository = mockk()
    }

    @Test
    @DisplayName("steward/authorised: pass every permission granted by the steward row")
    @TestSecurity
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun stewardGrants(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(authoriser, Organisation::class, organisationId, Permission.entries.toSet())
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("owner/authorised: pass read, full read and update")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun ownerGrants(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.OWNER)
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(
                authoriser,
                Organisation::class,
                organisationId,
                setOf(Permission.READ, Permission.READ_FULL, Permission.UPDATE),
            )
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("selfAuthenticationProfileCreate/authorised: owner may create their own authentication profile")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun selfAuthenticationProfileCreate(asserter: UniAsserter) {
        // Given
        givenTenant(defaultOrganisationId)
        givenAuthenticationProfileRelationship(Relationship.OWNER, objectId = callerId)
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(
                authoriser,
                AuthenticationProfile::class,
                callerId,
                setOf(Permission.CREATE, Permission.READ, Permission.READ_FULL, Permission.UPDATE),
            )
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
        assertPermissionsDenied(
            asserter,
            authoriser,
            AuthenticationProfile::class,
            callerId,
            setOf(Permission.DELETE, Permission.UPDATE_FULL),
        )
    }

    @Test
    @DisplayName("affiliated/authorised: pass read and deny full read")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun affiliatedReadOnly(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.AFFILIATED)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            authoriser.checkObjectPermission(Permission.READ, Organisation::class, organisationId)
        }) {
            assertThat(it).isEqualTo(Unit)
        }
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.READ_FULL),
        )
    }

    @Test
    @DisplayName("userProfileAffiliated/authorised: pass read and deny full read")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun userProfileAffiliatedReadOnly(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenUserProfileRelationship(Relationship.AFFILIATED)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({ authoriser.checkObjectPermission(Permission.READ, UserProfile::class, targetId) }) {
            assertThat(it).isEqualTo(Unit)
        }
        assertPermissionsDenied(
            asserter,
            authoriser,
            UserProfile::class,
            targetId,
            setOf(Permission.READ_FULL),
        )
    }

    @Test
    @DisplayName("createWithNullIdentifier/authorised: allow creation with a null identifier")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun createWithNullIdentifier(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenUserProfileRelationship(Relationship.STEWARD, objectId = null)
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.checkObjectPermission(Permission.CREATE, UserProfile::class, null) }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("permittedCheck/authorised: return unit and change no state")
    @TestSecurity
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun permittedCheckReturnsUnitAndKeepsState(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.checkObjectPermission(Permission.READ, Organisation::class, organisationId) }

        // Then
        asserter.assertThat(supplier) { result ->
            assertThat(result).isEqualTo(Unit)
            verify(exactly = 0) { organisationRepository.evaluateRelationship(any(), any(), any()) }
            verify(exactly = 0) { authenticationProfileRepository.evaluateRelationship(any(), any(), any()) }
            verify(exactly = 0) { userProfileRepository.evaluateRelationship(any(), any(), any()) }
        }
    }

    @Test
    @DisplayName("ownerRow/authorised: resolve an organisation owner row to owner")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun ownerRowResolvesOwner(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.OWNER)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            checkPermissions(
                authoriser,
                Organisation::class,
                organisationId,
                setOf(Permission.READ, Permission.READ_FULL, Permission.UPDATE),
            )
        }) { assertThat(it).isEqualTo(Unit) }
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.CREATE, Permission.DELETE, Permission.UPDATE_FULL),
        )
    }

    @Test
    @DisplayName("personProvisioningSteward/authorised: resolve the default organisation provisioning steward")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun personProvisioningStewardEnabledDefault(asserter: UniAsserter) {
        // Given
        givenTenant(defaultOrganisationId)
        givenOrganisationRelationship(Relationship.STEWARD, objectId = defaultOrganisationUuid)
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(
                authoriser,
                Organisation::class,
                defaultOrganisationUuid,
                Permission.entries.toSet(),
            )
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("systemProvisioningSteward/authorised: grant all six permissions on the selected tenant")
    @TestSecurity
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun systemProvisioningStewardGrants(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(authoriser, Organisation::class, organisationId, Permission.entries.toSet())
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("defaultOrganisationPlatformRow/authorised: resolve the default organisation platform role")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun defaultOrganisationPlatformRow(asserter: UniAsserter) {
        // Given
        givenTenant(defaultOrganisationId)
        givenAuthenticationProfileRelationship(Relationship.STEWARD)
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(
                authoriser,
                AuthenticationProfile::class,
                targetId,
                Permission.entries.toSet(),
            )
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("teamHeldOwnerRow/unauthorised: do not resolve a team-held owner row to owner")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun teamHeldOwnerRowDoesNotResolve(asserter: UniAsserter) {
        // Given
        // Mocked relationship outcome; team-held row filtering is covered by the real-data repository tests.
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.AFFILIATED)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            authoriser.checkObjectPermission(Permission.READ, Organisation::class, organisationId)
        }) {
            assertThat(it).isEqualTo(Unit)
        }
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.READ_FULL, Permission.UPDATE),
        )
    }

    @Test
    @DisplayName("authenticationProfileStewardWinsOverSelfOwner/authorised: resolve steward on own profile")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun authenticationProfileStewardWinsOverSelfOwner(asserter: UniAsserter) {
        // Given
        givenTenant(defaultOrganisationId)
        givenAuthenticationProfileRelationship(Relationship.STEWARD, objectId = callerId)
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(
                authoriser,
                AuthenticationProfile::class,
                callerId,
                Permission.entries.toSet(),
            )
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("selfOwner/authorised: resolve owner on own profile without the platform role")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun selfOwnerWhenNoSteward(asserter: UniAsserter) {
        // Given
        givenTenant(defaultOrganisationId)
        givenAuthenticationProfileRelationship(Relationship.OWNER, objectId = callerId)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            checkPermissions(
                authoriser,
                AuthenticationProfile::class,
                callerId,
                setOf(Permission.CREATE, Permission.READ, Permission.READ_FULL, Permission.UPDATE),
            )
        }) { assertThat(it).isEqualTo(Unit) }
        assertPermissionsDenied(
            asserter,
            authoriser,
            AuthenticationProfile::class,
            callerId,
            setOf(Permission.DELETE, Permission.UPDATE_FULL),
        )
    }

    @Test
    @DisplayName("platformAdminRowOnlyInDefaultTenant/authorised: honour the row only in the default tenant")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun platformAdminRowOnlyInDefaultTenant(asserter: UniAsserter) {
        // Given
        // The default-tenant repository row is stubbed as STEWARD; the real default-organisation query is
        // covered by AuthenticationProfileRepoTest. This checks that the authoriser does not use that result
        // in another tenant.
        givenTenant(defaultOrganisationId)
        givenAuthenticationProfileRelationship(Relationship.STEWARD)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            authoriser.checkObjectPermission(Permission.READ_FULL, AuthenticationProfile::class, targetId)
        }) { assertThat(it).isEqualTo(Unit) }
        asserter.execute<Unit> {
            givenTenant(otherOrganisationId.toString())
            Uni.createFrom().item(Unit)
        }
        asserter.assertFailedWith({
            authoriser.checkObjectPermission(Permission.READ_FULL, AuthenticationProfile::class, targetId)
        }) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
            verify(exactly = 1) {
                authenticationProfileRepository.evaluateRelationship(
                    targetId,
                    callerId,
                    defaultOrganisationUuid,
                )
            }
        }
    }

    @Test
    @DisplayName("systemSignInReads/authorised: grant full read for the sign-in provider reads")
    @TestSecurity
    @TestSecurityRoles(Role.ORG_ORGANISATION_OWNER)
    @RunOnVertxContext
    fun systemSignInReads(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.checkObjectPermission(Permission.READ_FULL, Organisation::class, organisationId) }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("systemStateRead/authorised: grant full read for state")
    @TestSecurity
    @TestSecurityRoles(Role.ORG_ORGANISATION_OWNER)
    @RunOnVertxContext
    fun systemStateRead(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(
                authoriser,
                Organisation::class,
                organisationId,
                setOf(Permission.READ, Permission.READ_FULL, Permission.UPDATE),
            )
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("bareSystemIdentity/unauthorised: deny a bare system identity every permission")
    @TestSecurity
    @TestSecurityRoles
    @RunOnVertxContext
    fun bareSystemIdentityDenied(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When / Then
        // The organisation branch rejects an unmatched system identity rather than returning NONE.
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            Permission.entries.toSet(),
            expectedFailure = NotAuthorisedException::class.java,
        )
        // The other system branches still resolve NONE.
        assertPermissionsDenied(
            asserter,
            authoriser,
            AuthenticationProfile::class,
            targetId,
            setOf(Permission.READ),
        )
        assertPermissionsDenied(
            asserter,
            authoriser,
            UserProfile::class,
            targetId,
            setOf(Permission.READ),
        )
    }

    @Test
    @DisplayName("systemRoleMapping/authorised: map the passed owner role to its matrix row")
    @TestSecurity
    @TestSecurityRoles(Role.ORG_ORGANISATION_OWNER)
    @RunOnVertxContext
    fun systemRoleMapping(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            checkPermissions(
                authoriser,
                Organisation::class,
                organisationId,
                setOf(Permission.READ, Permission.READ_FULL, Permission.UPDATE),
            )
        }) { assertThat(it).isEqualTo(Unit) }
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.CREATE, Permission.DELETE, Permission.UPDATE_FULL),
        )
        assertPermissionsDenied(
            asserter,
            authoriser,
            AuthenticationProfile::class,
            targetId,
            setOf(Permission.READ),
        )
        assertPermissionsDenied(
            asserter,
            authoriser,
            UserProfile::class,
            targetId,
            setOf(Permission.READ),
        )
    }

    @Test
    @DisplayName("userProfileSelfOwner/authorised: grant the self owner row")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun userProfileSelfOwner(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenUserProfileRelationship(Relationship.OWNER, objectId = callerId)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            checkPermissions(
                authoriser,
                UserProfile::class,
                callerId,
                setOf(Permission.READ, Permission.READ_FULL, Permission.UPDATE, Permission.DELETE),
            )
        }) { assertThat(it).isEqualTo(Unit) }
        assertPermissionsDenied(
            asserter,
            authoriser,
            UserProfile::class,
            callerId,
            setOf(Permission.CREATE, Permission.UPDATE_FULL),
        )
    }

    @Test
    @DisplayName("userProfileSteward/authorised: grant all six permissions to a user profile steward")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun userProfileStewardAllGrants(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenUserProfileRelationship(Relationship.STEWARD)
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(authoriser, UserProfile::class, targetId, Permission.entries.toSet())
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("systemUserAdmin/authorised: map the passed user admin role to user profile steward")
    @TestSecurity
    @TestSecurityRoles(Role.ORG_USER_ADMIN)
    @RunOnVertxContext
    fun systemUserAdmin(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(authoriser, UserProfile::class, targetId, Permission.entries.toSet())
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("teamHeldUserAdminRow/unauthorised: do not resolve a team-held user admin row to steward")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun teamHeldUserAdminRowDoesNotResolve(asserter: UniAsserter) {
        // Given
        // Mocked relationship outcome; team-held row filtering is covered by the real-data repository tests.
        givenTenant(organisationId.toString())
        givenUserProfileRelationship(Relationship.AFFILIATED)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({ authoriser.checkObjectPermission(Permission.READ, UserProfile::class, targetId) }) {
            assertThat(it).isEqualTo(Unit)
        }
        assertPermissionsDenied(
            asserter,
            authoriser,
            UserProfile::class,
            targetId,
            setOf(Permission.READ_FULL, Permission.UPDATE_FULL),
        )
    }

    @Test
    @DisplayName("userAdminScopedToOrganisation/unauthorised: deny the role outside its organisation")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun userAdminScopedToOrganisation(asserter: UniAsserter) {
        // Given
        // Mocked relationship results: this checks that the authoriser delegates to the repository and denies
        // when the repository resolves NONE, not that the repository scopes the user-admin row to its
        // organisation. Real-data tenant scoping is covered by UserProfileRepoTest.
        givenTenant(organisationId.toString())
        var calls = 0
        every { userProfileRepository.evaluateRelationship(targetId, callerId, null) } answers {
            calls += 1
            Uni.createFrom().item(if (calls == 1) Relationship.STEWARD else Relationship.NONE)
        }
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            authoriser.checkObjectPermission(Permission.READ_FULL, UserProfile::class, targetId)
        }) { assertThat(it).isEqualTo(Unit) }
        asserter.assertFailedWith({
            authoriser.checkObjectPermission(Permission.READ_FULL, UserProfile::class, targetId)
        }) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
            verify(exactly = 2) { userProfileRepository.evaluateRelationship(targetId, callerId, null) }
        }
    }

    @Test
    @DisplayName("disabledOrganisation/unauthorised: deny a disabled organisation")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun disabledOrganisation(asserter: UniAsserter) {
        // Given
        // Mocked NONE relationship; the disabled-organisation query result is covered by the real-data
        // repository tests.
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.NONE)
        val authoriser = newAuthoriser(multiOrganisation = true, selfProvisioning = true)

        // When / Then
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.READ, Permission.READ_FULL, Permission.UPDATE, Permission.DELETE),
        )
    }

    @Test
    @DisplayName("personProvisioningSteward/unauthorised: deny a person steward on a disabled organisation")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun personProvisioningStewardOnDisabledOrganisation(asserter: UniAsserter) {
        // Given
        // Mocked NONE relationship; the disabled-organisation query result is covered by the real-data
        // repository tests.
        givenTenant(defaultOrganisationId)
        givenOrganisationRelationship(Relationship.NONE, objectId = defaultOrganisationUuid)
        val authoriser = newAuthoriser()

        // When / Then
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            defaultOrganisationUuid,
            setOf(Permission.READ_FULL),
        )
    }

    @Test
    @DisplayName("disabledProfile/unauthorised: deny a disabled user profile organisation and profile access")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun disabledProfileResolvesNone(asserter: UniAsserter) {
        // Given
        // Mocked NONE relationships; disabled-profile query behaviour is covered by the real-data repository tests.
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.NONE)
        givenUserProfileRelationship(Relationship.NONE)
        val authoriser = newAuthoriser()

        // When / Then
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.READ),
        )
        assertPermissionsDenied(
            asserter,
            authoriser,
            UserProfile::class,
            targetId,
            setOf(Permission.READ),
        )
    }

    @Test
    @DisplayName("disabledAuthenticationProfile/authorised: resolve owner on own disabled profile")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun disabledAuthenticationProfileSelfOwner(asserter: UniAsserter) {
        // Given
        givenTenant(defaultOrganisationId)
        givenAuthenticationProfileRelationship(Relationship.OWNER, objectId = callerId)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            checkPermissions(
                authoriser,
                AuthenticationProfile::class,
                callerId,
                setOf(Permission.CREATE, Permission.READ, Permission.READ_FULL, Permission.UPDATE),
            )
        }) { assertThat(it).isEqualTo(Unit) }
        assertPermissionsDenied(
            asserter,
            authoriser,
            AuthenticationProfile::class,
            callerId,
            setOf(Permission.DELETE, Permission.UPDATE_FULL),
        )
    }

    @Test
    @DisplayName("userProfileAffiliated/authorised: resolve affiliated when both profiles are enabled")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun userProfileAffiliatedResolvesWithBothEnabled(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenUserProfileRelationship(Relationship.AFFILIATED)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({ authoriser.checkObjectPermission(Permission.READ, UserProfile::class, targetId) }) {
            assertThat(it).isEqualTo(Unit)
        }
        assertPermissionsDenied(
            asserter,
            authoriser,
            UserProfile::class,
            targetId,
            setOf(Permission.READ_FULL),
        )
    }

    @Test
    @DisplayName("disabledUserProfileSelfAuthenticationProfileOwner/authorised: resolve owner on own profile")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun disabledUserProfileSelfAuthenticationProfileOwner(asserter: UniAsserter) {
        // Given
        givenTenant(defaultOrganisationId)
        givenAuthenticationProfileRelationship(Relationship.OWNER, objectId = callerId)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            checkPermissions(
                authoriser,
                AuthenticationProfile::class,
                callerId,
                setOf(Permission.CREATE, Permission.READ, Permission.READ_FULL, Permission.UPDATE),
            )
        }) { assertThat(it).isEqualTo(Unit) }
        assertPermissionsDenied(
            asserter,
            authoriser,
            AuthenticationProfile::class,
            callerId,
            setOf(Permission.DELETE, Permission.UPDATE_FULL),
        )
    }

    @Test
    @DisplayName("nonePrincipal/unauthorised: deny every permission to a none relationship")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun nonePrincipalDenied(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.NONE)
        val authoriser = newAuthoriser()

        // When / Then
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            Permission.entries.toSet(),
        )
    }

    @Test
    @DisplayName("absentPermission/unauthorised: deny a permission absent from the matrix")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun absentPermissionDenied(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.AFFILIATED)
        val authoriser = newAuthoriser()

        // When / Then
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.CREATE, Permission.UPDATE, Permission.UPDATE_FULL, Permission.DELETE),
        )
    }

    @Test
    @DisplayName("nullIdentifierNonCreate/unauthorised: reject non-creation checks with a null identifier")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun nullIdentifierNonCreateRejected(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When / Then
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            null,
            setOf(Permission.READ, Permission.UPDATE, Permission.DELETE),
            expectedFailure = IllegalArgumentException::class.java,
        )
    }

    @Test
    @DisplayName("failedCheck/unauthorised: return a SecurityException failure")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun failedCheckReturnsSecurityException(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.AFFILIATED)
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.checkObjectPermission(Permission.READ_FULL, Organisation::class, organisationId) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
        }
    }

    @Test
    @DisplayName("nonDefaultOrganisationPlatformRow/unauthorised: ignore a platform row on a non-default organisation")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun nonDefaultOrganisationPlatformRowInert(asserter: UniAsserter) {
        // Given
        // Mocked AFFILIATED relationship; the organisation row filtering is covered by the real-data repository
        // tests.
        givenTenant(otherOrganisationId.toString())
        givenOrganisationRelationship(Relationship.AFFILIATED, objectId = otherOrganisationId)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            authoriser.checkObjectPermission(Permission.READ, Organisation::class, otherOrganisationId)
        }) { assertThat(it).isEqualTo(Unit) }
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            otherOrganisationId,
            setOf(Permission.READ_FULL, Permission.UPDATE),
        )
    }

    @Test
    @DisplayName("systemRoleTenantScoped/unauthorised: deny a passed role outside its tenant")
    @TestSecurity
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun systemRoleTenantScoped(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.checkObjectPermission(Permission.READ, Organisation::class, otherOrganisationId) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
            verify(exactly = 0) { organisationRepository.evaluateRelationship(any(), any(), any()) }
        }
    }

    @Test
    @DisplayName("noOrganisationTenant/unauthorised: do not read the default organisation's platform rows")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun noOrganisationTenantNoPlatformRole(asserter: UniAsserter) {
        // Given
        givenTenant(PLATFORM_SCHEMA)
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertFailedWith({
            authoriser.checkObjectPermission(Permission.READ, AuthenticationProfile::class, targetId)
        }) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
            verify(exactly = 0) {
                authenticationProfileRepository.evaluateRelationship(any(), any(), any())
            }
        }
        // Self-ownership still resolves by identifier equality without a repository query.
        asserter.assertThat({
            authoriser.checkObjectPermission(Permission.UPDATE, AuthenticationProfile::class, callerId)
        }) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("authenticationProfileSteward/unauthorised: deny steward when the default organisation is disabled")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun authenticationProfileStewardDeniedOnDisabledDefaultOrganisation(asserter: UniAsserter) {
        // Given
        // The repository outcomes for a disabled default organisation are stubbed here; the real query is covered
        // by AuthenticationProfileRepoTest.
        givenTenant(defaultOrganisationId)
        every {
            authenticationProfileRepository.evaluateRelationship(any(), callerId, defaultOrganisationUuid)
        } answers {
            Uni.createFrom().item(
                if (firstArg<UUID?>() == callerId) Relationship.OWNER else Relationship.NONE
            )
        }
        val authoriser = newAuthoriser()

        // When / Then
        // A self caller still resolves OWNER, but never STEWARD.
        asserter.assertThat({
            authoriser.checkObjectPermission(Permission.UPDATE, AuthenticationProfile::class, callerId)
        }) { assertThat(it).isEqualTo(Unit) }
        assertPermissionsDenied(
            asserter,
            authoriser,
            AuthenticationProfile::class,
            callerId,
            setOf(Permission.DELETE, Permission.UPDATE_FULL),
        )
        // Another identity resolves NONE.
        assertPermissionsDenied(
            asserter,
            authoriser,
            AuthenticationProfile::class,
            targetId,
            setOf(Permission.READ),
        )
    }

    @Test
    @DisplayName("selfOwnerCannotCreateForAnotherIdentity/unauthorised: deny self owner creation for another identity")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun selfOwnerCannotCreateForAnotherIdentity(asserter: UniAsserter) {
        // Given
        givenTenant(defaultOrganisationId)
        givenAuthenticationProfileRelationship(Relationship.NONE)
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            authoriser.checkObjectPermission(Permission.CREATE, AuthenticationProfile::class, targetId)
        }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
            verify(exactly = 1) {
                authenticationProfileRepository.evaluateRelationship(
                    targetId,
                    callerId,
                    defaultOrganisationUuid,
                )
            }
        }
    }

    @Test
    @DisplayName("stewardPassesDisabledMemberProfile/authorised: grant steward access to a disabled member profile")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun stewardPassesDisabledMemberProfile(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenUserProfileRelationship(Relationship.STEWARD)
        val authoriser = newAuthoriser()

        // When
        val supplier = {
            checkPermissions(
                authoriser,
                UserProfile::class,
                targetId,
                setOf(
                    Permission.READ,
                    Permission.READ_FULL,
                    Permission.UPDATE,
                    Permission.UPDATE_FULL,
                    Permission.DELETE,
                ),
            )
        }

        // Then
        asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
    }

    @Test
    @DisplayName("agentIdentity/unauthorised: grant no access to an agent identity")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.AGENT)
    @RunOnVertxContext
    fun agentIdentityResolvesNone(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.NONE)
        givenAuthenticationProfileRelationship(Relationship.NONE)
        givenUserProfileRelationship(Relationship.NONE)
        val authoriser = newAuthoriser()

        // When / Then
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.READ),
        )
        assertPermissionsDenied(
            asserter,
            authoriser,
            AuthenticationProfile::class,
            targetId,
            setOf(Permission.READ),
        )
        assertPermissionsDenied(
            asserter,
            authoriser,
            UserProfile::class,
            targetId,
            setOf(Permission.READ),
        )
    }

    @Test
    @DisplayName("userIdentityRolesInert/unauthorised: ignore organisation roles on a user identity")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(Role.ORG_ORGANISATION_OWNER, type = IdType.USER)
    @RunOnVertxContext
    fun userIdentityRolesInert(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(Relationship.NONE)
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.checkObjectPermission(Permission.READ_FULL, Organisation::class, organisationId) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
            verify(exactly = 1) {
                organisationRepository.evaluateRelationship(
                    organisationId,
                    callerId,
                    defaultOrganisationUuid,
                )
            }
        }
    }

    @Test
    @DisplayName("systemMember/unauthorised: deny full read to a system member")
    @TestSecurity
    @TestSecurityRoles(Role.ORG_ORGANISATION_MEMBER)
    @RunOnVertxContext
    fun systemMemberDeniedReadFull(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            authoriser.checkObjectPermission(Permission.READ, Organisation::class, organisationId)
        }) {
            assertThat(it).isEqualTo(Unit)
        }
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.READ_FULL, Permission.UPDATE, Permission.DELETE),
        )
    }

    @Test
    @DisplayName("systemOwner/unauthorised: deny create and delete to a system owner")
    @TestSecurity
    @TestSecurityRoles(Role.ORG_ORGANISATION_OWNER)
    @RunOnVertxContext
    fun systemOwnerDeniedCreateDelete(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When / Then
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.CREATE, Permission.DELETE, Permission.UPDATE_FULL),
        )
    }

    @Test
    @DisplayName("systemPassedOrganisationRoles/authorised: map a passed member role to affiliated")
    @TestSecurity
    @TestSecurityRoles(Role.ORG_ORGANISATION_MEMBER)
    @RunOnVertxContext
    fun systemPassedOrganisationRoles(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val authoriser = newAuthoriser()

        // When / Then
        asserter.assertThat({
            authoriser.checkObjectPermission(Permission.READ, Organisation::class, organisationId)
        }) {
            assertThat(it).isEqualTo(Unit)
        }
        assertPermissionsDenied(
            asserter,
            authoriser,
            Organisation::class,
            organisationId,
            setOf(Permission.CREATE, Permission.UPDATE, Permission.READ_FULL),
        )
    }

    @Test
    @DisplayName("userProfileAffiliated/unauthorised: deny affiliated when a profile is not enabled")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun userProfileAffiliatedDeniedWhenNotEnabled(asserter: UniAsserter) {
        // Given
        // Mocked NONE relationship; the disabled-profile query result is covered by the real-data repository tests.
        givenTenant(organisationId.toString())
        givenUserProfileRelationship(Relationship.NONE)
        val authoriser = newAuthoriser()

        // When / Then
        assertPermissionsDenied(
            asserter,
            authoriser,
            UserProfile::class,
            targetId,
            setOf(Permission.READ, Permission.READ_FULL),
        )
    }

    @Test
    @DisplayName("userProfileNoOrganisationTenant/unauthorised: deny without an organisation tenant")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun userProfileNoOrganisationTenant(asserter: UniAsserter) {
        // Given
        givenTenant(PLATFORM_SCHEMA)
        every { tenantResolver.isRoot(PLATFORM_SCHEMA) } returns true
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.checkObjectPermission(Permission.READ, UserProfile::class, targetId) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
            verify(exactly = 0) { userProfileRepository.evaluateRelationship(any(), any(), any()) }
        }
    }

    @Test
    @DisplayName("userProfileAffiliatedCrossOrganisation/unauthorised: deny affiliated in another organisation")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun userProfileAffiliatedCrossOrganisation(asserter: UniAsserter) {
        // Given
        // Mocked NONE relationship; cross-organisation user-profile resolution is covered by the real-data
        // UserProfileRepoTest second-schema cases.
        givenTenant(otherOrganisationId.toString())
        givenUserProfileRelationship(Relationship.NONE)
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.checkObjectPermission(Permission.READ, UserProfile::class, targetId) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
            verify(exactly = 1) { userProfileRepository.evaluateRelationship(targetId, callerId, null) }
        }
    }

    @Test
    @DisplayName("authenticationProfileAffiliated/unauthorised: grant no permission to an affiliated relationship")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun authenticationProfileAffiliatedHasNoPermissions(asserter: UniAsserter) {
        // Given
        givenTenant(defaultOrganisationId)
        givenAuthenticationProfileRelationship(Relationship.AFFILIATED)
        val authoriser = newAuthoriser()

        // When / Then
        assertPermissionsDenied(
            asserter,
            authoriser,
            AuthenticationProfile::class,
            targetId,
            Permission.entries.toSet(),
        )
    }

    @Test
    @DisplayName("getRoles/system: return the mapped passed roles")
    @TestSecurity
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING, Role.ORG_ORGANISATION_OWNER)
    @RunOnVertxContext
    fun getRolesSystemReturnsPassedRoles(asserter: UniAsserter) {
        // Given
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.getRoles() }

        // Then
        asserter.assertThat(supplier) { roles ->
            assertThat(roles).containsExactlyInAnyOrder(
                Role.PFM_ORGANISATION_PROVISIONING,
                Role.ORG_ORGANISATION_OWNER,
            )
        }
    }

    @Test
    @DisplayName("getRoles/unauthorised: reject an invalid organisation identifier")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun getRolesInvalidOrganisationIdentifier(asserter: UniAsserter) {
        // Given
        givenTenant("not-a-uuid")
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.getRoles() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
            verify(exactly = 0) { organisationRepository.getOrganisationState(any()) }
        }
    }

    @Test
    @DisplayName("getRoles/unauthorised: reject a missing caller identifier")
    @TestSecurity
    @RunOnVertxContext
    fun getRolesMissingCallerIdentifier(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val identity =
            QuarkusSecurityIdentity.builder()
                .setPrincipal { "missing-caller-id" }
                .addAttribute(ID_ATTRIBUTE_ID_TYPE, IdType.USER)
                .setAnonymous(false)
                .build()
        val authoriser = newAuthoriser(identity)

        // When
        val supplier = { authoriser.getRoles() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
            verify(exactly = 0) { organisationRepository.getOrganisationState(any()) }
        }
    }

    @ParameterizedTest(name = "getRoles/not-created-or-initialised: {0}")
    @MethodSource("notCreatedOrInitialisedStates")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun getRolesNotCreatedOrNotInitialised(state: OrganisationState) {
        val asserter = DefaultUniAsserter()

        // Given
        givenTenant(organisationId.toString())
        every { organisationRepository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(state)
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.getRoles() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(ServiceException::class.java)
            verify(exactly = 0) { organisationRepository.getRolesHeld(any(), any()) }
        }

        VertxContextSupport.subscribeAndAwait { asserter.asUni() }
    }

    @ParameterizedTest(name = "getRoles/disabled-or-error: {0}")
    @MethodSource("disabledOrErrorStates")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun getRolesDisabledOrError(state: OrganisationState) {
        val asserter = DefaultUniAsserter()

        // Given
        givenTenant(organisationId.toString())
        every { organisationRepository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(state)
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.getRoles() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(SecurityException::class.java)
            verify(exactly = 0) { organisationRepository.getRolesHeld(any(), any()) }
        }

        VertxContextSupport.subscribeAndAwait { asserter.asUni() }
    }

    @Test
    @DisplayName("getRoles/unauthorised: propagate a failed organisation state lookup")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun getRolesStateLookupFailure(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        val stateFailure = ServiceException(PlatformAuthoriser::getRoles, "state lookup failed")
        every { organisationRepository.getOrganisationState(organisationId) } returns
            Uni.createFrom().failure(stateFailure)
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.getRoles() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            // The current refactor propagates the repository failure unchanged.
            assertThat(failure).isSameAs(stateFailure)
            verify(exactly = 0) { organisationRepository.getRolesHeld(any(), any()) }
        }
    }

    @Test
    @DisplayName("getRoles/unauthorised: reject empty role rows")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun getRolesEmptyRoleRows(asserter: UniAsserter) {
        // Given
        givenTenant(organisationId.toString())
        every { organisationRepository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(OrganisationState.ACTIVE)
        every { organisationRepository.getRolesHeld(callerId, defaultOrganisationUuid) } returns
            Uni.createFrom().item(emptyList())
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.getRoles() }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(NotAuthorisedException::class.java)
            verify(exactly = 1) {
                organisationRepository.getRolesHeld(callerId, defaultOrganisationUuid)
            }
        }
    }

    @ParameterizedTest(name = "getRoles/effective: {0}")
    @MethodSource("getRolesCases")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun getRolesEffectiveRoles(testCase: GetRolesCase) {
        val asserter = DefaultUniAsserter()

        // Given
        givenTenant(organisationId.toString())
        every { organisationRepository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(OrganisationState.ACTIVE)
        every { organisationRepository.getRolesHeld(callerId, defaultOrganisationUuid) } returns
            Uni.createFrom().item(testCase.heldRoles)
        val authoriser = newAuthoriser()

        // When
        val supplier = { authoriser.getRoles() }

        // Then
        asserter.assertThat(supplier) { roles ->
            assertThat(roles).containsExactlyInAnyOrderElementsOf(testCase.expectedRoles)
            verify(exactly = 1) {
                organisationRepository.getRolesHeld(callerId, defaultOrganisationUuid)
            }
        }

        VertxContextSupport.subscribeAndAwait { asserter.asUni() }
    }

    @ParameterizedTest(name = "conditionalOrganisationGrant/{0}")
    @MethodSource("conditionalGrantCases")
    @TestSecurity(user = AUTHORISER_CALLER_ID)
    @TestSecurityRoles(type = IdType.USER)
    @RunOnVertxContext
    fun conditionalOrganisationGrant(testCase: ConditionalGrantCase) {
        val asserter = DefaultUniAsserter()

        // Given
        givenTenant(organisationId.toString())
        givenOrganisationRelationship(testCase.relationship)
        val authoriser =
            newAuthoriser(
                multiOrganisation = testCase.multiOrganisation,
                selfProvisioning = testCase.selfProvisioning,
            )

        // When
        val supplier = {
            authoriser.checkObjectPermission(testCase.permission, Organisation::class, organisationId)
        }

        // Then
        if (testCase.allowed) {
            asserter.assertThat(supplier) { assertThat(it).isEqualTo(Unit) }
        } else {
            asserter.assertFailedWith(supplier) { failure ->
                assertThat(failure).isInstanceOf(SecurityException::class.java)
            }
        }

        VertxContextSupport.subscribeAndAwait { asserter.asUni() }
    }

    private fun newAuthoriser(
        identity: SecurityIdentity = currentIdentityAssociation.identity,
        multiOrganisation: Boolean = false,
        selfProvisioning: Boolean = false,
    ): PlatformAuthoriser {
        every { configurationService.isMultiOrganisation } returns multiOrganisation
        every { configurationService.isMultiOrganisationSelfProvisioning } returns selfProvisioning
        return PlatformAuthoriser(
            configurationService,
            identity,
            tenantResolver,
            organisationRepository,
            authenticationProfileRepository,
            userProfileRepository,
        )
    }

    private fun givenTenant(tenant: String) {
        every { tenantResolver.resolveTenantId() } returns tenant
    }

    private fun givenOrganisationRelationship(
        relationship: Relationship,
        objectId: UUID = organisationId,
        identityId: UUID = callerId,
    ) {
        every { organisationRepository.evaluateRelationship(objectId, identityId, defaultOrganisationUuid) } returns
            Uni.createFrom().item(relationship)
    }

    private fun givenAuthenticationProfileRelationship(
        relationship: Relationship,
        objectId: UUID? = targetId,
        identityId: UUID = callerId,
    ) {
        every {
            authenticationProfileRepository.evaluateRelationship(
                objectId,
                identityId,
                defaultOrganisationUuid,
            )
        } returns Uni.createFrom().item(relationship)
    }

    private fun givenUserProfileRelationship(
        relationship: Relationship,
        objectId: UUID? = targetId,
        identityId: UUID = callerId,
    ) {
        every { userProfileRepository.evaluateRelationship(objectId, identityId, null) } returns
            Uni.createFrom().item(relationship)
    }

    private fun checkPermissions(
        authoriser: PlatformAuthoriser,
        clazz: KClass<out PermissibleEntity>,
        id: UUID?,
        permissions: Collection<Permission>,
    ): Uni<Unit> =
        permissions.fold(Uni.createFrom().item(Unit)) { previous, permission ->
            previous.onItem().transformToUni {
                authoriser.checkObjectPermission(permission, clazz, id)
            }
        }

    private fun assertPermissionsDenied(
        asserter: UniAsserter,
        authoriser: PlatformAuthoriser,
        clazz: KClass<out PermissibleEntity>,
        id: UUID?,
        permissions: Collection<Permission>,
        expectedFailure: Class<out Throwable> = SecurityException::class.java,
    ) {
        permissions.forEach { permission ->
            asserter.assertFailedWith({ authoriser.checkObjectPermission(permission, clazz, id) }) { failure ->
                assertThat(failure).isInstanceOf(expectedFailure)
            }
        }
    }

    data class GetRolesCase(val description: String, val heldRoles: List<Role>, val expectedRoles: Set<Role>) {
        override fun toString(): String = description
    }

    data class ConditionalGrantCase(
        val description: String,
        val relationship: Relationship,
        val permission: Permission,
        val multiOrganisation: Boolean,
        val selfProvisioning: Boolean,
        val allowed: Boolean,
    ) {
        override fun toString(): String = description
    }

    companion object {
        @JvmStatic
        private fun notCreatedOrInitialisedStates(): Stream<OrganisationState> =
            Stream.of(OrganisationState.NOT_CREATED, OrganisationState.NOT_INITIALISED)

        @JvmStatic
        private fun disabledOrErrorStates(): Stream<OrganisationState> =
            Stream.of(OrganisationState.DISABLED, OrganisationState.ERROR)

        @JvmStatic
        private fun getRolesCases(): Stream<GetRolesCase> =
            Stream.of(
                GetRolesCase(
                    description = "no-role member sentinel",
                    heldRoles = listOf(Role.ORG_ORGANISATION_MEMBER),
                    expectedRoles = setOf(Role.ORG_ORGANISATION_MEMBER),
                ),
                GetRolesCase(
                    description = "organisation owner expands to user admin",
                    heldRoles = listOf(Role.ORG_ORGANISATION_OWNER),
                    expectedRoles = setOf(
                        Role.ORG_ORGANISATION_MEMBER,
                        Role.ORG_ORGANISATION_OWNER,
                        Role.ORG_USER_ADMIN,
                    ),
                ),
                GetRolesCase(
                    description = "organisation user admin",
                    heldRoles = listOf(Role.ORG_USER_ADMIN),
                    expectedRoles = setOf(Role.ORG_ORGANISATION_MEMBER, Role.ORG_USER_ADMIN),
                ),
                GetRolesCase(
                    description = "platform roles present in the default organisation",
                    heldRoles = listOf(
                        Role.PFM_ORGANISATION_PROVISIONING,
                        Role.PFM_AUTHENTICATION_PROFILE_ADMIN,
                    ),
                    expectedRoles = setOf(
                        Role.ORG_ORGANISATION_MEMBER,
                        Role.PFM_ORGANISATION_PROVISIONING,
                        Role.PFM_AUTHENTICATION_PROFILE_ADMIN,
                    ),
                ),
            )

        @JvmStatic
        private fun conditionalGrantCases(): Stream<ConditionalGrantCase> =
            Stream.of(
                conditionalCase(Relationship.NONE, Permission.CREATE, false, false, false),
                conditionalCase(Relationship.NONE, Permission.CREATE, false, true, false),
                conditionalCase(Relationship.NONE, Permission.CREATE, true, false, false),
                conditionalCase(Relationship.NONE, Permission.CREATE, true, true, true),
                conditionalCase(Relationship.OWNER, Permission.DELETE, false, false, false),
                conditionalCase(Relationship.OWNER, Permission.DELETE, false, true, false),
                conditionalCase(Relationship.OWNER, Permission.DELETE, true, false, false),
                conditionalCase(Relationship.OWNER, Permission.DELETE, true, true, true),
            )

        private fun conditionalCase(
            relationship: Relationship,
            permission: Permission,
            multiOrganisation: Boolean,
            selfProvisioning: Boolean,
            allowed: Boolean,
        ): ConditionalGrantCase =
            ConditionalGrantCase(
                description = "$relationship/$permission/multi=$multiOrganisation/self=$selfProvisioning",
                relationship = relationship,
                permission = permission,
                multiOrganisation = multiOrganisation,
                selfProvisioning = selfProvisioning,
                allowed = allowed,
            )
    }
}
