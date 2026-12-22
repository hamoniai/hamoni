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
package ai.hamoni.control_room.resource

import ai.hamoni.control_room.API_PATH
import ai.hamoni.control_room.ControlRoomTest
import ai.hamoni.control_room.LANDING_PATH
import ai.hamoni.control_room.LOGIN_PATH
import ai.hamoni.control_room.OidcTenantConfigResolver
import ai.hamoni.control_room.SecurityHelpers
import ai.hamoni.control_room.TestSecurityRoles
import ai.hamoni.control_room.data.AuthenticationProfile
import ai.hamoni.control_room.data.AuthenticationProfileHydration
import ai.hamoni.control_room.data.AuthenticationProfileOrganisation
import ai.hamoni.control_room.data.OrganisationIdentityProvider
import ai.hamoni.control_room.data.OrganisationIdentityProviderHeaderWithDisplayPreference
import ai.hamoni.control_room.service.AuthenticationProfileService
import ai.hamoni.control_room.service.AuthenticationService
import io.mockk.every
import io.mockk.verify
import io.quarkiverse.test.junit.mockk.InjectMock
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.security.TestSecurity
import io.restassured.RestAssured.given
import io.smallrye.mutiny.Uni
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Behaviour of the authentication entry points.
 */
@QuarkusTest
class AuthResourcesTest : ControlRoomTest() {
    @InjectMock
    lateinit var authenticationService: AuthenticationService

    @InjectMock
    lateinit var authenticationProfileService: AuthenticationProfileService

    @InjectMock
    lateinit var securityHelpers: SecurityHelpers

    private val organisationId = UUID.fromString("11111111-1111-1111-1111-111111111111")
    private val providerId = UUID.fromString("22222222-2222-2222-2222-222222222222")

    @Test
    @TestSecurity
    @TestSecurityRoles
    fun `a login without a return url redirects to the landing path`() {
        // Given
        givenKnownProvider()

        // When
        val response =
            given()
                .redirects().follow(false)
                .queryParam(OidcTenantConfigResolver.PROVIDER_QUERY_PARAMETER, providerId)
                .`when`().get(LOGIN_PATH)

        // Then
        response.then()
            .statusCode(303)
            .header("Location", equalTo(LANDING_PATH))
    }

    @Test
    @TestSecurity
    @TestSecurityRoles
    fun disabledProfileLoginRejected() {
        // Given
        givenKnownProvider(profile().apply { enabled = false })
        every { authenticationService.logout() } returns Uni.createFrom().voidItem()

        // When
        val response =
            given()
                .redirects().follow(false)
                .queryParam(OidcTenantConfigResolver.PROVIDER_QUERY_PARAMETER, providerId)
                .`when`().get(LOGIN_PATH)

        // Then
        response.then().statusCode(403)
        verify(exactly = 1) { authenticationService.logout() }
    }

    @Test
    @TestSecurity
    @TestSecurityRoles
    fun `a local return url redirects to that path`() {
        // Given
        givenKnownProvider()
        val returnUrl = "/inbox"

        // When
        val response =
            given()
                .redirects().follow(false)
                .queryParam(OidcTenantConfigResolver.PROVIDER_QUERY_PARAMETER, providerId)
                .queryParam("returnUrl", returnUrl)
                .`when`().get(LOGIN_PATH)

        // Then
        response.then()
            .statusCode(303)
            .header("Location", equalTo(returnUrl))
    }

    @Test
    @TestSecurity
    @TestSecurityRoles
    fun `a non-local return url is rejected`() {
        // Given
        givenKnownProvider()

        // When
        val response =
            given()
                .redirects().follow(false)
                .queryParam(OidcTenantConfigResolver.PROVIDER_QUERY_PARAMETER, providerId)
                .queryParam("returnUrl", "https://example.com")
                .`when`().get(LOGIN_PATH)

        // Then
        response.then().statusCode(400)
    }

    @Test
    @TestSecurity
    @TestSecurityRoles
    fun `a protocol-relative return url is rejected`() {
        // Given
        givenKnownProvider()

        // When
        val response =
            given()
                .redirects().follow(false)
                .queryParam(OidcTenantConfigResolver.PROVIDER_QUERY_PARAMETER, providerId)
                .queryParam("returnUrl", "//example.com")
                .`when`().get(LOGIN_PATH)

        // Then
        response.then().statusCode(400)
    }

    @Test
    fun `a protected authentication call without a session returns 401`() {
        // When
        val response =
            given()
                .redirects().follow(false)
                .`when`().get("${API_PATH}auth/profile")

        // Then
        response.then().statusCode(401)
    }

    @Test
    fun `identity providers without an organisation use the default organisation`() {
        // Given
        // Providers served through the default organisation are marked as default so that the response does not
        // reveal whether the requested organisation was the default organisation.
        val provider = providerHeader(default = true, highlighted = false)
        every { securityHelpers.listIdentityProviders() } returns
            Uni.createFrom().item(listOf(provider))

        // When
        val response =
            given()
                .`when`().get("${API_PATH}auth/identityProviders")

        // Then
        response.then()
            .statusCode(200)
            .body("[0].name", equalTo("Example provider"))
            .body("[0].default", equalTo(true))
    }

    @Test
    fun `identity providers with an organisation use that organisation`() {
        // Given
        val provider = providerHeader(default = false, highlighted = false)
        every { securityHelpers.listIdentityProviders() } returns
            Uni.createFrom().item(listOf(provider))

        // When
        val response =
            given()
                .queryParam("organisationId", organisationId.toString())
                .`when`().get("${API_PATH}auth/identityProviders")

        // Then
        response.then()
            .statusCode(200)
            .body("[0].name", equalTo("Example provider"))
            .body("[0].default", equalTo(false))
        verify(exactly = 1) { securityHelpers.listIdentityProviders() }
    }

    @Test
    @TestSecurity
    @TestSecurityRoles
    fun `the current profile is returned`() {
        // Given
        every { authenticationProfileService.get(emptySet()) } returns
            Uni.createFrom().item(profile())

        // When
        val response =
            given()
                .`when`().get("${API_PATH}auth/profile")

        // Then
        response.then()
            .statusCode(200)
            .body("name", equalTo("Jane Doe"))
    }

    @Test
    @TestSecurity
    @TestSecurityRoles
    fun `the current profile organisations are returned`() {
        // Given
        val profile =
            profile().apply {
                organisations =
                    listOf(
                        AuthenticationProfileOrganisation(
                            id = organisationId,
                            name = "Example Organisation"
                        )
                    )
            }
        every {
            authenticationProfileService.get(
                setOf(AuthenticationProfileHydration.ORGANISATIONS)
            )
        } returns Uni.createFrom().item(profile)

        // When
        val response =
            given()
                .`when`().get("${API_PATH}auth/profile/organisations")

        // Then
        response.then()
            .statusCode(200)
            .body("[0].id", equalTo(organisationId.toString()))
    }

    @Test
    @TestSecurity
    @TestSecurityRoles
    fun `logout clears the local session`() {
        // Given
        every { authenticationService.logout() } returns Uni.createFrom().voidItem()

        // When
        val response =
            given()
                .`when`().get("${API_PATH}auth/logout")

        // Then
        response.then()
            .statusCode(200)
            .body(equalTo("true"))
    }

    private fun givenKnownProvider(profile: AuthenticationProfile = profile()) {
        every { securityHelpers.getIdentityProviderById(providerId) } returns
            Uni.createFrom().item(identityProvider())
        every { securityHelpers.getAndSyncAuthenticationProfile() } returns
            Uni.createFrom().item(profile)
    }

    private fun identityProvider(): OrganisationIdentityProvider =
        OrganisationIdentityProvider(
            name = "Example provider",
            url = "https://issuer.example.com",
            clientId = "client-id",
            clientSecret = "secret-ref",
            enabled = true,
            order = 0,
        ).apply { id = providerId }

    private fun providerHeader(
        default: Boolean,
        highlighted: Boolean,
    ): OrganisationIdentityProviderHeaderWithDisplayPreference =
        OrganisationIdentityProviderHeaderWithDisplayPreference(
            id = providerId,
            name = "Example provider",
            default = default,
            highlighted = highlighted,
        )

    private fun profile(): AuthenticationProfile =
        AuthenticationProfile(
            familyName = "Doe",
            givenName = "Jane",
            name = "Jane Doe",
            email = "jane@example.com",
            issuer = "https://issuer.example.com",
            issuerSubject = "subject",
            enabled = true
        ).apply { id = UUID.fromString("33333333-3333-3333-3333-333333333333") }
}
