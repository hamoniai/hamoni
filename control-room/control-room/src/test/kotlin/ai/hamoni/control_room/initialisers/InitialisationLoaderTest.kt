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

import ai.hamoni.control_room.data.OrganisationSettingKey
import ai.hamoni.control_room.exception.OrganisationInitialisationException
import io.vertx.core.json.DecodeException
import kotlinx.serialization.json.Json
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID

/**
 * Behaviour of the initialisation JSON loader.
 */
class InitialisationLoaderTest {

    private val json = Json
    private val defaultOrganisationId = UUID.fromString("11111111-1111-1111-1111-111111111111")
    private val loader = InitialisationLoader.createLoader(json, schema())

    @Test
    fun `a valid document is deserialised into organisation sections`() {
        // When
        val sections = loader.readInitialisation(validDocument(), defaultOrganisationId)

        // Then
        assertThat(sections).hasSize(1)
        val organisation = sections[0].organisation
        assertThat(organisation.id).isEqualTo(defaultOrganisationId)
        assertThat(organisation.name).isEqualTo("Example Organisation")
        assertThat(organisation.enabled).isTrue()
        assertThat(organisation.settings).hasSize(1)
        assertThat(organisation.settings.single().key).isEqualTo(OrganisationSettingKey.Country)
        assertThat(organisation.settings.single().value).isEqualTo("GB")
        assertThat(organisation.identityProviders).isEmpty()
    }

    @Test
    fun `the default organisation is returned before the others`() {
        // When
        val sections = loader.readInitialisation(documentWithOthers(), defaultOrganisationId)

        // Then
        assertThat(sections).hasSize(2)
        assertThat(sections[0].organisation.name).isEqualTo("Example Organisation")
        assertThat(sections[1].organisation.name).isEqualTo("Other Organisation")
    }

    @Test
    fun `owner invitees are null when the field is omitted`() {
        // When
        val sections = loader.readInitialisation(validDocument(), defaultOrganisationId)

        // Then
        assertThat(sections[0].ownerInvitees).isNull()
    }

    @Test
    fun `owner invitees are null when the field is null`() {
        // When
        val sections = loader.readInitialisation(documentWithDefaultOwnerInvitees("null"), defaultOrganisationId)

        // Then
        assertThat(sections[0].ownerInvitees).isNull()
    }

    @Test
    fun `owner invitees are empty when the list is empty`() {
        // When
        val sections = loader.readInitialisation(documentWithDefaultOwnerInvitees("[]"), defaultOrganisationId)

        // Then
        assertThat(sections[0].ownerInvitees).isEmpty()
    }

    @Test
    fun `owner invitees carry the email addresses when the list is not empty`() {
        // When
        val sections = loader.readInitialisation(
            documentWithDefaultOwnerInvitees("""["owner@example.com","admin@example.com"]"""),
            defaultOrganisationId,
        )

        // Then
        assertThat(sections[0].ownerInvitees).containsExactly("owner@example.com", "admin@example.com")
    }

    @Test
    fun `owner invitees are read for the other organisations`() {
        // When
        val sections = loader.readInitialisation(
            documentWithOtherOwnerInvitees("""["other@example.com"]"""),
            defaultOrganisationId,
        )

        // Then
        assertThat(sections[0].ownerInvitees).isNull()
        assertThat(sections[1].ownerInvitees).containsExactly("other@example.com")
    }

    @Test
    fun `an identifier declared for another organisation is kept`() {
        // Given
        val otherId = UUID.fromString("22222222-2222-2222-2222-222222222222")

        // When
        val sections = loader.readInitialisation(documentWithOtherId(otherId), defaultOrganisationId)

        // Then
        assertThat(sections[1].organisation.id).isEqualTo(otherId)
    }

    @Test
    fun `an unsupported schema version is rejected`() {
        // Given
        val document = validDocument().replace("test-version", "other-version")

        // When / Then
        assertThrows<OrganisationInitialisationException> {
            loader.readInitialisation(document, defaultOrganisationId)
        }
    }

    @Test
    fun `a document without a default organisation is rejected`() {
        // Given
        val document = """{"schemaVersion":"test-version"}"""

        // When / Then
        assertThrows<OrganisationInitialisationException> {
            loader.readInitialisation(document, defaultOrganisationId)
        }
    }

    @Test
    fun `malformed JSON is rejected`() {
        // When / Then
        assertThrows<DecodeException> {
            loader.readInitialisation("not-json", defaultOrganisationId)
        }
    }

    private fun validDocument(): String =
        """
        {
          "schemaVersion": "test-version",
          "default": {
            "organisation": {
              "name": "Example Organisation",
              "enabled": true,
              "settings": [
                {
                  "key": "country",
                  "value": "GB"
                }
              ],
              "identityProviders": []
            }
          }
        }
        """.trimIndent()

    private fun documentWithOthers(): String =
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
          },
          "others": [
            {
              "organisation": {
                "name": "Other Organisation",
                "enabled": true,
                "settings": [],
                "identityProviders": []
              }
            }
          ]
        }
        """.trimIndent()

    private fun documentWithOtherId(id: UUID): String =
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
          },
          "others": [
            {
              "organisation": {
                "id": "$id",
                "name": "Other Organisation",
                "enabled": true,
                "settings": [],
                "identityProviders": []
              }
            }
          ]
        }
        """.trimIndent()

    private fun documentWithDefaultOwnerInvitees(ownerInvitees: String): String =
        """
        {
          "schemaVersion": "test-version",
          "default": {
            "organisation": {
              "name": "Example Organisation",
              "enabled": true,
              "settings": [],
              "identityProviders": []
            },
            "ownerInvitees": $ownerInvitees
          }
        }
        """.trimIndent()

    private fun documentWithOtherOwnerInvitees(ownerInvitees: String): String =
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
          },
          "others": [
            {
              "organisation": {
                "name": "Other Organisation",
                "enabled": true,
                "settings": [],
                "identityProviders": []
              },
              "ownerInvitees": $ownerInvitees
            }
          ]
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
