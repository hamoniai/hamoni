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

import ai.hamoni.common.core.APPLICATION_JSON_UTF8
import ai.hamoni.control_room.LANDING_PATH
import ai.hamoni.control_room.SecurityHelpers
import ai.hamoni.control_room.data.AuthenticationProfile
import ai.hamoni.control_room.data.AuthenticationProfileOrganisation
import ai.hamoni.control_room.data.OrganisationIdentityProviderHeaderWithDisplayPreference
import ai.hamoni.control_room.service.AuthenticationProfileService
import ai.hamoni.control_room.service.AuthenticationProfileServiceHydration
import ai.hamoni.control_room.service.AuthenticationService
import io.quarkus.oidc.IdToken
import io.quarkus.security.Authenticated
import io.quarkus.security.identity.SecurityIdentity
import io.smallrye.mutiny.Uni
import jakarta.annotation.security.PermitAll
import jakarta.inject.Inject
import jakarta.validation.constraints.Pattern
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.HttpHeaders
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.openapi.annotations.extensions.Extension
import org.jboss.resteasy.reactive.RestQuery
import org.jboss.resteasy.reactive.RestResponse

/**
 * Authentication resources/services
 */
@Authenticated
@Extension(name = "x-smallrye-profile-pfm", value = "")
@Path("/auth")
class AuthenticationResource @Inject constructor(
    private val authenticationService: AuthenticationService,
    private val authenticationProfileService: AuthenticationProfileService,
    private val securityHelpers: SecurityHelpers,

    @IdToken
    private val idToken: JsonWebToken,
    private val identity: SecurityIdentity,
) {
    /**
     * Get the identity provider information for an organisation. This is used to support the login page. This service
     * ignores any organisation header. Since this service is unauthenticated, and potentially cross-organisation, and
     * therefore will likely need to establish a new session, we will call into the authentication service, instead of
     * the organisation service.
     *
     * If the organisation id header is not supplied or the organisation does not exist, then it will route to the
     * default organisation.
     *
     * This API is not rate limited here, it is up to the deployment to handle any rate limiting. Similarly, we have
     * chosen not to introduce any delay to avoid ornumeration by time. Ths cache should obscure this, and it would
     * be part of the deployment options.
     *
     */
    @PermitAll
    @GET
    @Path("/identityProviders")
    @Produces(APPLICATION_JSON_UTF8)
    fun identityProviders(): Uni<RestResponse<List<OrganisationIdentityProviderHeaderWithDisplayPreference>>> =
        securityHelpers.listIdentityProviders()
            .onItem().transform { data ->
                RestResponse.ok(data)
            }

    /**
     * Start the OIDC authorization code flow, or continue to the next login stage
     * when the person is already authenticated.
     *
     * The frontend must navigate the whole browser to this endpoint rather than
     * calling it with a JavaScript request. The optional provider is consumed by
     * the tenant resolver before authentication; the next path is the frontend
     * route shown once the code exchange has completed.
     *
     * The optional `returnUrl` must be a local path; anything else is rejected.
     *
     * The actual login method does not matter, when the frontend tries to access the organisation
     * there is a check to determine if that login method is valid for the organisation, and if the
     * resulting authentication profile has a valid user profile in the organisation.
     */
    @GET
    @Path("/login")
    fun login(
        @RestQuery
        @Pattern(regexp = "^/(?!/).*$", message = "must be a local path")
        returnUrl: String?,
    ): Uni<RestResponse<Void>> = Uni.createFrom().item {
        // Create if not exists...
        // Probably a security utils helper....
        // Get the profile, but before updating, check that the issuer is the same. If not, then fail.
        // Proactively start the transaction because we don't want a race condition where we do a check, then insert
        // but someone else does. Wonder if there is a low level "select or create"?

        // TODO: need to check the authentication profile here and make sure it has not been disabled.
        // If one does not exist, then it needs creating.
        // Even if it does exist, we need to call out to the IDP service and get the name, email etc.
        val a = identity
        val b = idToken
        // io.quarkus.oidc.UserInfo has standard claim names.
        // Approach: augment the identity with the identifier as a hash attribute.
        // then do a lookup in the system context here, but id, issuer and subject. This checks for an existing
        // key exactly. If nothing insert a new one, if there is a hash collision, then the primary key condition
        // will fail, preventing an override. From then on, only use access through the standard key lookup
        // API, which just checks the security identity. This closes off access to the idToken nicely.
        //
        // Also need to update the login methods because we need to define order/highlighting based on a flag.
        // I.e. in single organisation, the default methods should have highlighting, in multi-
        //
        // Sick with UUID keys, but potentially for processInstance tables which might be big, use an integer
        // PK because this will need slicing, step data will be larger.
        RestResponse.ResponseBuilder.create<Void>(RestResponse.Status.SEE_OTHER)
            .header(HttpHeaders.LOCATION, returnUrl ?: LANDING_PATH)
            .build()
    }

    /**
     * Logout locally, clearing the Quarkus session cookie.
     */
    @GET
    @Path("/logout")
    @Produces(APPLICATION_JSON_UTF8)
    fun logout(): Uni<RestResponse<Boolean>> = authenticationService.logout()
        .onItem().transform { _ ->
            RestResponse.ok(true)
        }

    /**
     * Get the current authentication profile
     */
    @GET
    @Path("/profile")
    @Produces(APPLICATION_JSON_UTF8)
    fun profile(
        @RestQuery hydrate: List<AuthenticationProfileServiceHydration>,
    ): Uni<RestResponse<AuthenticationProfile>> = authenticationProfileService.profile(hydrate)
        .onItem().transform { data ->
            RestResponse.ok(data)
        }

    /**
     * Get the current authentication profile
     */
    @GET
    @Path("/profile/organisations")
    @Produces(APPLICATION_JSON_UTF8)
    fun profileOrganisations(): Uni<RestResponse<List<AuthenticationProfileOrganisation>>> =
        authenticationProfileService.profile(listOf(AuthenticationProfileServiceHydration.ORGANISATIONS))
            .onItem().transform { data ->
                RestResponse.ok(data.organisations)
            }
}
