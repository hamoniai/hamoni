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

import ai.hamoni.common.core.Permission
import ai.hamoni.common.core.exception.EntityNotFoundException
import ai.hamoni.common.core.exception.ServiceException
import ai.hamoni.common.core.service.SettingsService
import ai.hamoni.control_room.PlatformAuthoriser
import ai.hamoni.control_room.checkObjectCreate
import ai.hamoni.control_room.checkObjectRead
import ai.hamoni.control_room.checkObjectReadFull
import ai.hamoni.control_room.checkObjectUpdate
import ai.hamoni.control_room.data.IdentityProviderIndex
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.data.OrganisationHydration
import ai.hamoni.control_room.data.OrganisationIdentityProvider
import ai.hamoni.control_room.data.OrganisationSettingKey
import ai.hamoni.control_room.data.OrganisationState
import ai.hamoni.control_room.data.RoleHolderType
import io.quarkus.hibernate.orm.PersistenceUnitExtension
import io.quarkus.hibernate.orm.runtime.tenant.TenantResolver
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.quarkus.runtime.annotations.RegisterForReflection
import io.quarkus.security.Authenticated
import io.smallrye.mutiny.Multi
import io.smallrye.mutiny.Uni
import jakarta.data.Sort
import jakarta.data.exceptions.EmptyResultException
import jakarta.enterprise.context.ApplicationScoped
import jakarta.inject.Inject
import jakarta.persistence.NoResultException
import java.time.Instant
import java.util.UUID

/*
 * All frontend organisation specific services go in here. Services that are common to the frontend and backend
 * should go into one of the common projects.
 *
 * In all services, the authorisation should be checked before making data calls/accessing cache objects. The
 * authorisation itself uses a cache because it is accessed very frequently.
 *
 * Every method in this file must check the authorisation before proceeding.
 */

/**
 * Service for organisation data.
 *
 * This service purposely does not have a list()/search() function as it would potentially be a large security hole.
 * The external provisioning system (for the provision API) knows the state of organisations. This also does not make
 * sense because there will only ever be one organisation record in the organisation table. The organisation
 * routing is done by Hibernate's tenant separation.
 *
 */
@Authenticated
@ApplicationScoped
@RegisterForReflection
class OrganisationService @Inject internal constructor(
    private val organisationRepository: Organisation.Repo,
    private val organisationIdentityProviderRepository: OrganisationIdentityProvider.Repo,
    private val identityProviderIndexRepository: IdentityProviderIndex.Repo,
    private val platformAuthoriser: PlatformAuthoriser,
    @param:PersistenceUnitExtension private val tenantResolver: TenantResolver,
) : SettingsService {
    /**
     * Add Identity provider.
     *
     * This requires the organisation admin permission (the organisation owner or a
     * person delegated that access), a platform admin, or a system security context.
     *
     * @return the organisation authentication configuration
     */
    fun addIdentityProvider(identityProvider: OrganisationIdentityProvider): Uni<OrganisationIdentityProvider> =
        SessionOperations.withStatelessTransaction { _ ->
            val tenantUuid = UUID.fromString(tenantResolver.resolveTenantId())

            platformAuthoriser.checkObjectUpdate<Organisation>(tenantUuid)
                .onItem().transformToUni {
                    val ipi = IdentityProviderIndex(tenantUuid)
                    identityProviderIndexRepository.insert(ipi)
                        .onItem().transform { ipi }
                }
                .onItem().transformToUni { index ->
                    identityProvider.id =
                        index.id
                            ?: return@transformToUni Uni.createFrom().failure(
                                ServiceException(
                                    ::addIdentityProvider,
                                    "identity provider index id was not generated",
                                ),
                            )

                    organisationIdentityProviderRepository.insert(identityProvider)
                        .onItem().transform { identityProvider }
                }
        }

    /**
     * Create an organisation. This requires the organisation schema and tables to already exist. A provisioning
     * service must perform that. This will only populate the schema. It will not check the state of the schema,
     * that is the caller's responsibility
     *
     * Any organisation id passed to this will be overwritten.
     *
     * This requires a platform admin role, or a system security context.
     *
     * Do not call this directly, because it will only create an organisation in the current organisation/tenant
     * id. Use the [ai.hamoni.control_room.SecurityHelpers] interface.
     *
     * @param organisation The organisation representation
     * @return A Uni with the updated organisation, i.e. identifiers populated.
     */
    fun create(organisation: Organisation): Uni<Organisation> =
        SessionOperations.withStatelessTransaction { _ ->
            val organisationId = UUID.fromString(tenantResolver.resolveTenantId())
            val now = Instant.now()

            platformAuthoriser.checkObjectCreate<Organisation>(organisationId)
                .onItem().transformToUni {
                    val (individualIds, teamIds) = organisation.roles
                        .partition { it.holderType == RoleHolderType.INDIVIDUAL }
                        .let { (individualRoles, teamRoles) ->
                            individualRoles.map { it.holderId }.toSet() to teamRoles.map { it.holderId }.toSet()
                        }

                    organisationRepository.createValidatePrerequisiteUsersAndTeams(individualIds, teamIds)
                }
                .onItem().transformToUni {
                    organisation.created = now
                    organisation.updated = now

                    // Need to store the settings, identity providers and roles separately, Hibernate has a half
                    // completed ElementCollection persist implementation that throws errors, and a
                    // stateless insert treats a populated association as rows that already exist.
                    val settings = organisation.settings
                    organisation.settings = mutableSetOf()
                    val identityProviders = organisation.identityProviders
                    organisation.identityProviders = mutableListOf()
                    val roles = organisation.roles
                    organisation.roles = mutableListOf()

                    organisation.id = organisationId
                    val createUni = organisationRepository.insert(organisation)

                    val withOrganisations = if (identityProviders.isNotEmpty()) {
                        createUni
                            .onItem().transformToMulti {
                                Multi.createFrom().iterable(identityProviders)
                            }
                            .onItem().transformToUniAndConcatenate { idp ->
                                idp.created = now
                                idp.updated = now
                                addIdentityProvider(idp)
                            }
                            // Drain the Multi so every provider runs. `toUni()` would request only the
                            // first item and cancel the rest; `last()` keeps the last item only.
                            .collect().last()
                    } else {
                        createUni
                    }

                    val withSettings = if (settings.isNotEmpty()) {
                        withOrganisations
                            .onItem().transformToMulti {
                                Multi.createFrom().iterable(settings)
                            }
                            .onItem().transformToUniAndConcatenate { setting ->
                                // No settings should exist, and it's a basic insert, so just access the repo
                                setting.created = organisation.created ?: now
                                setting.updated = organisation.updated ?: now
                                organisationRepository.insertSetting(organisationId, setting)
                            }
                            // Drain the Multi so every setting runs, without collecting them.
                            .collect().last()
                    } else {
                        withOrganisations
                    }

                    val withRoles = if (roles.isNotEmpty()) {
                        withSettings
                            .onItem().transformToMulti {
                                Multi.createFrom().iterable(roles)
                            }
                            .onItem().transformToUniAndConcatenate { role ->
                                role.created = role.created ?: organisation.created ?: now
                                role.updated = role.updated ?: organisation.updated ?: now
                                organisationRepository.insertRole(organisationId, role)
                            }
                            .collect().last()
                    } else {
                        withSettings
                    }

                    withRoles
                        .onItem().transform {
                            organisation.settings = settings
                            organisation.identityProviders = identityProviders
                            organisation.roles = roles
                            organisation
                        }
                }
        }

    /**
     * Get an organisation and attach the related data the caller asked for. The organisation id comes from the header
     * there should be no reason to cross over organisations.
     *
     * @param hydrate the related data to attach to the organisation
     * @return the organisation with the requested data attached
     */
    fun get(hydrate: Set<OrganisationHydration> = emptySet()): Uni<Organisation> =
        SessionOperations.withStatelessSession { _ ->
            val tenantUuid = UUID.fromString(tenantResolver.resolveTenantId())
            val accessLevel = if (hydrate.any { it.readRequiresFull }) {
                Permission.READ_FULL
            } else {
                Permission.READ
            }

            platformAuthoriser.checkObjectPermission(accessLevel, Organisation::class, tenantUuid)
                .onItem().transformToUni {
                    organisationRepository.dynamicScopeFind(tenantUuid, hydrate)
                }
                .onFailure(EntityNotFoundException::class.java).transform { _ ->
                    EntityNotFoundException(::get, "organisation not found")
                }
        }

    /**
     * Get an organisation's identity providers.
     *
     * Internal method for obtaining specific identity providers. If calling from external, use the [get] method with
     * a hydration.
     *
     * @return the organisation's identity providers
     */
    fun getIdentityProviders(enabled: Boolean? = null): Uni<List<OrganisationIdentityProvider>> =
        SessionOperations.withStatelessSession { _ ->
            val tenantUuid = UUID.fromString(tenantResolver.resolveTenantId())

            platformAuthoriser.checkObjectReadFull<Organisation>(tenantUuid)
                .onItem().transformToUni {
                    if (null != enabled) {
                        organisationIdentityProviderRepository.find("enabled", enabled)
                    } else {
                        organisationIdentityProviderRepository.findAll()
                    }
                        .sort(Sort.asc("order"))
                        .list()
                }
        }

    /**
     * Get single identity provider. This required Organisation Owner because it includes a lot of information that
     * is potentially sensitive. Internal method for obtaining a specific identity provider.
     *
     * Internal method for obtaining specific identity providers. If calling from external, use the [get] method with
     * a hydration.
     *
     * @param id The identity provider ID
     * @param enabled filter for the enabled state. If null, no filter.
     * @return a specific identity provider
     */
    fun getIdentityProvider(id: UUID, enabled: Boolean? = null): Uni<OrganisationIdentityProvider> =
        SessionOperations.withStatelessSession { _ ->
            val tenantUuid = UUID.fromString(tenantResolver.resolveTenantId())

            platformAuthoriser.checkObjectReadFull<Organisation>(tenantUuid)
                .onItem().transformToUni {
                    if (null != enabled) {
                        organisationIdentityProviderRepository.find(
                            "id = ?1 AND enabled = ?2",
                            id,
                            enabled
                        )
                    } else {
                        organisationIdentityProviderRepository.find(
                            "id = ?1",
                            id
                        )
                    }
                        .singleResult()
                }
                .onFailure { it is NoResultException || it is EmptyResultException }.transform {
                    EntityNotFoundException(::getIdentityProvider, "identity provider not found")
                }
        }

    /**
     * Get a specific setting for an organisation. Any user should be able to access the settings for an organisation
     * a lot of them control how the frontend behaves.
     *
     * Internal method for obtaining specific settings. If calling from external, use the [get] method with
     * a hydration.
     *
     * @return the setting value, or the key's default if it was not specified.
     */
    fun <T : Any> getSetting(key: OrganisationSettingKey<T>): Uni<T> =
        SessionOperations.withStatelessSession { _ ->
            val tenantUuid = UUID.fromString(tenantResolver.resolveTenantId())

            platformAuthoriser.checkObjectRead<Organisation>(tenantUuid)
                .onItem().transformToUni {
                    organisationRepository.getSetting(key)
                }
                .onFailure { it is NoResultException || it is EmptyResultException }.recoverWithNull()
                .onItem().transform {
                    it?.let(key::decode) ?: key.default
                }
        }

    /**
     * Get multiple settings of the same type - convenience method for multiple settings of the same type.
     *
     * Internal method for obtaining specific settings. If calling from external, use the [get] method with
     * a hydration.
     *
     * @return A map of the settings, or the default.
     */
    fun <T : Any> getSettings(keys: Set<OrganisationSettingKey<T>>): Uni<Map<OrganisationSettingKey<T>, T>> =
        SessionOperations.withStatelessSession { _ ->
            val tenantUuid = UUID.fromString(tenantResolver.resolveTenantId())

            platformAuthoriser.checkObjectRead<Organisation>(tenantUuid)
                .onItem().transformToUni {
                    organisationRepository.getSettings(keys)
                }
                .onItem().transform { tuples ->
                    val values = tuples.associate { t ->
                        t.get(0, OrganisationSettingKey::class.java) to t.get(1, String::class.java)
                    }

                    keys.associateWith { key -> (values[key]?.let { v -> key.decode(v) } ?: key.default) }
                }
        }

    /**
     * Get the organisation state.
     *
     * TODO: cache, this is called frequently, especially from the identity providers login page sequence, which is
     * unauthenticated, meaning, this service could be susceptible to a DoS by frequent calling, or organisation
     * enumeration.
     *
     * This service is called form login methods and provisioning.
     *
     * @return whether the organisation table exists
     */
    fun state(): Uni<OrganisationState> =
        // To do this properly, and safely, we need to chain two queries. The first checks the organisation schema
        // exists, and the second checks the data state.
        SessionOperations.withStatelessSession { _ ->
            val tenantUuid = UUID.fromString(tenantResolver.resolveTenantId())

            platformAuthoriser.checkObjectReadFull<Organisation>(tenantUuid)
                .onItem().transformToUni { _ ->
                    organisationRepository.getOrganisationState(tenantUuid)
                }
                .onFailure { it !is ServiceException }.transform { throwable ->
                    ServiceException(::state, "Unable to determine organisation state", throwable)
                }
        }
}
