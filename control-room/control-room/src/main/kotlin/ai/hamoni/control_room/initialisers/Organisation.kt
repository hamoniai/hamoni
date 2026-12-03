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

import ai.hamoni.common.platform.PlatformConfig
import ai.hamoni.control_room.OrganisationTenantResolverProducer
import ai.hamoni.control_room.ResourceLogger
import ai.hamoni.control_room.SecurityHelpers
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.data.OrganisationState
import ai.hamoni.control_room.exception.OrganisationInitialisationException
import io.quarkus.arc.properties.IfBuildProperty
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.quarkus.runtime.StartupEvent
import io.quarkus.security.identity.SecurityIdentity
import io.quarkus.vertx.VertxContextSupport
import io.smallrye.mutiny.Multi
import io.smallrye.mutiny.Uni
import io.smallrye.mutiny.infrastructure.Infrastructure
import io.vertx.core.buffer.Buffer
import io.vertx.core.json.JsonObject
import io.vertx.json.schema.Draft
import io.vertx.json.schema.JsonSchemaOptions
import io.vertx.json.schema.OutputUnit
import io.vertx.mutiny.core.Vertx
import io.vertx.mutiny.json.schema.JsonSchema
import io.vertx.mutiny.json.schema.Validator
import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.event.Observes
import jakarta.inject.Inject
import jakarta.interceptor.Interceptor
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonTransformingSerializer
import org.eclipse.microprofile.config.inject.ConfigProperty
import java.io.FileNotFoundException
import java.nio.charset.StandardCharsets
import java.util.UUID

/*
 * Default initialisers for the organisation.
 */

/**
 * The top-level initialisation document. It describes the default organisation and any other
 * organisations to create. The organisation id is optional and is resolved by the initialiser.
 */
@Serializable
internal data class InitialisationDocument(
    val schemaVersion: String,
    val default: InitialisationSection,
    val others: List<InitialisationSection>? = null,
)

/**
 * Deserialises an organisation from the initialisation document.
 *
 * The initialisation document is trusted bootstrap input, so it may carry the organisation
 * identifier. [Organisation] uses the interface serializer, which removes read-only fields
 * (including the identifier) on both read and write; that is correct for API input but would
 * discard an identifier declared in the document. This serializer keeps the generated shape.
 */
internal object OrganisationImportSerializer :
    JsonTransformingSerializer<Organisation>(Organisation.generatedSerializer())

/**
 * One organisation and the initialisation data that belongs with it. It currently carries only the
 * organisation; users and other bootstrap data are added here later.
 */
@Serializable
internal data class InitialisationSection(
    @Serializable(with = OrganisationImportSerializer::class)
    val organisation: Organisation,
)

/**
 * Validates an initialisation document against the generated JSON Schema and returns the organisation
 * sections it describes, the default organisation first.
 */
internal class InitialisationLoader(private val json: Json, private val validator: Validator) {
    companion object {
        /**
         * Load the schema, and contents and return the initialised object.
         */
        fun createLoader(json: Json, schema: String) =
            InitialisationLoader(
                json,
                Validator.create(
                    JsonSchema.of(JsonObject(schema)),
                    JsonSchemaOptions()
                        .setDraft(Draft.DRAFT202012)
                        .setBaseUri("https://hamoni.ai/schema/organisation-init/")
                )
            )
    }

    /**
     * Flatten the validation output into readable error messages.
     */
    private fun errors(result: OutputUnit): String =
        result.errors
            ?.filterNotNull()
            ?.flatMap { flatten(it) }
            ?.joinToString("; ")
            ?.ifBlank { result.error ?: "unknown validation error" }
            ?: result.error
            ?: "unknown validation error"

    /**
     * Flatten one validation output and its children.
     */
    private fun flatten(unit: OutputUnit): List<String> =
        listOfNotNull(unit.error?.let { "${unit.keywordLocation}: $it" }) +
            unit.errors.orEmpty().filterNotNull().flatMap { flatten(it) }

    /**
     * Validate the content against the schema and return the organisation sections it describes.
     */
    fun readInitialisation(content: String, defaultOrganisationId: UUID): List<InitialisationSection> =
        with(JsonObject(content)) {
            validator.validate(this).takeIf { !it.valid }?.let { result ->
                throw OrganisationInitialisationException(
                    "Unable to validate the organisation initialiser JSON: ${errors(result)}",
                )
            }

            val document = json.decodeFromString<InitialisationDocument>(content)
            buildList {
                add(document.default.apply { this.organisation.id = defaultOrganisationId })
                addAll(
                    document.others?.map {
                        if (null == it.organisation.id) {
                            // FIXME: time ordered from the default for indexes.
                            it.organisation.id = UUID.randomUUID()
                        }
                        it
                    } ?: emptyList()
                )
            }
        }
}

/**
 * Load and validate the default organisation's init file at startup.
 *
 * The initialiser runs after the database migrator. The schema is loaded from
 * the same property used by the JSON schema export command, so the runtime and
 * the generator cannot disagree about the schema location.
 *
 * The build property gate exists only to keep this initialiser out of the
 * cmd profile, which disables Flyway. The initialiser does not itself
 * depend on Flyway; the runtime init-file configuration decides whether it is
 * used.
 */
@ApplicationScoped
@IfBuildProperty(name = "quarkus.flyway.enabled", stringValue = "true", enableIfMissing = true)
class OrganisationInitialiser @Inject internal constructor(
    private val organisationRepository: Organisation.Repo,
    private val securityHelpers: SecurityHelpers,
    private val organisationTenantResolverProducer: OrganisationTenantResolverProducer,
    private val platformConfig: PlatformConfig,
    private val vertx: Vertx,
    @param:ConfigProperty(name = "hamoni.initialiser.organisation.schema") private val schemaPath: String,
    private val json: Json,

    /**
     * Need to resolve before calling the application code.
     */
    private val securityIdentity: SecurityIdentity,
) {

    /**
     * Get the contents of the organisation loader
     */
    private fun getContent(): Uni<Buffer> =
        platformConfig
            .defaultOrganisation().config().orElse(null).takeIf { !it.isNullOrBlank() }?.let { path ->
                vertx.fileSystem().exists(path)
                    .onItem().transformToUni {
                        if (it == true) {
                            vertx.fileSystem().readFile(path)
                        } else {
                            Uni.createFrom().failure {
                                FileNotFoundException("organisation defaults '$path' not found")
                            }
                        }
                    }
            } ?: Uni.createFrom().failure { FileNotFoundException("no organisation defaults specified") }

    /**
     * Load and validate the initialisation document, returning the organisation sections it describes.
     */
    private fun loadInitialisation(): Multi<InitialisationSection> {
        val schema =
            vertx
                .fileSystem()
                .readFile(schemaPath)
                .onFailure().transform { e ->
                    OrganisationInitialisationException("Unable to load import schema", e)
                }

        return Uni.combine().all()
            .unis(
                schema,
                getContent()
                    .onFailure().transform { e ->
                        OrganisationInitialisationException("Unable to load organisation defaults", e)
                    }
            )
            .with { schemaBuffer, contentBuffer ->
                val loader = InitialisationLoader.createLoader(
                    json,
                    schemaBuffer.toString(StandardCharsets.UTF_8)
                )
                loader.readInitialisation(
                    contentBuffer.toString(StandardCharsets.UTF_8),
                    platformConfig.defaultOrganisation().id()
                )
            }
            .onItem().transformToMulti { Multi.createFrom().iterable(it) }
    }

    /**
     * Bind to the Quarkus startup to initialise the organisation.
     */
    @Suppress("unused")
    fun onStart(
        @Observes @Priority(Interceptor.Priority.PLATFORM_AFTER)
        @Suppress("UNUSED_PARAMETER") event: StartupEvent,
    ) {
        val defaultOrganisationId = platformConfig.defaultOrganisation().id()
        ResourceLogger.LOGGER.organisationInitialisationUpdate(
            defaultOrganisationId,
            "setting default organisation",
        )

        // Initialise the default organisation if required.
        VertxContextSupport.subscribeAndAwait {
            // Capture the context we need to fall back to
            val eventLoopContext = Vertx.currentContext()
            // We have a new request scope here, needs initialising.
            organisationTenantResolverProducer.tenantFallback = defaultOrganisationId.toString()

            // Make sure we resolve the security identity (anonymous) first
            Uni.createFrom()
                .item {
                    securityIdentity.principal
                }
                .runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
                .emitOn { command -> eventLoopContext.runOnContext { command.run() } }
                .onItem().transformToUni {
                    // Read the state in its own session. A stateless session is bound to the tenant
                    // that is current when it is opened, so it must not span organisations. Each
                    // create below binds its own tenant and opens its own session.
                    SessionOperations.withStatelessSession { _ ->
                        organisationRepository.getOrganisationState(defaultOrganisationId)
                    }
                }
                .onItem().transformToUni { state ->
                    when (state) {
                        // Skip if already initialised
                        OrganisationState.ACTIVE -> {
                            ResourceLogger.LOGGER.organisationInitialisationUpdate(
                                defaultOrganisationId,
                                "already initialised",
                            )
                            Uni.createFrom().item(false)
                        }

                        // Disabled - should be rare
                        OrganisationState.DISABLED -> {
                            Uni.createFrom().failure {
                                OrganisationInitialisationException("default organisation is disabled")
                            }
                        }

                        // Try to initialise, it might fail the Uni.
                        OrganisationState.NOT_CREATED, OrganisationState.NOT_INITIALISED -> {
                            loadInitialisation()
                                .onItem().transformToUniAndConcatenate {
                                    securityHelpers.createOrganisation(it.organisation)
                                }
                                .collect().asList()
                                .onItem().transform { true }
                        }

                        // Some error, do not boot.
                        else -> {
                            Uni.createFrom().failure {
                                OrganisationInitialisationException("default organisation has an error")
                            }
                        }
                    }
                }
                .onFailure().invoke { e ->
                    ResourceLogger.LOGGER.organisationInitialisationError(
                        defaultOrganisationId,
                        e.message,
                        e,
                    )
                }
        }
    }
}
