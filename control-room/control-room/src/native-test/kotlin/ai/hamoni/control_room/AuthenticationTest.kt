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

import io.quarkus.test.junit.QuarkusIntegrationTest
import io.restassured.RestAssured.given
import jakarta.ws.rs.core.HttpHeaders
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.anyOf
import org.hamcrest.Matchers.greaterThan
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.`is`
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import jakarta.ws.rs.core.Response.Status as HttpStatus

/**
 * End-to-end authentication flows against a packaged application.
 *
 * The tests use real HTTP and the configured identity provider. The provider must be a Keycloak-compatible login form,
 * and the credential must exist in that provider. The known credentials and the startup configuration are declared on
 * [ControlRoomIntegrationTest].
 */
@QuarkusIntegrationTest
class LoginTest : ControlRoomIntegrationTest() {

    @Test
    @DisplayName("auth/success - ensure a user can authenticate against the default organisation")
    fun authenticateAgainstDefaultOrganisation() {
        // stage 1 - get the identity providers for the default organisation
        val providerId: String = identityProviders(defaultOrganisationId)
                .body("size()", greaterThan(0))
                .extract().path("[0].id")

        // stage 2 - start login
       val loginUrl =  startLogin(providerId)
            .statusCode(
                anyOf(`is`(HttpStatus.FOUND.statusCode), `is`(HttpStatus.SEE_OTHER.statusCode))
            )
            .header(HttpHeaders.LOCATION, notNullValue())
           .extract()
           .header(HttpHeaders.LOCATION);

        // stage 3 - authenticate user
        val token = authenticateUser(CRED_ORGANISATION_OWNER, loginUrl)

        // stage 4 - use the token
        val profile = given().cookie(token.name, token.value).get("${AUTH_PATH}profile")

        // Then the authenticated profile is returned
        assertThat(profile.statusCode).isEqualTo(HttpStatus.OK.statusCode)
        assertThat(profile.jsonPath().getString("id")).isNotBlank()
        assertThat(profile.jsonPath().getString("issuer")).isNotBlank()
    }

    /**
     * An external API client authenticates the same way, but uses the value issued for the callback as a bearer token
     * rather than as a cookie.
     *
     * This is expected to fail until the callback issues a value that can be used as a bearer token; the application
     * changes for that are still in progress.
     */
    @Test
    @DisplayName("auth/success - ensure an API client can authenticate with a bearer token")
    fun authenticateApiClient() {
        // stage 1 - get the identity providers for the default organisation
        // Given the default organisation
        // When the identity providers are requested
        val providers =
            identityProviders(defaultOrganisationId)
                .extract().jsonPath().getList<Map<String, Any>>("$")

        // Then the default organisation exposes at least one identity provider
        assertThat(providers).isNotEmpty
        val providerId = providers.first()["id"] as String

        // stage 2 - start login
        // Given the identity provider and no return URL
        // When the login is started
        val authorizationUrl = startLogin(providerId).extract().header(HttpHeaders.LOCATION)

        // Then the identity provider redirect is returned
        assertThat(authorizationUrl).isNotBlank()

        // stage 3 - authenticate user
        // Given a known organisation owner credential
        // When the credential is submitted and the callback is invoked
        val token = authenticateUser(CRED_ORGANISATION_OWNER)

        // Then the callback issued a token
        assertThat(token.value).isNotBlank()

        // stage 4 - call the API as an external client
        // When the profile is requested with the token as a bearer token
        val profile = given().auth().oauth2(token.value).get("${AUTH_PATH}profile")

        // Then the authenticated profile is returned
        assertThat(profile.statusCode).isEqualTo(HttpStatus.OK.statusCode)
        assertThat(profile.jsonPath().getString("id")).isNotBlank()
    }
}
