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
import io.restassured.http.Cookie
import io.restassured.http.Cookies
import io.restassured.response.Response
import io.restassured.response.ValidatableResponse
import io.restassured.specification.RequestSpecification
import jakarta.ws.rs.core.HttpHeaders
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.anyOf
import org.hamcrest.Matchers.`is`
import org.hamcrest.Matchers.matchesPattern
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
            RestAssured.filters(CookieFilter())

            knownOrganisations = given()
                .`when`().get("${API_PATH}test/organisations")
                .then().statusCode(HttpStatus.OK.statusCode)
                .extract().jsonPath().getList("$", String::class.java)
            assertThat(knownOrganisations).isNotEmpty

            knownConfigurationProperties = given()
                .`when`().get("${API_PATH}test/configurationProperties")
                .then().statusCode(HttpStatus.OK.statusCode)
                .extract().jsonPath().getMap<String, Any?>("$")
                .mapValues { (_, value) -> value as? String }
            assertThat(knownConfigurationProperties["quarkus.oidc.auth-server-url"]).isNotBlank
        }
    }

    /**
     * The cookies collected during the current authentication flow.
     */
    private var cookieJar = Cookies()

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
     * The Keycloak base URL read from the application configuration at startup.
     */
    protected val keycloakUrl: String
        get() = checkNotNull(knownConfigurationProperties["quarkus.oidc.auth-server-url"]) {
            "quarkus.oidc.auth-server-url is not configured"
        }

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
            .remember()
            .then()
            .statusCode(HttpStatus.OK.statusCode)

    /**
     * Start the login without a return URL and validate the identity provider redirect.
     *
     * The provider defaults to the first provider of the default organisation. The caller extracts the authorization
     * URL from the response.
     */
    protected fun startLogin(providerId: String? = null): ValidatableResponse =
        given()
            .`when`()
            .queryParam("provider", providerId ?: defaultProviderId())
            .get(LOGIN_PATH)
            .remember()
            .then()

    /**
     * Authenticate against Keycloak, invoke the application callback and return the application session cookie.
     *
     * Keycloak is outside the application under test, so this is a self-contained login. The login is started here;
     * callers do not pass the authorization URL around. The Keycloak URL itself is discovered at startup from
     * `quarkus.oidc.auth-server-url` (dev services changes the port on each start).
     *
     * If using RestAssured, then the cookie will already be in the cookie jar. If testing bearer auth, then
     * the bare token is returned.
     *
     * @param credentials the username to password pair
     * @return the application session cookie; its value is the token that may be used as a bearer token
     */
    protected fun authenticateUser(credentials: Pair<String, String>, url: String? = null): String {
        // If we have a valid URL, then use that, if not, need to start the login process
        val loginUrl = url ?: startLogin()
            .statusCode(
                anyOf(`is`(HttpStatus.FOUND.statusCode), `is`(HttpStatus.SEE_OTHER.statusCode))
            )
            .header(HttpHeaders.LOCATION, notNullValue())
            .extract()
            .header(HttpHeaders.LOCATION);

        val loginPage =
            given()
                .redirects().follow(true)
                .`when`().get(loginUrl)
                .remember()
                .then()
                .statusCode(HttpStatus.OK.statusCode)
                .contentType(ContentType.HTML)
                .body(matchesPattern("(?s).*${LOGIN_FORM_ACTION}.*"))
                .extract().asString()

        // The login page has already checked, just do the extract.
        val formAction = LOGIN_FORM_ACTION.find(loginPage)
            ?.groupValues
            ?.get(1)
            ?.replace("&amp;", "&") ?: error("unreachable")

        val response =
            request()
                .header("Referer", loginUrl)
                .formParam("username", credentials.first)
                .formParam("password", credentials.second)
                .formParam("credentialId", "")
                .`when`()
                .post(URI(loginUrl).resolve(formAction).toString())
                .remember()

        // FIXME from here
        assertThat(response.statusCode).isIn(HttpStatus.FOUND.statusCode, HttpStatus.SEE_OTHER.statusCode)

        val callbackUrl =
            checkNotNull(response.header("Location")) { "the authorization code redirect is missing" }
        val callback =
            request()
                .redirects().follow(false)
                .`when`().get(callbackUrl)
                .remember()
        assertThat(callback.statusCode).isIn(HttpStatus.FOUND.statusCode, HttpStatus.SEE_OTHER.statusCode)

        // Follow the login redirect because it will create an authentication profile if one does not exist
        val loginRedirect =
            request()
                .redirects().follow(false)
                .`when`().get(checkNotNull(callback.header("Location")) { "the login redirect is missing" })
                .remember()
        assertThat(loginRedirect.statusCode).isIn(
            HttpStatus.FOUND.statusCode,
            HttpStatus.SEE_OTHER.statusCode
        )
        assertThat(loginRedirect.header("Location")).isEqualTo(LANDING_PATH)

        return sessionCookie()
    }

    /**
     * A request specification carrying the cookies collected so far.
     */
    private fun request(): RequestSpecification = given().cookies(cookieJar)

    /**
     * Keep the cookies returned by the response for the next request.
     */
    private fun Response.remember(): Response {
        val merged = (cookieJar.asList() + detailedCookies.asList()).associateBy { it.name }
        cookieJar = Cookies(merged.values.toList())
        return this
    }

    /**
     * The application session cookie.
     */
    private fun sessionCookie(): Cookie =
        checkNotNull(cookieJar.asList().firstOrNull { it.name.startsWith("q_session") }) {
            "the application session cookie was not issued"
        }

    /**
     * The first identity provider of the default organisation.
     */
    private fun defaultProviderId(): String {
        val providers =
            identityProviders(defaultOrganisationId)
                .extract().jsonPath().getList<Map<String, Any>>("$")
        return checkNotNull(providers.firstOrNull()?.get("id") as? String) {
            "the default organisation has no identity providers"
        }
    }
}
