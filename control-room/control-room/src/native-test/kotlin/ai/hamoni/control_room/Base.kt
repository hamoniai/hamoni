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

import ai.hamoni.common.core.REQUEST_ORGANISATION_ID
import io.restassured.RestAssured
import io.restassured.RestAssured.given
import io.restassured.config.EncoderConfig
import io.restassured.config.LogConfig
import io.restassured.config.RedirectConfig
import io.restassured.filter.cookie.CookieFilter
import io.restassured.filter.log.LogDetail
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import jakarta.ws.rs.core.HttpHeaders
import org.assertj.core.api.Assertions.fail
import org.hamcrest.Matchers.aMapWithSize
import org.hamcrest.Matchers.anyOf
import org.hamcrest.Matchers.emptyOrNullString
import org.hamcrest.Matchers.greaterThan
import org.hamcrest.Matchers.`is`
import org.hamcrest.Matchers.matchesPattern
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.BeforeAll
import java.net.URI
import java.nio.charset.StandardCharsets
import jakarta.ws.rs.core.Response.Status as HttpStatus

/*
 * Test support classes
 */

/**
 * Base class for all native integration tests.
 *
 * The tests run against a packaged application, so they cannot use CDI, [io.quarkus.test.security.TestSecurity] or
 * mocks. The organisation list and the configuration properties are read once from ``TestResources``, which is only
 * present in a dev or test build. The first organisation in the list is the default organisation.
 */
@Suppress("AbstractClassCanBeConcreteClass")
abstract class ControlRoomIntegrationTest {
    companion object {
        /**
         * Known test credentials, as username to password.
         */
        val CRED_ORGANISATION_OWNER = "owner" to "owner1"

        /**
         * The form action on the identity provider's login page.
         */
        private val LOGIN_FORM_ACTION = Regex("""action="([^"]*login-actions/authenticate[^"]*)"""")

        /**
         * The cookie filter shared by every request in the test suite.
         */
        private val COOKIE_FILTER = CookieFilter()

        private lateinit var knownOrganisations: List<String>
        private lateinit var knownConfigurationProperties: Map<String, String?>

        /**
         * Read the organisations and configuration from the running application before any test runs.
         */
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            RestAssured.config = RestAssured.config()
                .encoderConfig(EncoderConfig.encoderConfig().defaultContentCharset(StandardCharsets.UTF_8))
                .logConfig(LogConfig.logConfig().enableLoggingOfRequestAndResponseIfValidationFails(LogDetail.ALL))
                .redirect(RedirectConfig.redirectConfig().followRedirects(false))
            RestAssured.filters(COOKIE_FILTER)

            knownOrganisations = given()
                .`when`().get("${API_PATH}test/organisations")
                .then().statusCode(HttpStatus.OK.statusCode)
                .body("size()", greaterThan(0))
                .extract().jsonPath().getList("$", String::class.java)

            knownConfigurationProperties = given()
                .`when`().get("${API_PATH}test/configurationProperties")
                .then().statusCode(HttpStatus.OK.statusCode)
                .body("$", aMapWithSize<String, Any?>(greaterThan(0)))
                .extract().jsonPath().getMap<String, Any?>("$")
                .mapValues { (_, value) -> value as? String }
        }
    }

    /**
     * The organisations known to the application, the default organisation first.
     */
    protected val organisations: List<String>
        get() = knownOrganisations

    /**
     * The default organisation.
     */
    protected val defaultOrganisationId: String
        get() = knownOrganisations.first()

    /**
     * The application configuration properties read at startup.
     */
    protected val configurationProperties: Map<String, String?>
        get() = knownConfigurationProperties

    /**
     * The identity providers of an organisation, or the default organisation when no identifier is supplied.
     */
    protected fun identityProviders(organisationId: String?): ValidatableResponse =
        given()
            .also { request ->
                if (organisationId != null) {
                    request.header(REQUEST_ORGANISATION_ID, organisationId)
                }
            }
            .`when`()
            .get("${AUTH_PATH}identityProviders")
            .then()
            .statusCode(HttpStatus.OK.statusCode)

    /**
     * Start the login without a return URL and return the response for the caller to extract the authorization URL.
     *
     * The provider defaults to the first provider of the default organisation.
     */
    protected fun startLogin(providerId: String? = null): ValidatableResponse =
        given()
            .`when`()
            .queryParam("provider", providerId ?: defaultProviderId())
            .get(LOGIN_PATH)
            .then()

    /**
     * Authenticate against Keycloak, invoke the application callback and return the session token.
     *
     * Keycloak is outside the application under test, so this is a self-contained login. The login is started here
     * when no authorization URL is supplied. The Keycloak URL itself is discovered at startup from
     * `quarkus.oidc.auth-server-url` (dev services changes the port on each start).
     *
     * The cookie filter keeps the application session for normal RestAssured use. The returned value is the session
     * token, for callers that need to send it as a bearer token.
     *
     * @param credentials the username to password pair
     * @param url the authorization URL when the login has already been started
     * @return the application session token
     */
    protected fun authenticateUser(credentials: Pair<String, String>, url: String? = null): String {
        // If we have a valid URL, then use that, if not, need to start the login process
        val loginUrl: String =
            url ?: startLogin()
                .statusCode(
                    anyOf(`is`(HttpStatus.FOUND.statusCode), `is`(HttpStatus.SEE_OTHER.statusCode))
                )
                .header(HttpHeaders.LOCATION, notNullValue())
                .extract()
                .header(HttpHeaders.LOCATION)

        val loginPage: String =
            given()
                .redirects().follow(true)
                .`when`().get(loginUrl)
                .then()
                .statusCode(HttpStatus.OK.statusCode)
                .contentType(ContentType.HTML)
                .body(matchesPattern("(?s).*${LOGIN_FORM_ACTION}.*"))
                .extract().asString()

        // The login page has already checked, just do the extract.
        val formAction =
            LOGIN_FORM_ACTION.find(loginPage)
                ?.groupValues
                ?.get(1)
                ?.replace("&amp;", "&")
                ?: fail("the identity provider login form action was not found")

        val callbackUrl: String =
            given()
                .header("Referer", loginUrl)
                .formParam("username", credentials.first)
                .formParam("password", credentials.second)
                .formParam("credentialId", "")
                .`when`()
                .post(URI(loginUrl).resolve(formAction).toString())
                .then()
                .statusCode(anyOf(`is`(HttpStatus.FOUND.statusCode), `is`(HttpStatus.SEE_OTHER.statusCode)))
                .header(HttpHeaders.LOCATION, notNullValue())
                .extract()
                .header(HttpHeaders.LOCATION)

        val loginRedirectUrl: String =
            given()
                .redirects().follow(false)
                .`when`()
                .get(callbackUrl)
                .then()
                .statusCode(anyOf(`is`(HttpStatus.FOUND.statusCode), `is`(HttpStatus.SEE_OTHER.statusCode)))
                .header(HttpHeaders.LOCATION, notNullValue())
                .extract()
                .header(HttpHeaders.LOCATION)

        // Follow the login redirect because it will create an authentication profile if one does not exist
        given()
            .redirects().follow(false)
            .`when`()
            .get(loginRedirectUrl)
            .then()
            .statusCode(anyOf(`is`(HttpStatus.FOUND.statusCode), `is`(HttpStatus.SEE_OTHER.statusCode)))
            .header(HttpHeaders.LOCATION, `is`(LANDING_PATH))

        return sessionToken()
    }

    /**
     * The application session token from the shared cookie filter.
     */
    private fun sessionToken(): String {
        val session = COOKIE_FILTER.getCookies().asList().firstOrNull { it.name.startsWith("q_session") }
        return session?.value ?: throw IllegalStateException("the application session cookie was not issued")
    }

    /**
     * The first identity provider of the default organisation.
     */
    private fun defaultProviderId(): String =
        identityProviders(defaultOrganisationId)
            .body("size()", greaterThan(0))
            .body("[0].id", not(emptyOrNullString()))
            .extract().path("[0].id")
}
