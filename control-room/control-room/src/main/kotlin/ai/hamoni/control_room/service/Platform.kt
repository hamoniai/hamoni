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

import ai.hamoni.common.core.exception.EntityNotFoundException
import ai.hamoni.common.core.exception.SecurityException
import ai.hamoni.common.core.exception.ServiceException
import ai.hamoni.common.platform.MultiOrganisationConfig
import ai.hamoni.common.platform.PlatformConfig
import ai.hamoni.control_room.PlatformAuthoriser
import ai.hamoni.control_room.ROLE_PROVISIONING
import ai.hamoni.control_room.ID_ATTRIBUTE_ID
import ai.hamoni.control_room.checkObjectCreate
import ai.hamoni.control_room.checkObjectRead
import ai.hamoni.control_room.checkObjectReadLimited
import ai.hamoni.control_room.checkObjectUpdateLimited
import ai.hamoni.control_room.data.AuthenticationProfile
import ai.hamoni.control_room.data.IdentityProviderIndex
import ai.hamoni.control_room.repository.AuthenticationProfileRepository
import ai.hamoni.control_room.repository.IdentityProviderIndexRepository
import io.quarkus.hibernate.reactive.panache.kotlin.Panache
import io.quarkus.oidc.OidcSession
import io.quarkus.runtime.annotations.RegisterForReflection
import io.quarkus.security.Authenticated
import io.quarkus.security.identity.SecurityIdentity
import io.smallrye.mutiny.Uni
import jakarta.enterprise.context.ApplicationScoped
import jakarta.inject.Inject
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.hibernate.jpa.HibernateHints
import java.util.*

/*
 * All frontend platform services go in here. Services that are common to the frontend and backend should go into one
 * of the common projects.
 *
 * In all services, the authorisation should be checked before making data calls/accessing cache objects. The
 * authorisation itself uses a cache because it is accessed very frequently.
 */

/**
 * Service for authentication activities
 */
@ApplicationScoped
@Authenticated
@RegisterForReflection
class AuthenticationService @Inject constructor(private val oidcSession: OidcSession) {
    /**
     * Logout the current authentication profile locally.
     *
     * This clears the Quarkus session cookie only; it deliberately leaves the
     * provider's own session intact (for example, the person remains signed in to
     * Keycloak). Provider-initiated logout is a separate decision.
     */
    fun logout(): Uni<Void> = oidcSession.logout()
}

/**
 * Service for authentication profile services
 */
@ApplicationScoped
@Authenticated
@RegisterForReflection
class AuthenticationProfileService @Inject constructor(
    private val authenticationProfileRepository: AuthenticationProfileRepository,
    private val platformAuthoriser: PlatformAuthoriser,
    private val securityIdentity: SecurityIdentity,
) {
    /**
     * Create a new authentication profile.
     *
     * Cannot validate the issuer/subject here, do not want to bring the idToken into scope, and do not want to
     * cast the [SecurityIdentity]. This is a system only request so the caller is known (i.e. only the
     * [ai.hamoni.control_room.SecurityHelpers]). If null or broken, then the database will throw an error,
     * or the provisioning system APIs.
     *
     * Cannot assign the ID from the [SecurityIdentity] as the provisioning API identity might be different.
     *
     * Cannot check personal information as the invite system does not know it when being created.
     */
    fun create(authenticationProfile: AuthenticationProfile): Uni<AuthenticationProfile> =
        if (
            authenticationProfile.id == null ||
            authenticationProfile.issuer.isBlank() ||
            authenticationProfile.issuerSubject.isBlank()
        ) {
            Uni.createFrom().failure(
                ServiceException(::create, "Incomplete id information in authentication profile")
            )
        } else {
            Panache.withTransaction {
                platformAuthoriser.checkObjectCreate<AuthenticationProfile>(authenticationProfile.id)
                    .onItem().transformToUni {
                        authenticationProfileRepository.persistAndFlush(authenticationProfile)
                    }
                    .onItem().transformToUni { profile ->
                        Panache.getSession()
                            .onItem().transform { session ->
                                session.setReadOnly(profile, true)
                                profile
                            }
                    }
            }
        }

    /**
     * Get the current logged-in authentication profile.
     *
     * Does not require access to any organisation. Whole profile is safe to read by the user themselves.
     */
    fun get(hydrate: Set<AuthenticationProfileServiceHydration> = emptySet()): Uni<AuthenticationProfile> =
        platformAuthoriser.getAuthenticationProfileId()?.let { apId ->
            Panache.withSession {
                platformAuthoriser.checkObjectRead<AuthenticationProfile>(apId)
                    .onItem().transformToUni {
                        authenticationProfileRepository.find("id", apId)
                            .withHint(HibernateHints.HINT_READ_ONLY, true)
                            .firstResult()
                    }
                    .onItem().transformToUni { item ->
                        if (null == item) {
                            Uni.createFrom().item(item)
                        } else {
                            Uni.createFrom().failure(
                                EntityNotFoundException(::get, "authentication profile not found")
                            )
                        }
                    }
            }
        } ?: Uni.createFrom().failure(SecurityException(::get, "authentication profile id not found"))

    /**
     * Update the personal information of the current user. While we take an [AuthenticationProfile] for convenience,
     * and that is returned, only specific information is updated. You will see that we always set this object to
     * read only as we do not want unauthorised updates to teh state and other values.
     */
    fun updatePersonalInformation(profile: AuthenticationProfile): Uni<AuthenticationProfile> =
        platformAuthoriser.getAuthenticationProfileId()?.let { apId ->
            Panache.withTransaction {
                platformAuthoriser.checkObjectUpdateLimited<AuthenticationProfile>(apId)
                    .onItem().transform {
                        TODO()
                    }
            }
        } ?: Uni.createFrom().failure(SecurityException(::get, "authentication profile id not found"))
}

/**
 * hydration types for AuthenticationProfileService
 */
@Serializable
enum class AuthenticationProfileServiceHydration {
    @SerialName("organisations")
    ORGANISATIONS,
}

/**
 * Service for deployment configuration that is not scoped to an individual
 * organisation. This class should be mostly static, so it does not need mutiny wrappers.
 */
@ApplicationScoped
@RegisterForReflection
class ConfigurationService @Inject constructor(
    multiOrganisationConfig: MultiOrganisationConfig,
    platformConfig: PlatformConfig,
) {
    /**
     * The default organisation identifier
     */
    val defaultOrganisationId: UUID = platformConfig.defaultOrganisation().id()

    /**
     * If multi-organisation mode enabled.
     */
    val isMultiOrganisation: Boolean = multiOrganisationConfig.enabled()

}

/**
 * Access the identity provider repository. This requires a list of organisations to search in the scope of as
 * arguments. We do not reference the TenantResolver as this should really return the platform schema or null for this
 * service as it's a platform-scope, not organisation scope.
 *
 * Gets called during the login stage so needs to be unautehtnicated/unauthorised. Purely an index retrival.
 */
@ApplicationScoped
@RegisterForReflection
class IdentityProviderIndexService @Inject constructor(
    private val identityProviderIndexRepository: IdentityProviderIndexRepository,
) {
    /**
     * Get an index entry, within a specific scope.
     */
    fun get(providerIdentifier: UUID, organisationIdentifiers: Set<UUID>): Uni<IdentityProviderIndex> =
        Panache.withSession {
            identityProviderIndexRepository
                .find(
                    "#IdentityProviderIndex.findInScope",
                    mapOf(
                        "id" to providerIdentifier,
                        "scope" to organisationIdentifiers
                    )
                )
                .firstResult()
        }
}
