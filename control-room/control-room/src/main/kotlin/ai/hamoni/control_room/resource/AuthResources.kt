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
import ai.hamoni.control_room.PlatformAuthoriser
import ai.hamoni.control_room.Role
import ai.hamoni.control_room.SecurityHelpers
import ai.hamoni.control_room.data.AuthenticationProfile
import ai.hamoni.control_room.data.AuthenticationProfileHydration
import ai.hamoni.control_room.data.AuthenticationProfileOrganisation
import ai.hamoni.control_room.data.OrganisationIdentityProviderHeaderWithDisplayPreference
import ai.hamoni.control_room.service.AuthenticationProfileService
import ai.hamoni.control_room.service.AuthenticationService
import io.quarkus.security.Authenticated
import io.smallrye.mutiny.Uni
import jakarta.annotation.security.PermitAll
import jakarta.inject.Inject
import jakarta.validation.constraints.Pattern
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.HttpHeaders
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
    private val platformAuthoriser: PlatformAuthoriser,
    private val securityHelpers: SecurityHelpers,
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
     *
     * The SecurityIdentity augmentor will add the ID we rely on.
     */
    @GET
    @Path("/login")
    fun login(
        @RestQuery
        @Pattern(regexp = "^/(?!/).*$", message = "must be a local path")
        returnUrl: String?,
    ): Uni<RestResponse<Void>> =
        securityHelpers.getAndSyncAuthenticationProfile()
            .onItem().transformToUni { profile ->
                if (profile.enabled) {
                    Uni.createFrom().item(
                        RestResponse.ResponseBuilder.create<Void>(RestResponse.Status.SEE_OTHER)
                            .header(HttpHeaders.LOCATION, returnUrl ?: LANDING_PATH)
                            .build()
                    )
                } else {
                    authenticationService.logout()
                        .onItem().transform {
                            RestResponse.ResponseBuilder.create<Void>(RestResponse.Status.FORBIDDEN)
                                .build()
                        }
                }
            }

    /**
     * Logout locally, clearing the Quarkus session cookie.
     */
    @GET
    @Path("/logout")
    @Produces(APPLICATION_JSON_UTF8)
    fun logout(): Uni<RestResponse<Boolean>> =
        authenticationService.logout()
            .onItem().transform { _ ->
                RestResponse.ok(true)
            }

    /**
     * Get the current authentication profile
     */
    @GET
    @Path("/profile")
    @Produces(APPLICATION_JSON_UTF8)
    fun profile(@RestQuery hydrate: Set<AuthenticationProfileHydration>): Uni<RestResponse<AuthenticationProfile>> =
        authenticationProfileService.get(hydrate)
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
        authenticationProfileService.get(setOf(AuthenticationProfileHydration.ORGANISATIONS))
            .onItem().transform { data ->
                RestResponse.ok(data.organisations)
            }

    /**
     * Get the roles held in the organisation. This requires an organisation header and is a type C interface,
     * i.e. to support the frontend working only. it shows which roles are held by the user in the specified
     * organisation, but does not state which object(s) the roles are held on. We could not use the
     * /organisation/roles endpoint for two reasons, a) this contains more than just organisation roles (platform,
     * teams etc), and b) that is already taken by the organisation roles admin.
     *
     * If the user has no access to the organistaion (or the organisation does not exist), it will return a 403.
     */
    @Extension(name = "x-smallrye-profile-ui", value = "")
    @GET
    @Path("/roles")
    @Produces(APPLICATION_JSON_UTF8)
    fun roles(): Uni<RestResponse<Set<Role>>> =
        platformAuthoriser.getRoles()
            .onItem().transform { data ->
                RestResponse.ok(data)
            }
}
