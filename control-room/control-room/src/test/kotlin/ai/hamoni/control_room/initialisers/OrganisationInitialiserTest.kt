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
import ai.hamoni.control_room.WithDatabaseProfile
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.data.OrganisationState
import ai.hamoni.control_room.exception.OrganisationInitialisationException
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.quarkus.runtime.StartupEvent
import io.quarkus.security.identity.CurrentIdentityAssociation
import io.quarkus.security.identity.SecurityIdentity
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.smallrye.mutiny.Uni
import io.vertx.mutiny.core.Vertx
import jakarta.inject.Inject
import kotlinx.serialization.json.Json
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.security.Principal
import java.util.Optional
import java.util.UUID

/**
 * Behaviour of the default-organisation initialiser.
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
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
    @DisplayName("onStart/not-initialised: create the organisation")
    fun notInitialisedOrganisationIsCreated() {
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
    @DisplayName("onStart/identity provider secret: decode the write-only client secret")
    fun identityProviderClientSecretIsDecoded() {
        // Given
        defaultsPath = tempDir.resolve("client-secret-init.json")
        Files.writeString(defaultsPath, defaultsWithIdentityProvider())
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
        assertThat(created.captured.identityProviders.single().clientSecret).isEqualTo("secret")
    }

    @Test
    @DisplayName("onStart/not-created: create the organisation")
    fun notCreatedOrganisationIsCreated() {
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
    @DisplayName("onStart/active: not initialise the organisation again")
    fun activeOrganisationIsNotInitialisedAgain() {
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
    @DisplayName("onStart/disabled: not initialise the organisation")
    fun disabledOrganisationIsNotInitialised() {
        // Given
        val repository = mockk<Organisation.Repo>()
        val securityHelpers = mockk<SecurityHelpers>()
        val producer = mockk<OrganisationTenantResolverProducer>(relaxed = true)
        every { repository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(OrganisationState.DISABLED)

        // When
        val initialisation = {
            initialiser(repository, securityHelpers, producer).onStart(mockk<StartupEvent>())
        }

        // Then
        assertThatThrownBy(initialisation)
            .isInstanceOf(OrganisationInitialisationException::class.java)
            .hasMessageContaining("disabled")
        verify(exactly = 0) { securityHelpers.createOrganisation(any()) }
    }

    @Test
    @DisplayName("onStart/missing schema: prevent the organisation being created")
    fun missingSchemaPreventsOrganisationCreation() {
        // Given
        schemaPath = tempDir.resolve("missing-schema.json")
        val repository = mockk<Organisation.Repo>()
        val securityHelpers = mockk<SecurityHelpers>()
        val producer = mockk<OrganisationTenantResolverProducer>(relaxed = true)
        every { repository.getOrganisationState(organisationId) } returns
            Uni.createFrom().item(OrganisationState.NOT_INITIALISED)

        // When
        val initialisation = {
            initialiser(repository, securityHelpers, producer).onStart(mockk<StartupEvent>())
        }

        // Then
        assertThatThrownBy(initialisation)
            .isInstanceOf(OrganisationInitialisationException::class.java)
            .hasMessageContaining("Unable to load import schema")
        verify(exactly = 0) { securityHelpers.createOrganisation(any()) }
    }

    private fun initialiser(
        repository: Organisation.Repo,
        securityHelpers: SecurityHelpers,
        producer: OrganisationTenantResolverProducer,
    ): OrganisationInitialiser {
        // The initialiser resolves the identity through the association; a mock with a principal is enough here.
        val securityIdentity = mockk<SecurityIdentity>(relaxed = true)
        every { securityIdentity.principal } returns Principal { "test" }
        val currentIdentityAssociation = mockk<CurrentIdentityAssociation>(relaxed = true)
        every { currentIdentityAssociation.deferredIdentity } returns
            Uni.createFrom().item(securityIdentity)

        return OrganisationInitialiser(
            repository,
            securityHelpers,
            producer,
            platformConfig(),
            vertx,
            schemaPath.toString(),
            json,
            currentIdentityAssociation,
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

    private fun defaultsWithIdentityProvider(): String =
        """
        {
          "schemaVersion": "test-version",
          "default": {
            "organisation": {
              "name": "Example Organisation",
              "enabled": true,
              "settings": [],
              "identityProviders": [
                {
                  "name": "Example",
                  "url": "https://issuer.example.com",
                  "clientId": "client-id",
                  "clientSecret": "secret",
                  "enabled": true,
                  "order": 0
                }
              ]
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
                },
                "ownerInvitees": {
                  "type": ["array", "null"],
                  "items": {
                    "type": "string",
                    "format": "email"
                  }
                }
              }
            }
          }
        }
        """.trimIndent()
}
