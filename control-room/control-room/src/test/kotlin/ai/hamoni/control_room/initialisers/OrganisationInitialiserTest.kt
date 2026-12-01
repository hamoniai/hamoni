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
import ai.hamoni.control_room.ControlRoomTest
import ai.hamoni.control_room.OrganisationTenantResolverProducer
import ai.hamoni.control_room.SecurityHelpers
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.data.OrganisationState
import ai.hamoni.control_room.exception.OrganisationInitialisationException
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.quarkus.runtime.StartupEvent
import io.quarkus.security.identity.SecurityIdentity
import io.quarkus.test.junit.QuarkusTest
import io.smallrye.mutiny.Uni
import io.vertx.mutiny.core.Vertx
import jakarta.inject.Inject
import kotlinx.serialization.json.Json
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.hibernate.reactive.mutiny.Mutiny
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.security.Principal
import java.util.Optional
import java.util.UUID
import java.util.function.Function

/**
 * Behaviour of the default-organisation initialiser.
 */
@QuarkusTest
class OrganisationInitialiserTest : ControlRoomTest() {

    @Inject
    lateinit var vertx: Vertx

    @Inject
    lateinit var json: Json

    @TempDir
    lateinit var tempDir: Path

    private val organisationId = UUID.fromString("11111111-1111-1111-1111-111111111111")

    private lateinit var schemaPath: Path
    private lateinit var defaultsPath: Path

    @BeforeEach
    fun writeInputFiles() {
        schemaPath = tempDir.resolve("organisation-import.schema.json")
        defaultsPath = tempDir.resolve("organisation-init.json")
        Files.writeString(schemaPath, schema())
        Files.writeString(defaultsPath, defaults())
    }

    @Test
    fun `a not-initialised organisation is created`() {
        // Given
        val repository = mockk<Organisation.Repo>()
        val securityHelpers = mockk<SecurityHelpers>()
        val producer = mockk<OrganisationTenantResolverProducer>(relaxed = true)
        val created = slot<Organisation>()

        every { repository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(OrganisationState.NOT_INITIALISED)
        every { securityHelpers.createOrganisation(capture(created)) } answers {
            Uni.createFrom().item(created.captured)
        }

        // When
        initialiser(repository, securityHelpers, producer).onStart(mockk<StartupEvent>())

        // Then
        assertThat(created.captured.id).isEqualTo(organisationId)
        assertThat(created.captured.name).isEqualTo("Example Organisation")
        verify { producer.tenantFallback = organisationId.toString() }
    }

    @Test
    fun `a not-created organisation is created`() {
        // Given
        val repository = mockk<Organisation.Repo>()
        val securityHelpers = mockk<SecurityHelpers>()
        val producer = mockk<OrganisationTenantResolverProducer>(relaxed = true)
        val created = slot<Organisation>()

        every { repository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(OrganisationState.NOT_CREATED)
        every { securityHelpers.createOrganisation(capture(created)) } answers {
            Uni.createFrom().item(created.captured)
        }

        // When
        initialiser(repository, securityHelpers, producer).onStart(mockk<StartupEvent>())

        // Then
        assertThat(created.captured.id).isEqualTo(organisationId)
    }

    @Test
    fun `an active organisation is not initialised again`() {
        // Given
        val repository = mockk<Organisation.Repo>()
        val securityHelpers = mockk<SecurityHelpers>()
        val producer = mockk<OrganisationTenantResolverProducer>(relaxed = true)
        every { repository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(OrganisationState.ACTIVE)

        // When
        initialiser(repository, securityHelpers, producer).onStart(mockk<StartupEvent>())

        // Then
        verify(exactly = 0) { securityHelpers.createOrganisation(any()) }
    }

    @Test
    fun `a disabled organisation is not initialised`() {
        // Given
        val repository = mockk<Organisation.Repo>()
        val securityHelpers = mockk<SecurityHelpers>()
        val producer = mockk<OrganisationTenantResolverProducer>(relaxed = true)
        every { repository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(OrganisationState.DISABLED)

        // When / Then
        assertThatThrownBy {
            initialiser(repository, securityHelpers, producer).onStart(mockk<StartupEvent>())
        }
            .isInstanceOf(OrganisationInitialisationException::class.java)
            .hasMessageContaining("disabled")
        verify(exactly = 0) { securityHelpers.createOrganisation(any()) }
    }

    @Test
    fun `a missing schema prevents the organisation being created`() {
        // Given
        schemaPath = tempDir.resolve("missing-schema.json")
        val repository = mockk<Organisation.Repo>()
        val securityHelpers = mockk<SecurityHelpers>()
        val producer = mockk<OrganisationTenantResolverProducer>(relaxed = true)
        every { repository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(OrganisationState.NOT_INITIALISED)

        // When / Then
        assertThatThrownBy {
            initialiser(repository, securityHelpers, producer).onStart(mockk<StartupEvent>())
        }
            .isInstanceOf(OrganisationInitialisationException::class.java)
            .hasMessageContaining("Unable to load import schema")
        verify(exactly = 0) { securityHelpers.createOrganisation(any()) }
    }

    private fun initialiser(
        repository: Organisation.Repo,
        securityHelpers: SecurityHelpers,
        producer: OrganisationTenantResolverProducer,
    ): OrganisationInitialiser {
        // The initialiser resolves the identity first; a mock with a principal is enough here.
        val securityIdentity = mockk<SecurityIdentity>(relaxed = true)
        every { securityIdentity.principal } returns Principal { "test" }

        // Run the work against a mocked stateless session, so no tenant resolution is involved.
        val sessionFactory = mockk<Mutiny.SessionFactory>()
        every {
            sessionFactory.withStatelessTransaction(any<Function<Mutiny.StatelessSession, Uni<OrganisationState>>>())
        } answers {
            firstArg<Function<Mutiny.StatelessSession, Uni<OrganisationState>>>()
                .apply(mockk<Mutiny.StatelessSession>(relaxed = true))
        }

        return OrganisationInitialiser(
            repository,
            sessionFactory,
            securityHelpers,
            producer,
            platformConfig(),
            vertx,
            schemaPath.toString(),
            json,
            securityIdentity,
        )
    }

    private fun platformConfig(): PlatformConfig {
        val organisationConfig = mockk<PlatformConfig.DefaultOrganisationConfig>()
        every { organisationConfig.id() } returns organisationId
        every { organisationConfig.config() } returns Optional.of(defaultsPath.toString())

        return mockk {
            every { defaultOrganisation() } returns organisationConfig
        }
    }

    private fun defaults(): String =
        """
        {
          "schemaVersion": "test-version",
          "default": {
            "organisation": {
              "name": "Example Organisation",
              "enabled": true,
              "settings": [],
              "identityProviders": []
            }
          }
        }
        """.trimIndent()

    private fun schema(): String =
        """
        {
          "${'$'}schema": "https://json-schema.org/draft/2020-12/schema",
          "${'$'}id": "https://hamoni.ai/schema/organisation-init/test",
          "type": "object",
          "additionalProperties": false,
          "required": ["schemaVersion", "default"],
          "properties": {
            "schemaVersion": {
              "const": "test-version"
            },
            "default": {
              "${'$'}ref": "#/${'$'}defs/InitialisationSection"
            },
            "others": {
              "type": "array",
              "items": {
                "${'$'}ref": "#/${'$'}defs/InitialisationSection"
              }
            }
          },
          "${'$'}defs": {
            "InitialisationSection": {
              "type": "object",
              "additionalProperties": false,
              "required": ["organisation"],
              "properties": {
                "organisation": {
                  "type": "object"
                }
              }
            }
          }
        }
        """.trimIndent()
}
