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
import ai.hamoni.common.core.UUID_NAMESPACE_DOMAIN_AND_NAME
import ai.hamoni.common.core.data.PermissibleEntity
import ai.hamoni.common.core.exception.EntityNotFoundException
import ai.hamoni.common.core.exception.InvalidParameterException
import ai.hamoni.common.core.exception.NotAuthorisedException
import ai.hamoni.common.core.exception.SecurityException
import ai.hamoni.common.core.exception.ServiceException
import ai.hamoni.common.core.util.cleanUrl
import ai.hamoni.common.core.util.isValidEmail
import ai.hamoni.common.core.util.v5
import ai.hamoni.common.platform.PlatformConfig
import ai.hamoni.control_room.data.AuthenticationProfile
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.data.OrganisationIdentityProvider
import ai.hamoni.control_room.data.OrganisationIdentityProviderHeaderWithDisplayPreference
import ai.hamoni.control_room.data.OrganisationSettingKey
import ai.hamoni.control_room.data.OrganisationState
import ai.hamoni.control_room.initialisers.DatabaseUpdater
import ai.hamoni.control_room.service.AuthenticationProfileService
import ai.hamoni.control_room.service.ConfigurationService
import ai.hamoni.control_room.service.IdentityProviderIndexService
import ai.hamoni.control_room.service.OrganisationService
import io.quarkus.arc.Arc
import io.quarkus.arc.Unremovable
import io.quarkus.hibernate.orm.PersistenceUnitExtension
import io.quarkus.hibernate.orm.runtime.tenant.TenantResolver
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.quarkus.oidc.IdToken
import io.quarkus.oidc.JavaScriptRequestChecker
import io.quarkus.oidc.OidcRequestContext
import io.quarkus.oidc.OidcTenantConfig
import io.quarkus.oidc.TenantConfigResolver
import io.quarkus.security.Authenticated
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
import jakarta.enterprise.inject.Instance
import jakarta.enterprise.inject.Produces
import jakarta.inject.Inject
import jakarta.ws.rs.core.HttpHeaders
import org.eclipse.microprofile.config.ConfigProvider
import org.eclipse.microprofile.jwt.Claims
import org.eclipse.microprofile.jwt.JsonWebToken
import org.hibernate.boot.model.naming.Identifier
import org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl
import org.hibernate.engine.jdbc.env.spi.JdbcEnvironment
import org.hibernate.reactive.mutiny.Mutiny
import org.jboss.resteasy.reactive.RestResponse
import java.security.Principal
import java.util.UUID
import java.util.function.Supplier
import kotlin.jvm.optionals.getOrNull
import kotlin.reflect.KClass
import ai.hamoni.quarkus.ext.quarkus.multi_tenant.Config as MultiTenantConfig

/*
 * Security related components/configuration.
 * If there are overrides for these classes, check the `ModeOverrides.kt`.
 */

/**
 * A bean to centralise all authorisation checks All checks are reactive since there might be database or cache
 * access.
 *
 * This can be application scoped because all the methods are runtime evaluated in the request scope.
 *
 * A session is always required to be active for this.
 *
 * New approach. There should be one method:
 * fun getEffectivePermissions(KClass<ObjectType>, id: UUID, allowSystem: Boolean = false)
 *
 * This should return the effective permissions for the user on the object. CREATE, READ, UPDATE, DELETE.
 * - how to define create on objects that do not exist? is this needed.
 *
 * This will be done in an SQL query, we only have a few object types: Organisation, Project, Process, ProcessInstance
 * Organisation permissions are on the organisation, either the owner or a member of a delegate team.
 * Project permissions are on the project, but overridable from the organisation, i.e. 'projectEditors'.
 * Process permission are on the process, and overridable from the project, i.e. 'processEditors', maybe overridable
 *         from the organisation
 * ProcessInstance permissions are on the process (owner, delegate etc), maybe overridable from the
 *   project/organisation, but also dynamic - who is working on the case. There's a level of settings here, the
 *   security settings might allow someone working on the process instance to see the process instance in certain
 *   cases, i.e. working on the process. It might not, i.e. even though I am working the case, I may not be able to
 *   see the whole process overview and history. That is a decision and structure that needs further thought.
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
@Authenticated
@ApplicationScoped
class PlatformAuthoriser
@Inject
constructor(
    /**
     * Required to augment the permissions based on the build/run configuration.
     */
    private val configurationService: ConfigurationService,
    /**
     * Safe to inject directly here because the `@Authenticated` annotation will resolve.
     */
    private val securityIdentity: SecurityIdentity,

    @param:PersistenceUnitExtension
    private val tenantResolver: TenantResolver,
) {
    /**
     * Standard permissions. Closed world, no cross implications, i.e. having READ_FULL does not imply having FULL.
     * However, having READ_FULL is usually the superset of all permissions in READ.
     */
    enum class Permission {
        /**
         * Allow creation of the object
         */
        CREATE,

        /**
         * Allow a full read of the object including sensitive properties.
         */
        READ_FULL,

        /**
         * Allow read of the object.
         */
        READ,

        /**
         * Allow a full update of the object including sensitive properties.
         */
        UPDATE_FULL,

        /**
         * Allow an update of the object
         */
        UPDATE,

        /**
         * Allow deletion of the object (may not physically delete)
         */
        DELETE,
    }

    /**
     * Relationship to an object
     */
    enum class Relationship {
        /**
         * The current user is the overall keeper of the object.
         */
        STEWARD,

        /**
         * The current user is the owner of the object, either directly or through a delegate team assignment.
         * The object is subordinate to the current user.
         */
        OWNER,

        /**
         * 1) The current user has an owned relationship with the object, i.e. the object encapsulates the current user.
         *    For example, the current user is a member of a team, the current user is assigned work in a process
         *    instance etc. The current user is subordinate to the object.
         * 2) The user is peer with the object, for example when one person in an organisation needs profile
         *    information from another, they are peers.
         * 3) People in the same organisation.
         */
        AFFILIATED,

        /**
         * The current user has no relation to the object.
         */
        NONE,
    }

    /**
     * The common set of permissions
     */
    private val relationshipToPermissionMapping: Map<KClass<out PermissibleEntity>, Map<Relationship, Set<Permission>>> =
        mapOf(
            // No special concerns
            AuthenticationProfile::class to mapOf(
                // Maps to the platform provisioning role
                Relationship.STEWARD to setOf(
                    Permission.CREATE,
                    Permission.DELETE,
                    Permission.READ,
                    Permission.READ_FULL,
                    Permission.UPDATE,
                    Permission.UPDATE_FULL
                ),
                // Maps to the 'self' - can read the enabled status, but not update. Also needs the 'create' permission
                // to avoid a privilege escalation. This is safe because owner is only granted if the current user
                // equals the object id.
                Relationship.OWNER to setOf(
                    Permission.CREATE,
                    Permission.READ,
                    Permission.READ_FULL,
                    Permission.UPDATE,
                ),
                // Maps to a person that is allowed to read the basic information
                Relationship.AFFILIATED to setOf(
                    Permission.READ
                ),
                // No relation.
                Relationship.NONE to emptySet()
            ),
            // This permission map has special cases when in multi-organisation with self-provisioning enabled.
            Organisation::class to mapOf(
                // Maps to the platform provisioning role
                Relationship.STEWARD to setOf(
                    Permission.CREATE,
                    Permission.DELETE,
                    Permission.READ,
                    Permission.READ_FULL,
                    Permission.UPDATE,
                    Permission.UPDATE_FULL
                ),
                // Maps to the organisation owner (may have 'delete' if multi-tenant and self-provisioning is enabled)
                Relationship.OWNER to setOf(
                    Permission.READ,
                    Permission.READ_FULL,
                    Permission.UPDATE,
                ),
                // Maps to a person that is allowed to log into the organisation
                Relationship.AFFILIATED to setOf(
                    Permission.READ
                ),
                // May have 'create' if multi-tenant and self-provisioning is enabled.
                Relationship.NONE to emptySet()
            )
        )

    private val defaultOrganisationId: String = configurationService.defaultOrganisationId.toString()

    /**
     * Checks read access to a specific domain object.
     *
     * Access is evaluated dynamically. Permissions are not hierarchical. I.e. having update permission does not
     * imply read permission. The two *_LIMITED permissions are parent-child. I.e. having READ implies having
     * READ_LIMITED, however the vice versa is not true.
     *
     * This is the main entry point for access control checks.
     *
     * FIXME: on create, need to make sure the UUID does not already exist, or make sure to pass null as the
     * organisation.
     */
    fun checkObjectPermission(permission: Permission, clazz: KClass<out PermissibleEntity>, id: UUID?): Uni<Unit> =
        // Make sure we have an authenticated user
        if (securityIdentity.isAnonymous || (securityIdentity.attributes[ID_ATTRIBUTE_ID_TYPE] as? IdType) == null) {
            Uni.createFrom().failure(NotAuthorisedException(::checkObjectPermission, "not authenticated"))
        } else if (id == null && permission != Permission.CREATE) {
            // And that IDs are always specified
            Uni.createFrom().failure { IllegalArgumentException("id is required for permission '$permission'") }
        } else {
            getObjectRelationship(clazz, id)
                .onItem().transformToUni { relationship ->
                    getEffectivePermissionsForRelationshipToType(clazz, relationship)
                        .onItem().transformToUni { permissions ->
                            if (permission in permissions) {
                                Uni.createFrom().item(Unit)
                            } else {
                                Uni.createFrom().failure {
                                    SecurityException(
                                        ::checkObjectPermission,
                                        "permission $permission is not allowed on ${clazz.simpleName} " +
                                            "by relationship $relationship"
                                    )
                                }
                            }
                        }
                }
        }

    /**
     * Need to evaluate the types independently because a static permissions set might be augmented by a particular
     * user/team/organisation setting. This makes this function heavy and needs to be cached against the user
     * and organisation.
     *
     * TODO: Add the settings lookups, some are static config, some are dynamic based on the object settings.
     */
    private fun getEffectivePermissionsForRelationshipToType(
        clazz: KClass<out PermissibleEntity>,
        relationship: Relationship,
    ): Uni<Set<Permission>> =
        relationshipToPermissionMapping[clazz]?.let {
            when (clazz) {
                // TODO: special case handling for each type
                else -> Uni.createFrom().item(it[relationship] ?: emptySet())
            }
        } ?: Uni.createFrom().failure {
            ServiceException(
                ::checkObjectPermission,
                "permission set for '${clazz.simpleName}' is not defined"
            )
        }

    /**
     * This is a special method, to check access to the organisation. It basically checks that the user
     * is authenticated and has a valid User Profile entry in the organisation. It does not check for any specific
     * permissions.
     *
     * TODO: should this just check Organisation/AFFIILIATED?
     */
    fun checkOrganisationAccess(): Uni<Unit> {
        // TODO check the user profile.
        return Uni.createFrom().item(Unit)
    }

    /**
     * Get the current Authentication Profile id from the SecurityIdentity.
     */
    fun getAuthenticationProfileId(): UUID? = securityIdentity.attributes[ID_ATTRIBUTE_ID] as UUID?

    /**
     * Evaluate the relationship of the current user to the object.
     *
     * This is a router method. Each method should independently check access to the organisation, *except* where
     * a platform role grants global access.
     *
     * The result of this method should be cached with multi-component cache key:
     * <organisationId> : organisation : <organisationId> : <principalId>
     *
     * Notes for implementors:
     * 1. A system identity can only have roles in [SecurityIdentity.getRoles] since it does not have an identifier
     *    to match organisation/team/etc roles.
     *
     */
    private fun getObjectRelationship(clazz: KClass<out PermissibleEntity>, id: UUID?): Uni<Relationship> =
        when (clazz) {
            Organisation::class -> getObjectRelationshipOrganisation(id)

            AuthenticationProfile::class -> getObjectRelationshipAuthenticationProfile(id)

            else -> Uni.createFrom().failure {
                ServiceException(
                    ::getObjectRelationship,
                    "relationship checker for '${clazz.simpleName}' is not implemented"
                )
            }
        }

    /**
     * Evaluate the relationship of the current user to the organisation.
     */
    private fun getObjectRelationshipAuthenticationProfile(id: UUID?): Uni<Relationship> =
        if (isCurrentUserSystem()) {
            when {
                Role.PFM_AUTHENTICATION_PROFILE_ADMIN.name in securityIdentity.roles -> Relationship.STEWARD
                else -> Relationship.NONE
            }.let {
                Uni.createFrom().item(it)
            }
        } else {
            // The creation path will never be allowed here as it is automatic, therefore the ID must always be
            // non-null.
            val apId = getAuthenticationProfileId()

            // If the current user is the owner, return owner else return the owner relationship, else nothing
            // The display evaluation of names in the same organisation is not guarded here. (TODO)
            when {
                id != null && apId == id -> Relationship.OWNER
                else -> Relationship.NONE
            }.let {
                Uni.createFrom().item(it)
            }
        }

    /**
     * Evaluate the relationship of the current user to the organisation.
     */
    private fun getObjectRelationshipOrganisation(id: UUID?): Uni<Relationship> =
        if (isCurrentUserSystem()) {
            // Static roles are likely to be small, i.e. < 2. As such, it's not worth trying to convert the roles
            // to an enum and then checking using a hash set. Just do a basic string check.
            when {
                Role.PFM_ORGANISATION_PROVISIONING.name in securityIdentity.roles -> Relationship.STEWARD
                Role.ORG_ORGANISATION_OWNER.name in securityIdentity.roles -> Relationship.OWNER
                Role.ORG_ORGANISATION_MEMBER.name in securityIdentity.roles -> Relationship.AFFILIATED
                else -> Relationship.NONE
            }.let {
                Uni.createFrom().item(it)
            }
        } else {
            when {
                id == null -> Uni.createFrom().failure(
                    ServiceException(::checkObjectPermission, "id is required for all Organisation access")
                )

                // Create will always match the tenant id as the SecurityHelpers will create a new request context.
                id.toString() != tenantResolver.resolveTenantId() -> Uni.createFrom().failure(
                    SecurityException(::checkObjectPermission, "request access organisation outside of scope")
                )

                // Provisioning API - this might only be on platform users, need to check later
                securityIdentity.roles.contains(Role.PFM_ORGANISATION_PROVISIONING.toString()) ->
                    Uni.createFrom().item(Relationship.STEWARD)

                // Other conditions need completing, will be an SQL query, that defaults to None.
                // TODO: specific query Default case, no relationship
                else -> Uni.createFrom().item(Relationship.NONE)
            }
        }

    /**
     * Get the set of roles which this user has at the time of calling. This is only really used on the frontend
     * to decide which aspects of the screen to show. It will not show which objects those roles are applied to.
     * For example, a role of "team admin" means that the person is evaluated to be a team manager of one or more teams
     * so the frontend will show the teams screens.
     */
    fun getRoles(): Uni<Set<Role>> {
        // This returns organisation_user at a minimum. Result should be directly cached.
        // This checks for the static roles, and dynamic, i.e. if the person is an organisation owner
        // or if they are a team manager etc.
        return Uni.createFrom().item(setOf(Role.ORG_ORGANISATION_MEMBER, Role.ORG_ORGANISATION_OWNER)) // FIXME
    }

    private fun isCurrentUserSystem(): Boolean =
        (securityIdentity.attributes[ID_ATTRIBUTE_ID_TYPE] as? IdType) == IdType.SYSTEM &&
            securityIdentity.attributes[ID_ATTRIBUTE_ON_BEHALF_OF] is Principal
}

/**
 * Create permission helper for PlatformAuthoriser.checkObjectPermission. If the id is pre-assigned, pass it.
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectCreate(id: UUID? = null): Uni<Unit> =
    checkObjectPermission(PlatformAuthoriser.Permission.CREATE, T::class, id)

/**
 * Create permission helper for PlatformAuthoriser.checkObjectPermission. For uses when the ID is known.
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectCreate(obj: T): Uni<Unit> =
    checkObjectPermission(
        PlatformAuthoriser.Permission.CREATE,
        T::class,
        obj.id ?: throw IllegalArgumentException("id is required")
    )

/**
 * Delete permission helper for PlatformAuthoriser.checkObjectPermission
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectDelete(id: UUID): Uni<Unit> =
    checkObjectPermission(PlatformAuthoriser.Permission.DELETE, T::class, id)

/**
 * Delete permission helper for PlatformAuthoriser.checkObjectPermission
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectDelete(obj: T): Uni<Unit> =
    checkObjectPermission(
        PlatformAuthoriser.Permission.DELETE,
        T::class,
        obj.id ?: throw IllegalArgumentException("id is required")
    )

/**
 * Read permission helper for PlatformAuthoriser.checkObjectPermission
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectReadFull(id: UUID): Uni<Unit> =
    checkObjectPermission(PlatformAuthoriser.Permission.READ_FULL, T::class, id)

/**
 * Read permission helper for PlatformAuthoriser.checkObjectPermission
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectReadFull(obj: T): Uni<Unit> =
    checkObjectPermission(
        PlatformAuthoriser.Permission.READ_FULL,
        T::class,
        obj.id ?: throw IllegalArgumentException("id is required")
    )

/**
 * Read limited permission helper for PlatformAuthoriser.checkObjectPermission
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectRead(id: UUID): Uni<Unit> =
    checkObjectPermission(PlatformAuthoriser.Permission.READ, T::class, id)

/**
 * Read limited permission helper for PlatformAuthoriser.checkObjectPermission
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectRead(obj: T): Uni<Unit> =
    checkObjectPermission(
        PlatformAuthoriser.Permission.READ,
        T::class,
        obj.id ?: throw IllegalArgumentException("id is required")
    )

/**
 * Update permission helper for PlatformAuthoriser.checkObjectPermission
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectUpdateFull(id: UUID): Uni<Unit> =
    checkObjectPermission(PlatformAuthoriser.Permission.UPDATE_FULL, T::class, id)

/**
 * Update permission helper for PlatformAuthoriser.checkObjectPermission
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectUpdateFull(obj: T): Uni<Unit> =
    checkObjectPermission(
        PlatformAuthoriser.Permission.UPDATE_FULL,
        T::class,
        obj.id ?: throw IllegalArgumentException("id is required")
    )

/**
 * Update limited permission helper for PlatformAuthoriser.checkObjectPermission
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectUpdate(id: UUID): Uni<Unit> =
    checkObjectPermission(PlatformAuthoriser.Permission.UPDATE, T::class, id)

/**
 * Update limited permission helper for PlatformAuthoriser.checkObjectPermission
 */
inline fun <reified T : PermissibleEntity> PlatformAuthoriser.checkObjectUpdate(obj: T): Uni<Unit> =
    checkObjectPermission(
        PlatformAuthoriser.Permission.UPDATE,
        T::class,
        obj.id ?: throw IllegalArgumentException("id is required")
    )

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
                    // HibernateCurrentTenantIdentifierResolver will throw an error. Instead, since all of these
                    // requests will route to the platform schema anyway, just set the platform schema.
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
                    // Everything else requires an organisation. If we cannot resolve one, and it is valid then throw
                    // an error. Do not let unvalidated organisation identifiers pass here.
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
    /**
     * Add the UUID of the Authentication Profile.
     */
    override fun augment(identity: SecurityIdentity, context: AuthenticationRequestContext?): Uni<SecurityIdentity> =
        if (identity.isAnonymous) {
            Uni.createFrom().item(identity)
        } else {
            (identity.principal as? JsonWebToken)?.let { p ->
                QuarkusSecurityIdentity.builder(identity)
                    .addAttribute(
                        ID_ATTRIBUTE_ID,
                        UUID_NAMESPACE_DOMAIN_AND_NAME.v5("${p.issuer}|${p.subject}")
                    )
                    .addAttribute(
                        ID_ATTRIBUTE_ID_TYPE,
                        IdType.USER
                    )
                    .build()
                    .let {
                        Uni.createFrom().item(it)
                    }
            } ?: Uni.createFrom().item(identity)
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
    override fun getChallenge(context: RoutingContext): ChallengeData =
        ChallengeData(
            RestResponse.StatusCode.UNAUTHORIZED,
            HttpHeaders.WWW_AUTHENTICATE,
            "Bearer"
        )
}

/**
 * Security helpers for specific tasks. This is used is specific scenarios when the security framework needs to
 * cross organisations. In particular, the login identity providers request. However, this does not bypass the
 * security framework for the request
 */
@ApplicationScoped
class SecurityHelpers @Inject constructor(
    private val authenticationProfileService: AuthenticationProfileService,
    private val configurationService: ConfigurationService,
    private val identityProviderIndexService: IdentityProviderIndexService,
    private val organisationService: OrganisationService,
    private val organisationTenantResolverProducer: OrganisationTenantResolverProducer,
    private val sessionFactory: Mutiny.SessionFactory,

    /**
     * Special use - get the identity token when performing a login sync. May be invalid at other times.
     */
    @IdToken
    private val idToken: JsonWebToken,

    /**
     * Special use, the current security identity. Do not inject [SecurityIdentity] directly, it will throw an
     * error because proactive auth is turned off (do not turn it on), as it has issues with the OIDC tenant
     * resolver which needs to be dynamic.
     */
    private val currentIdentityAssociation: CurrentIdentityAssociation,

    /**
     * Special use - lookup the current organisation
     */
    @param:PersistenceUnitExtension
    private val tenantResolver: TenantResolver,

    /**
     * Special use - required to create the schema when creating a new organisation. Need to use an instance
     * because in some profiles it will not be crated.
     */
    private val databaseUpdaterInstance: Instance<DatabaseUpdater>,
) {
    companion object {
        private object PreAuthenticationPrincipal : Principal {
            override fun getName() = "pre-authentication"
        }
    }

    /**
     * Create an organisation. Used for provisioning. This is special because when creating an organisation, iy
     * must be done with a request context of that organisation (due to the multi-tenant configuration). Therefore,
     * we need to start a new request in that scope otherwise the creation will fail. It will fail if the organisation
     * is in any other state than 'not exists'.
     *
     * There is a problem validating the caller, so this only performs a specific action, under specific circumstances.
     * It is all-or-nothing, not a partial correction.
     */
    internal fun createOrganisation(organisation: Organisation): Uni<Organisation> =
        if (!databaseUpdaterInstance.isResolvable) {
            Uni.createFrom().failure {
                ServiceException(::createOrganisation, "database schema creator not available")
            }
        } else {
            // TODO: check that the caller is entitled to run this. In multi-org with self-provisioning, then
            // allow if the user is a real user and authenticated, otherwise the caller must have the
            // `PFM_ORGANISATION_PROVISIONING` already. This is a bit of a complex check because the startup calls
            // this with an anonymous context.
            val organisationId = organisation.id.toString()
            executePrivilegedRequestForOrganisation(
                organisationId,
                Role.PFM_ORGANISATION_PROVISIONING
            ) {
                organisationService.state()
                    .onItem().transformToUni { state ->
                        if (state == OrganisationState.NOT_CREATED || state == OrganisationState.NOT_INITIALISED) {
                            databaseUpdaterInstance.get().updateOrganisation(organisationId)
                                .onItem().transformToUni {
                                    organisationService.create(organisation)
                                }
                        } else {
                            Uni.createFrom()
                                .failure(ServiceException(::createOrganisation, "Organisation already exists"))
                        }
                    }
            }
        }

    /**
     * This is a special helper to register the queries and pre-check them. The key issue is that the Quarkus
     * and Hibernate data processor do not register custom types, so we cannot use `@Query` or `@NativeQuery`
     * without an error being thrown. The register the queries we need a tenant context.
     */
    internal fun databaseWarmup(): Uni<Unit> =
        executePrivilegedRequestForOrganisation(
            PLATFORM_SCHEMA
        ) {
            Organisation.Repo.registerQueries(sessionFactory)
        }

    /**
     * Gets the authentication profile for the current user, and sync's it back. This is done as a security helper
     * to centralise the check for updates, rather than leave it in the resource layer. This does not require an
     * escalation, but does require specific security checks, so placed here.
     *
     * No negative caching needed, this should always return a result.
     *
     * Note that we store information as the provider informs us. Presentation of that needs to be on the
     * frontend. The exception to this is the display name, and that is down to presentation. A name should normally
     * be presented in the consumer's locale. I.e. even if a western name, but displayed in a Japanese locale, would
     * switch the name ordering. The user's display name might override this???
     *
     */
    internal fun getAndSyncAuthenticationProfile(): Uni<AuthenticationProfile> =
        SessionOperations.withStatelessSession { _ ->
            authenticationProfileService.get()
                .onItem().transformToUni { profile ->
                    val newEmail = idToken.claim<String>(Claims.email).getOrNull()?.takeIf { it.isValidEmail() }

                    // Have an item already. Check to see if the issuer matches.
                    if (profile.issuer != idToken.issuer || profile.issuerSubject != idToken.subject) {
                        Uni.createFrom().failure(
                            SecurityException(::getAndSyncAuthenticationProfile, "user issuer/subject mismatch")
                        )
                    } else if (
                        profile.name != idToken.claim<String>("name").getOrNull() ||
                        profile.familyName != idToken.claim<String>(Claims.family_name).getOrNull() ||
                        profile.givenName != idToken.claim<String>(Claims.given_name).getOrNull() ||
                        profile.email != newEmail
                    ) {
                        // This is a bit of a horrible implementation. Might be a cleaner way to do it
                        // if looking at changed properties.
                        profile.name = idToken.claim<String>("name").getOrNull()
                        profile.familyName = idToken.claim<String>(Claims.family_name).getOrNull()
                        profile.givenName = idToken.claim<String>(Claims.given_name).getOrNull()
                        profile.email = newEmail
                        authenticationProfileService.updatePersonalInformation(profile)
                    } else {
                        Uni.createFrom().item(profile)
                    }
                }
                .onFailure(EntityNotFoundException::class.java).recoverWithUni { _ ->
                    currentIdentityAssociation.deferredIdentity
                        .onItem().transformToUni { securityIdentity ->
                            if (securityIdentity.attributes[ID_ATTRIBUTE_ID] !is UUID) {
                                Uni.createFrom().failure(
                                    ServiceException(::getAndSyncAuthenticationProfile, "user ID not found")
                                )
                            } else if (idToken.issuer.isNullOrBlank() || idToken.subject.isNullOrBlank()) {
                                Uni.createFrom().failure(
                                    ServiceException(::getAndSyncAuthenticationProfile, "source id missing")
                                )
                            } else {
                                // No real rules and checks for names, they just need to exist, other than that,
                                // it's just display. If the email doesn't validate, it will be dropped.
                                authenticationProfileService.create(
                                    AuthenticationProfile(
                                        issuer = idToken.issuer,
                                        issuerSubject = idToken.subject,
                                        familyName = idToken.claim<String>(Claims.family_name).getOrNull(),
                                        givenName = idToken.claim<String>(Claims.given_name).getOrNull(),
                                        name = idToken.claim<String>("name").getOrNull(),
                                        email = idToken.claim<String>(Claims.email).getOrNull()
                                            ?.takeIf { it.isValidEmail() },
                                        enabled = true,
                                    ).apply {
                                        id = securityIdentity.attributes[ID_ATTRIBUTE_ID] as UUID
                                    }
                                )
                            }
                        }
                }
        }

    /**
     * Get the actual identity provider by ID. General rules.
     * 1. The identity provider can be in the requested organisation or the default scope.
     * 2. If the identity provider is not in these scopes, then we fail, not silently return missing.
     * 3. The full object needs to be returned, including the client secret, and this will generally be called
     *    to create the login link.
     */
    internal fun getIdentityProviderById(id: UUID): Uni<OrganisationIdentityProvider> {
        val organisationScope = runCatching { UUID.fromString(tenantResolver.resolveTenantId()) }.fold(
            { setOf(configurationService.defaultOrganisationId, it) },
            { setOf(configurationService.defaultOrganisationId) }
        )

        // Query the index using the current scope, no security issue, it's just a list of IDs, but we need
        // a system context to get past the authorisation.
        return identityProviderIndexService.get(id, organisationScope)
            .onItem().transformToUni { idx ->
                if (null != idx) {
                    executePrivilegedRequestForOrganisation(
                        idx.organisationId.toString(),
                        Role.ORG_ORGANISATION_OWNER,
                        isPreAuth = true
                    ) {
                        organisationService.getIdentityProvider(idx.id!!, true)
                    }
                } else {
                    Uni.createFrom().failure {
                        EntityNotFoundException(::getIdentityProviderById, "No identity provider with id '$id'")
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
     *
     * This should always be unauthenticated, but the user might be supplying credentials. Ignore that for now.
     */
    internal fun listIdentityProviders(): Uni<List<OrganisationIdentityProviderHeaderWithDisplayPreference>> {
        val defaultOrganisationId = configurationService.defaultOrganisationId.toString()
        val currentOrganisationId = tenantResolver.resolveTenantId()

        // No need to check if the default organisation is enabled, it should always be the case.
        val defaultOrganisationIdps =
            executePrivilegedRequestForOrganisation(
                defaultOrganisationId,
                Role.ORG_ORGANISATION_OWNER,
                isPreAuth = true
            ) {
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
                    // In single-organisation, follow the highlight flag and turn off the default setting.
                    //
                    // In multi-organisation, default stays as true. Highlighting is allowed, however we do not
                    // recommend turning it on in the default domain. This is because in multi-organisation mode
                    // highlighting creates a difference in the unauthenticated response. A response to any
                    // organisation will differ from a response directly to the default organisation.
                    if (idps.isNotEmpty()) {
                        executePrivilegedRequestForOrganisation(
                            defaultOrganisationId,
                            Role.ORG_ORGANISATION_MEMBER,
                            isPreAuth = true
                        ) {
                            organisationService
                                .getSetting(OrganisationSettingKey.HighlightFirstAuthenticationMethod)
                        }
                            .onItem().transform { highlight ->
                                idps.mapIndexed { index, idp ->
                                    OrganisationIdentityProviderHeaderWithDisplayPreference(
                                        idp.id,
                                        idp.name,
                                        configurationService.isMultiOrganisation,
                                        highlight && index == 0
                                    )
                                }
                            }
                    } else {
                        // No IDPs found
                        Uni.createFrom().failure(
                            EntityNotFoundException(::listIdentityProviders, "No identity providers available")
                        )
                    }
                }
        } else if (!configurationService.isMultiOrganisation) {
            // In single organisation mode, no other organisations exist, so don't both trying to search.
            // This is only allowable in single organisation mode as it exposes the UUID of the default organisation.
            Uni.createFrom().failure(
                EntityNotFoundException(::listIdentityProviders, "No identity providers available")
            )
        } else {
            // Need to query the non default organisation. Requires READ on organisation.
            executePrivilegedRequestForOrganisation(
                currentOrganisationId,
                Role.ORG_ORGANISATION_OWNER,
                isPreAuth = true
            ) {
                organisationService.state()
                    .onItem().transformToUni { state ->
                        if (state == OrganisationState.ACTIVE) {
                            organisationService.getSettings(
                                setOf(
                                    OrganisationSettingKey.IncludeDefaultAuthenticationMethods,
                                    OrganisationSettingKey.HighlightFirstAuthenticationMethod
                                )
                            )
                        } else {
                            Uni.createFrom().failure(IllegalStateException("not active"))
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
     * Establish a new system request context for a request. Though we have a system identity, the role should be
     * checked, and not relying on the system identity.
     */
    private fun <T> executePrivilegedRequestForOrganisation(
        /**
         * String because the most frequent operation is [listIdentityProviders], then [getIdentityProviderById]
         * so we don't want to keep converting back and forth.
         */
        organisationId: String,
        vararg roles: Role,
        /**
         * Set this if calling from a point before authentication to avoid the resolution of the deferred identity
         * which might cause hangs.
         */
        isPreAuth: Boolean = false,
        uniSupplier: Supplier<Uni<T>>,
    ): Uni<T> =
        if (isPreAuth) {
            Uni.createFrom().nullItem()
        } else {
            currentIdentityAssociation.deferredIdentity
        }
            .onItem().transformToUni { securityIdentity ->
                // Capture the request context to restore after the end of the Uni, and create a new context.
                val requestContext = Arc.container().requestContext()
                val previousState = requestContext.stateIfActive
                requestContext.activate()

                val systemIdentity = QuarkusSecurityIdentity.builder()
                    .setPrincipal { IdType.SYSTEM.name } // set to identify, but not relied upon
                    .addRoles(roles.map { it.toString() }.toSet())
                    .addAttribute(ID_ATTRIBUTE_ID_TYPE, IdType.SYSTEM)
                    .addAttribute(
                        ID_ATTRIBUTE_ON_BEHALF_OF,
                        securityIdentity?.principal ?: PreAuthenticationPrincipal
                    )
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
