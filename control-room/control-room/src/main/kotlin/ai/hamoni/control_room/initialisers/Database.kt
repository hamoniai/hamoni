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
package ai.hamoni.control_room.initialisers

import ai.hamoni.common.core.ORGANISATION_SCHEMA
import ai.hamoni.common.core.PLATFORM_SCHEMA
import ai.hamoni.common.core.util.isValidUuid
import ai.hamoni.common.platform.PlatformConfig
import ai.hamoni.control_room.ResourceLogger
import io.quarkus.arc.properties.IfBuildProperty
import io.quarkus.flyway.runtime.FlywayContainer
import io.quarkus.runtime.StartupEvent
import io.quarkus.security.identity.CurrentIdentityAssociation
import io.smallrye.mutiny.Multi
import io.smallrye.mutiny.Uni
import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.event.Observes
import jakarta.inject.Inject
import jakarta.inject.Singleton
import jakarta.interceptor.Interceptor
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.FlywayException
import org.flywaydb.core.api.ResourceProvider
import org.flywaydb.core.api.resource.LoadableResource
import java.sql.SQLException
import javax.sql.DataSource

/*
 * Custom initialisers for database related activities.
 */

const val COMMON_PATH = "common"

/**
 * Custom database initialiser and migrator. This is required because of the schema separation. In Hamoni,
 * there are two distinct schemas,
 * 1. The platform schema, defined in 'ai.hamoni.common.core.PLATFORM_SCHEMA'
 * 2. The organisation specific schema, which will be the UUID of the organisation.
 *
 * Each schema has its own Flyway tracking. The default Flyway configuration is used as a template so that the
 * search paths and settings stay in configuration, and each schema clone only changes the schema and the
 * scoped search paths. There are also some general rules about database schemas and migration:
 * 1. Don't make breaking changes. for example, if a column is renamed, then duplicate the column, mark the old one as
 *    depreciated, then in the next release, remove the old column. This is because Kubernetes does a rolling update,
 *    and a breaking change would cause error 500s from all the other control room instances that are still running.
 */
@Singleton
@IfBuildProperty(name = "quarkus.flyway.enabled", stringValue = "true", enableIfMissing = true)
class DatabaseUpdater @Inject constructor(
    private val platformConfig: PlatformConfig,
    private val dataSource: DataSource,
    private val defaultFlywayContainer: FlywayContainer,
    @param:ConfigProperty(name = "quarkus.datasource.db-kind")
    private val dataSourceKind: String,
    currentIdentityAssociation: CurrentIdentityAssociation,
) : Initialiser(currentIdentityAssociation) {
    /**
     * Discover the existing organisation schemas.
     *
     * Hibernate does not expose the schema list, and this is very early in the boot cycle, so the blocking
     * driver is used directly.
     */
    private fun discoverOrganisationSchemas(): MutableSet<String> =
        try {
            val organisationIds = mutableSetOf<String>()
            dataSource.connection.use { connection ->
                connection.metaData.schemas.use { schemas ->
                    while (schemas.next()) {
                        schemas.getString("TABLE_SCHEM")?.takeIf { it.isValidUuid() }?.also {
                            organisationIds.add(it)
                        }
                    }
                }
            }
            organisationIds
        } catch (e: SQLException) {
            ResourceLogger.LOGGER.schemaQueryError(e)
            throw e
        }

    /**
     * Clone the default Flyway configuration for [scope] and bind it to [schema].
     *
     * The default configuration already carries a resource provider and a Java migration class provider
     * built from the configured search paths. When both providers are set Flyway never scans locations, so
     * the locations are cleared on the clone and the resource provider is narrowed to [scope] instead.
     */
    private fun migrate(scope: String, schema: String): Uni<Unit> =
        executeBlocking {
            val template = defaultFlywayContainer.flyway.configuration

            ResourceLogger.LOGGER.databaseMigrationStart(schema)
            // Need to create in the Uni in case it blocks
            val flyway =
                Flyway.configure()
                    .configuration(template)
                    .dataSource(dataSource)
                    .defaultSchema(schema)
                    .schemas(schema)
                    .locations(*emptyArray<String>())
                    .resourceProvider(
                        FilteringResourceProvider(
                            template.resourceProvider,
                            scope,
                            dataSourceKind
                        )
                    )
                    .load()

            flyway.migrate()
            Unit
        }
            .onFailure(FlywayException::class.java).invoke { e ->
                ResourceLogger.LOGGER.databaseMigrationError(schema, e)
            }

    /**
     * Bind the migration to the Quarkus startup.
     */
    @Suppress("unused")
    fun onStart(
        @Observes
        @Priority(Interceptor.Priority.PLATFORM_BEFORE)
        @Suppress("UNUSED_PARAMETER")
        event: StartupEvent,
    ) {
        // Create a set of organisations to update. Doing this blocking because of the next step. If this gets big
        // might need to turn it into a Multi via a generator.
        val organisationIds = discoverOrganisationSchemas()

        // Special catch, if the default schema is not already created, and there is no initialiser script, do not
        // create it. It may be a mistake. The Organisation initialiser will actually report and throw the error.
        // We check this because if there is an initialiser, then we want to add the schema so that it is
        // created/upgraded which is essentially a first load scenario.
        val defaultOrganisationId = platformConfig.defaultOrganisation().id().toString()
        if (defaultOrganisationId !in organisationIds &&
            !platformConfig.defaultOrganisation().config().orElse(null).isNullOrBlank()
        ) {
            organisationIds.add(defaultOrganisationId)
        }

        // Perform all the schema updates.
        startupAsync {
            updatePlatform()
                .onItem().transformToMulti {
                    Multi.createFrom().iterable(organisationIds)
                }
                .onItem().transformToUniAndConcatenate { organisationId ->
                    updateOrganisation(organisationId)
                }
                .collect().last()
        }
    }

    /**
     * Create or migrate the schema for [organisationId].
     *
     * This is used at startup for every organisation that already has a schema, and by provisioning when a
     * new organisation is created.
     *
     * This needs to be a reactive form as it is called from the other threads.
     *
     * @param organisationId the organisation whose schema should be created or migrated
     */
    internal fun updateOrganisation(organisationId: String): Uni<Unit> =
        migrate(scope = ORGANISATION_SCHEMA, schema = organisationId)

    /**
     * Create or migrate the platform schema.
     */
    private fun updatePlatform(): Uni<Unit> = migrate(scope = PLATFORM_SCHEMA, schema = PLATFORM_SCHEMA)
}

/**
 * A filtering resource provider based on the schema and database type.
 *
 * We need to do this because there's a bug(?) in Quarkus. The Flyway resources are scanned at build time, and
 * the platform and organisation Flyway instances would otherwise all see the same set of resources. This filters
 * that list so that each migration only gets the resources for its own scope and database type.
 */
class FilteringResourceProvider(private val parent: ResourceProvider, schema: String, dataSourceType: String) :
    ResourceProvider {
    private val commonPath = "/$schema/${COMMON_PATH}/"
    private val typePath = "/$schema/$dataSourceType/"

    override fun getResource(name: String): LoadableResource? = parent.getResource(name)?.takeIf { filterMatches(it) }

    override fun getResources(prefix: String, suffixes: Array<out String>): Collection<LoadableResource> =
        parent
            .getResources(prefix, suffixes)
            .filter { filterMatches(it) }

    /**
     * Filter the resources
     */
    private fun filterMatches(loadableResource: LoadableResource): Boolean =
        loadableResource.absolutePath.contains(commonPath) ||
            loadableResource.absolutePath.contains(typePath)
}
