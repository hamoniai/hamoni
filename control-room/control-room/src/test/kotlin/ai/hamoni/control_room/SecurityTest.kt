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
import ai.hamoni.common.core.REQUEST_ORGANISATION_ID
import ai.hamoni.common.core.exception.EntityNotFoundException
import ai.hamoni.common.core.exception.InvalidParameterException
import ai.hamoni.common.core.exception.ServiceException
import ai.hamoni.common.platform.PlatformConfig
import ai.hamoni.control_room.data.IdentityProviderIndex
import ai.hamoni.control_room.data.OrganisationIdentityProvider
import ai.hamoni.control_room.data.OrganisationIdentityProviderHeaderWithDisplayPreference
import ai.hamoni.control_room.data.OrganisationSettingKey
import ai.hamoni.control_room.data.OrganisationState
import ai.hamoni.control_room.service.ConfigurationService
import ai.hamoni.control_room.service.IdentityProviderIndexService
import ai.hamoni.control_room.service.OrganisationService
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.quarkus.hibernate.orm.runtime.tenant.TenantResolver
import io.quarkus.oidc.OidcRequestContext
import io.quarkus.oidc.OidcTenantConfig
import io.quarkus.security.identity.CurrentIdentityAssociation
import io.quarkus.security.runtime.QuarkusSecurityIdentity
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.security.TestSecurity
import io.quarkus.test.vertx.RunOnVertxContext
import io.quarkus.test.vertx.UniAsserter
import io.quarkus.vertx.VertxContextSupport
import io.smallrye.mutiny.Uni
import io.vertx.core.http.HttpServerRequest
import io.vertx.ext.web.RoutingContext
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.util.UUID
import java.util.stream.Stream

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
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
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
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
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
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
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
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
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
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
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
class SecurityHelpersTest : ControlRoomTest() {

    private val defaultOrganisationId =
        UUID.fromString("11111111-1111-1111-1111-111111111111")
    private val otherOrganisationId =
        UUID.fromString("22222222-2222-2222-2222-222222222222")
    private val missingOrganisationId =
        UUID.fromString("55555555-5555-5555-5555-555555555555")

    private lateinit var configurationService: ConfigurationService
    private lateinit var currentIdentityAssociation: CurrentIdentityAssociation
    private lateinit var identityProviderIndexService: IdentityProviderIndexService
    private lateinit var organisationService: OrganisationService
    private lateinit var organisationTenantResolverProducer: OrganisationTenantResolverProducer
    private lateinit var tenantResolver: TenantResolver
    private lateinit var helpers: SecurityHelpers

    private val organisations = mutableMapOf<String, OrgConfig>()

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
