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
import ai.hamoni.common.core.util.cleanUrl
import ai.hamoni.common.platform.PlatformConfig
import ai.hamoni.control_room.data.OrganisationIdentityProvider
import ai.hamoni.control_room.data.OrganisationIdentityProviderHeaderWithDisplayPreference
import ai.hamoni.control_room.data.OrganisationSettingKey
import ai.hamoni.control_room.data.OrganisationState
import ai.hamoni.control_room.service.ConfigurationService
import ai.hamoni.control_room.service.IdentityProviderIndexService
import ai.hamoni.control_room.service.OrganisationService
import io.quarkus.arc.Arc
import io.quarkus.arc.Unremovable
import io.quarkus.hibernate.orm.PersistenceUnitExtension
import io.quarkus.hibernate.orm.runtime.tenant.TenantResolver
import io.quarkus.oidc.JavaScriptRequestChecker
import io.quarkus.oidc.OidcRequestContext
import io.quarkus.oidc.OidcTenantConfig
import io.quarkus.oidc.TenantConfigResolver
import io.quarkus.security.identity.AuthenticationRequestContext
import io.quarkus.security.identity.CurrentIdentityAssociation
import io.quarkus.security.identity.SecurityIdentity
import io.quarkus.security.identity.SecurityIdentityAugmentor
import io.quarkus.security.runtime.QuarkusSecurityIdentity
import io.quarkus.vertx.http.runtime.security.ChallengeData
import io.smallrye.config.SmallRyeConfig
import io.smallrye.mutiny.Uni
import io.vertx.ext.web.RoutingContext
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.context.RequestScoped
import jakarta.enterprise.inject.Produces
import jakarta.inject.Inject
import org.eclipse.microprofile.config.ConfigProvider
import org.hibernate.boot.model.naming.Identifier
import org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl
import org.hibernate.engine.jdbc.env.spi.JdbcEnvironment
import java.util.*
import java.util.function.Supplier
import ai.hamoni.quarkus.ext.quarkus.multi_tenant.Config as MultiTenantConfig

/*
 * Security related components/configuration.
 * If there are overrides for these classes, check the `ModeOverrides.kt`.
 */

/**
 * A bean to centralise all authorisation checks All checks are reactive since there might be database or cache
 * access.
 *
 * This can be application scoped because all the methods are runtime evaluated in the erquest scope.
 *
 * A session is always required to be active for this.
 *
 * New approach. There should be one method: fun getEffectivePermissions(KClass<ObjectType>, id: UUID, allowSystem: Boolean = false)
 *
 * This should return the effective permissions for the user on the object. CREATE, READ, UPDATE, DELETE.
 * - how to define create on objects that do not exist? is this needed.
 *
 * This will be done in an SQL query, we only have a few object types: Organisation, Project, Process, ProcessInstance
 * Organisation permissions are on the organisation, either the owner or a member of a delegate team.
 * Project permissions are on the project, but overridable from the organisation, i.e. 'projectEditors'.
 * Process permission are on the process, and overridable from the project, i.e. 'processEditors', maybe overridable from the organisation
 * ProcessInstance permissions are on the process (owner, delegate etc), maybe overridable from the project/organisation,
 *   but also dynamic - who is working on the case. There's a level of settings here, the security settings might allow someone
 *   working on the process instance to see the process instance in certain cases, i.e. working on the process. It might not,
 *   i.e. even though I am working the case, I may not be able to see the whole process overview and history. That is
 *   a decision and structure that needs further thought.
 *
 * Sub objects follow the main object, i.e. if read on an organisation, then read on the organisation settings.
 *
 * We need to resolve teams, though, this needs a short circuit, i.e. if the person already has edit through being an
 * owner/manager, then there is no need to evaluate teams. This might not be possible in SQL, and might need a program
 * level logic to evaluate. Either way, the result is cachable.
 *
 * Need to enable the cache so that the responses are cached, because they are heavy. These need to be invalidated when
 * the object is changed, because we won't know if the underluing object team assignments/owners have changed.
 */
@ApplicationScoped
class PlatformAuthoriser
@Inject
constructor(
    @param:PersistenceUnitExtension
    private val tenantResolver: TenantResolver,
) {
    /**
     * Check the caller has a specified role.
     */
    fun checkRoles(vararg roles: String): Uni<Unit> {
        // this is for the future and will replace all the methods below, although we might have some shortcuts.
        TODO()
    }

    /**
     * Check the caller has a specified role, or is a system account.
     */
    fun checkSystemOrRoles(vararg roles: String): Uni<Unit> {
        // this is for the future and will replace all the methods below, although we might have some shortcuts.
        TODO()
    }

    /**
     * Check an authenticated identity has access to an organisation. This is the standard platform wide check
     * that must be invoked before accessing an organisation.
     *
     * @return An empty Uni on success, or a failed Uni on error
     */
    fun checkOrganisationAccess(): Uni<Unit> = Uni.createFrom().item(Unit)

    /**
     * Check an authenticated identity has access to an organisation, or is a system context.
     *
     * @return An empty Uni on success, or a failed Uni on error
     */
    fun checkOrganisationAccessOrSystem(): Uni<Unit> = Uni.createFrom().item(Unit)

    /**
     * Check if the caller has the platform admin role, or if it is a system security context.
     *
     * @return An empty Uni on success, or a failed Uni on error
     */
    fun checkPlatformAdminOrSystem(): Uni<Unit> = Uni.createFrom().item(Unit)

    /**
     * Check the caller may administer an organisation.
     *
     * The caller must be the organisation owner, or have the organisation admin role (in that organisation)
     * or be system.
     *
     * Delegation is not modelled yet; this check is currently a pass-through like
     * the other authorisation checks.
     */
    fun checkOrganisationAdminOrSystem(): Uni<Unit> = Uni.createFrom().item(Unit)

    /**
     * Check the caller may administer an organisation or the platform
     *
     * The organisation admin permission includes the organisation owner and any
     * person delegated that access. A platform admin or system security context is
     * also allowed.
     *
     * Delegation is not modelled yet; this check is currently a pass-through like
     * the other authorisation checks.
     */
    fun checkOrganisationAdminOrPlatformAdminOrSystem(): Uni<Unit> = Uni.createFrom().item(Unit)

    /**
     * Allow any authorised or unauthorised. This is a no-op, but specifically identities calls allowed by any.
     */
    fun checkNone(): Uni<Unit> = Uni.createFrom().item(Unit)
}

/**
 * In the usual case, we want to have tenant resolver that directs queries based on the organisation header.
 *
 * However, in certain circumstances, the routingContext will not be available, e.g. startup jobs. Instead of allowing
 * an override, we are allowing a fallback. The value from the RoutingContext should always be taken in preference,
 * and if it is available, the producer method ensures that it is fixed for the request scope so that anything
 * unaccounted for cannot change the tenant. This also allows the TenantResolver to be injected without performance
 * impact.
 *
 * If the organisation header is not present or not correct, an exception will be thrown.
 */
@RequestScoped
@Unremovable
class OrganisationTenantResolverProducer @Inject constructor(
    private val platformConfig: PlatformConfig,
    private val routingContext: RoutingContext,
) {
    /**
     * Use this to produce a fallback in the request scope. It will only work before the TenantResolver has been
     * produced, and if the RoutingContext does not exist. Once the tenant override has been produced, it will not be
     * overridable since the bean already exists.
     */
    var tenantFallback: String? = null

    @PersistenceUnitExtension
    @Produces
    @RequestScoped
    @Unremovable
    fun get(): TenantResolver? =
        // Cannot use Instance.isResolvable because it only checks the bean's existence. Therefore, just have to
        // try and access the request data.
        runCatching { routingContext.request() }.fold(
            { request ->
                request.path().orEmpty().cleanUrl().takeIf { it.startsWith(AUTH_PATH) }?.let { path ->
                    // Organisation agnostic, but we can not set the tenant to null, the
                    // HibernateCurrentTenantIdentifierResolver will throw an error. Instead, since all of these requests will
                    // route to the platform schema anyway, just set the platform schema.
                    // The one exception to this is the identityProviders request, which should look for the
                    // organisation ID on the headers.
                    if (path == IDENTITY_PROVIDERS_PATH) {
                        try {
                            UUID.fromString(
                                request.getHeader(REQUEST_ORGANISATION_ID)
                                    .orEmpty()
                                    .trim()
                            ).toString()
                        } catch (_: IllegalArgumentException) {
                            platformConfig.defaultOrganisation().id().toString()
                        }
                    } else {
                        PLATFORM_SCHEMA
                    }
                } ?: try {
                    // Everything else requires an organisation. If we cannot resolve one, and it is valid then throw an error.
                    // Do not let unvalidated organisation identifiers pass here.
                    UUID.fromString(
                        request.getHeader(REQUEST_ORGANISATION_ID)
                            .orEmpty()
                            .trim()
                    ).toString()
                } catch (_: IllegalArgumentException) {
                    throw InvalidParameterException(REQUEST_ORGANISATION_ID, "Invalid organisation identifier")
                }
            },
            { tenantFallback } // If there is no fallback, this will end up being unresolved.
        )?.let {
            object : TenantResolver {
                override fun getDefaultTenantId(): String = it
                override fun resolveTenantId(): String = it
                override fun isRoot(tenantId: String?): Boolean = PLATFORM_SCHEMA == tenantId
            }
        }
}

/**
 * A Hibernate naming strategy to add the configured tenant placeholder into unqualified table names
 * and other objects. The placeholder is emitted as a quoted identifier so the connection layer can
 * replace it without needing to know the database's quote character.
 */
class PhysicalNamingStrategyTenantQualifyingSnakeCaseImpl : PhysicalNamingStrategySnakeCaseImpl() {
    private val tenantPlaceholder: String =
        ConfigProvider.getConfig()
            .unwrap(SmallRyeConfig::class.java)
            .getConfigMapping(MultiTenantConfig::class.java)
            .placeholder()

    override fun toPhysicalSchemaName(logicalName: Identifier?, jdbcEnvironment: JdbcEnvironment): Identifier? =
        if (null == logicalName) {
            Identifier(tenantPlaceholder, true, true)
        } else {
            super.toPhysicalSchemaName(logicalName, jdbcEnvironment)
        }
}

/**
 * Resolve the OIDC tenant (configuration) for a request. This is not really the tenant, it is the OIDC
 * configuration that is used for the request.
 *
 * An explicit provider wins so that a person can choose another provider (or
 * switch provider) while already signed in. Once the authorization code flow is
 * under way, the tenant identifier recorded in Quarkus' state or session cookie
 * keeps the flow on the same provider. A business call carrying an organisation
 * may later select that organisation's provider. A null configuration means the
 * default tenant, which is the Keycloak Dev Services tenant in development.
 */
@ApplicationScoped
class OidcTenantConfigResolver @Inject constructor(private val securityHelpers: SecurityHelpers) :
    TenantConfigResolver {
    companion object {
        /**
         * The query parameter used by the frontend login page to select a provider.
         */
        const val PROVIDER_QUERY_PARAMETER = "provider"
    }

    /**
     * This is called on every request, authenticated and unauthenticated. If authenticated, getting the
     * `routingContext.get()` call will return a value identifying the context. This function is controlled by
     * the 'quarkus.oidc.tenant-enabled' property. Returning null from this function does:
     * check for cache config (by 'routingContext.get("tenant-id")') -> Use default -> fail if auth/allow if non-auth.
     *
     * The 'quarkus.oidc.tenant-enabled=false' will skip the default. In dev mode, the default will always use
     * Keycloak. In other environments this must not be set.
     *
     * There are return types/actions depending on the request and expected output.
     *
     * ** Login page case **
     * Must pull the provider id from the request parameter. If not found, then abort with an exception.
     *
     * ** Login callback **
     * Should always return null and use the cached result.
     *
     * ** API request **
     * Should already be authenticated, so return null and use the cached, if not then auth will fail.
     *
     * ** Anything else **
     * Return null, if not protected, it will pass, if protected it will fail.
     *
     * Collapsing these rules, only the login page has special handling, all other cases return null
     *
     * TODO: cache this object/reponse.
     */
    override fun resolve(
        routingContext: RoutingContext,
        requestContext: OidcRequestContext<OidcTenantConfig>,
    ): Uni<OidcTenantConfig?> {
        val path = routingContext.request().path().orEmpty().cleanUrl()

        return if (path == LOGIN_PATH) {
            Uni.createFrom()
                .item {
                    val provider = routingContext.request().getParam(PROVIDER_QUERY_PARAMETER)
                    if (null == provider || provider.isBlank()) {
                        throw InvalidParameterException(PROVIDER_QUERY_PARAMETER, "not specified")
                    } else {
                        try {
                            UUID.fromString(provider)
                        } catch (e: IllegalArgumentException) {
                            throw InvalidParameterException(PROVIDER_QUERY_PARAMETER, "invalid format", e)
                        }
                    }
                }
                .onItem().transformToUni {
                    // Need to map the provider id to an organisation, then get the full config for that organisation,
                    // will need to switch context/establish a context here, then use a utility library to look up the
                    // URL, get the well known configuration and then convert it over. Use the SecurityHelpers.
                    securityHelpers.getIdentityProviderById(it)
                }
                .onItem().transform { provider ->
                    // This does not perform any resolution here.
                    OidcTenantConfig.builder()
                        .tenantId(provider.id.toString())
                        .authServerUrl(provider.url)
                        .clientId(provider.clientId)
                        .credentials(provider.clientSecret) // FIXME: cred-vault ref.
                        .applicationType(io.quarkus.oidc.runtime.OidcTenantConfig.ApplicationType.HYBRID)
                        .discoveryEnabled(true)
                        .build()
                }
        } else {
            Uni.createFrom().nullItem()
        }
    }
}

/**
 * Create a key to map the created SecurityIdentity to the platform authentication profile.
 */
@ApplicationScoped
class PlatformSecurityIdentityAugmentor : SecurityIdentityAugmentor {
    override fun augment(
        identity: SecurityIdentity?,
        context: AuthenticationRequestContext?
    ): Uni<SecurityIdentity?>? {
        return Uni.createFrom().item(identity)
    }

}

/**
 * Turn unauthenticated REST challenges into a 401 response.
 *
 * Quarkus' OIDC code flow normally redirects an unauthenticated browser request to
 * the provider. That is correct for the login entry point but wrong for a REST
 * call, which must report 401 so the client can distinguish "not signed in" from
 * a redirect. Quarkus exposes [JavaScriptRequestChecker] as the extension point for
 * choosing the challenge response; it is used here to classify API calls rather
 * than to detect JavaScript.
 */
@ApplicationScoped
class RestAuthenticationChallenge : JavaScriptRequestChecker {
    /**
     * Classify business and screen-flow calls as requiring a 401 challenge. The
     * login entry point is excluded because it must start the authorization flow.
     * We are only protecting under the API route to ensure that other resources don't get locked up
     * incuding the frontend download. In production, everything from the backend should really be a service.
     * We will optimise the check to assume the call is to the API.
     */
    override fun isJavaScriptRequest(context: RoutingContext): Boolean =
        context.request().path().orEmpty().cleanUrl().let {
            it.startsWith(API_PATH) && it != LOGIN_PATH
        }

    /**
     * Return an unauthorized challenge without a redirect.
     * FIXME: to be technically correct, if the token is missing there should be no error code. If the token exists,
     * but is invalid, it should have 'error="invalid_token"'. This is further complicated by the fact that we are
     * using the security token, not the bearer to authenticate.
     */
    override fun getChallenge(context: RoutingContext): ChallengeData = ChallengeData(401, "WWW-Authenticate", "Bearer")
}

/**
 * Security helpers for specific tasks. This is used is specific scenarios when the security framework needs to
 * cross organisations. In particular, the login identity providers request. However, this does not bypass the
 * security framework for the request
 */
@ApplicationScoped
class SecurityHelpers @Inject constructor(
    private val configurationService: ConfigurationService,
    private val currentIdentityAssociation: CurrentIdentityAssociation,
    private val identityProviderIndexService: IdentityProviderIndexService,
    private val organisationService: OrganisationService,
    private val organisationTenantResolverProducer: OrganisationTenantResolverProducer,
    @param:PersistenceUnitExtension
    private val tenantResolver: TenantResolver,
) {
    /**
     * Get the actual identity provider by ID. General rules.
     * 1. The identity provider can be in the requested organisation or the default scope.
     * 2. If the identity provider is not in these scopes, then we fail, not silently return missing.
     * 3. The full object needs to be returned, including the client secret, and this will generally be called
     *    to create the login link.
     */
    fun getIdentityProviderById(id: UUID): Uni<OrganisationIdentityProvider> {
        val organisationScope = runCatching { UUID.fromString(tenantResolver.resolveTenantId()) }.fold(
            { setOf(configurationService.defaultOrganisationId, it) },
            { setOf(configurationService.defaultOrganisationId) }
        )

        // Query the index using the current scope, no security issue, it's just a list of IDs, but we need
        // a system context to get past the authorisation.
        return identityProviderIndexService.get(id, organisationScope)
            .onItem().transformToUni {
                if (null != it) {
                    executeSystemRequestForOrganisation(it.organisationId.toString()) {
                        organisationService.getIdentityProvider(it.identityProviderId!!, true)
                    }
                } else {
                    Uni.createFrom().failure {
                        EntityNotFoundException(::getIdentityProviderById, "Identity provider with id $id")
                    }
                }
            }
    }

    /**
     * List the identity providers for an organisation, or the default. This takes the initially established
     * organisation id to do a check. If that organisation does not exist, it will fall back to using the default
     * organisation.
     *
     * The nature of this service is very heavy. As the original request is unauthenticated, we need to establish
     * a new system context. Therefore, caching is critical for this. The entire returned obejcts should be
     * cached, including the merge of the default identity providers. That means the cache must be cleared if these
     * settings change.
     *
     * Design choice is to chain sequentally rather than parallel because this result should be cached, and we don't
     * want the complexity of parallel runs.
     */
    fun listIdentityProviders(): Uni<List<OrganisationIdentityProviderHeaderWithDisplayPreference>> {
        val defaultOrganisationId = configurationService.defaultOrganisationId.toString()
        val currentOrganisationId = tenantResolver.resolveTenantId()

        // No need to check if the default organisation is enabled, it should always be the case.
        val defaultOrganisationIdps =
            executeSystemRequestForOrganisation(defaultOrganisationId) {
                organisationService.getIdentityProviders(true)
                    .onItem().transform { idps ->
                        idps.map { idp ->
                            OrganisationIdentityProviderHeaderWithDisplayPreference(idp, true)
                        }
                    }
            }

        return if (currentOrganisationId == defaultOrganisationId || currentOrganisationId == PLATFORM_SCHEMA) {
            // Just return the default organisation's IDPs
            defaultOrganisationIdps
                .onItem().transformToUni { idps ->
                    if (!configurationService.isMultiOrganisation && idps.isNotEmpty()) {
                        // Not multi-organisation, so set the default flag to false and determine if we need to
                        // highlight the first.
                        organisationService.getSetting(OrganisationSettingKey.HighlightFirstAuthenticationMethod)
                            .onItem().transform { highlight ->
                                idps.mapIndexed { index, idp ->
                                    OrganisationIdentityProviderHeaderWithDisplayPreference(
                                        idp.id,
                                        idp.name,
                                        false,
                                        highlight && index == 0
                                    )
                                }
                            }
                    } else if (idps.isNotEmpty()) {
                        // is multi-organisation, default stays as true, no highlighting.
                        Uni.createFrom().item(idps)
                    } else {
                        // No IDPs found
                        Uni.createFrom().failure(
                            EntityNotFoundException(::listIdentityProviders, "No identity providers available")
                        )
                    }
                }
        } else {
            // Need to query the non default organisation.
            executeSystemRequestForOrganisation(currentOrganisationId) {
                organisationService.state()
                    .onItem().transformToUni { state ->
                        if (state == OrganisationState.ACTIVE) {
                            organisationService.getSettings(
                                OrganisationSettingKey.IncludeDefaultAuthenticationMethods,
                                OrganisationSettingKey.HighlightFirstAuthenticationMethod
                            )
                        } else {
                            Uni.createFrom().failure(IllegalStateException())
                        }
                    }
                    .onItem().transformToUni { settings ->
                        // Embedded to keep access to settings.
                        organisationService.getIdentityProviders(true)
                            .onItem().transform { idps ->
                                val highlight = settings[OrganisationSettingKey.HighlightFirstAuthenticationMethod]!!

                                Pair(
                                    settings[OrganisationSettingKey.IncludeDefaultAuthenticationMethods]!!,
                                    idps.mapIndexed { index, idp ->
                                        OrganisationIdentityProviderHeaderWithDisplayPreference(
                                            idp,
                                            highlight = highlight && index == 0
                                        )
                                    }
                                )
                            }
                    }
                    .onFailure().recoverWithItem(true to emptyList())
            }
                .onItem().transformToUni { (includeDefault, idps) ->
                    if (includeDefault) {
                        defaultOrganisationIdps
                            .onItem().transform { defaultIdps ->
                                idps + defaultIdps
                            }
                    } else {
                        Uni.createFrom().item(idps)
                    }
                }
                .onItem().transformToUni { idps ->
                    if (idps.isNotEmpty()) {
                        Uni.createFrom().item(idps)
                    } else {
                        Uni.createFrom().failure(
                            ServiceException(::listIdentityProviders, "No identity providers available")
                        )
                    }
                }
        }
    }

    /**
     * Establish a new system request context for a request
     */
    private fun <T> executeSystemRequestForOrganisation(organisationId: String, uniSupplier: Supplier<Uni<T>>): Uni<T> =
        Uni.createFrom().deferred {
            // Capture the request context to restore after the end of the Uni, and create a new context.
            val requestContext = Arc.container().requestContext()
            val previousState = requestContext.stateIfActive
            requestContext.activate()

            val systemIdentity = QuarkusSecurityIdentity.builder()
                .setPrincipal { IDENTITY_SYSTEM }
                .addRole(ROLE_SYSTEM)
                .setAnonymous(false)
                .build()

            currentIdentityAssociation.identity = systemIdentity
            organisationTenantResolverProducer.tenantFallback = organisationId

            uniSupplier.get()
                .eventually {
                    requestContext.terminate()
                    if (null != requestContext) {
                        requestContext.activate(previousState)
                    }
                }
        }
}
