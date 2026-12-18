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
package ai.hamoni.control_room.command

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

/**
 * Behaviour of the organisation import schema generator.
 */
class JsonSchemaExportServiceTest {

    @Test
    fun `the root allows a default organisation and additional organisations`(@TempDir tempDir: Path) {
        // Given
        val input = tempDir.resolve("openapi.json")
        input.toFile().writeText(
            """
            {
              "components": {
                "schemas": {
                  "Organisation": {
                    "type": "object",
                    "properties": {
                      "name": {
                        "type": "string"
                      }
                    },
                    "required": ["name"]
                  }
                }
              }
            }
            """.trimIndent(),
        )
        val output = tempDir.resolve("organisation-import.schema.json")
        val service = JsonSchemaExportService(
            input.toString(),
            output.toString(),
            "test-version",
        )

        // When
        service.generate()

        // Then
        val schema = Json.parseToJsonElement(output.toFile().readText()).jsonObject
        val required = schema["required"]?.jsonArray?.map { it.jsonPrimitive.content }
        val properties = schema["properties"]?.jsonObject
        val definitions = schema["\$defs"]?.jsonObject

        assertThat(required).containsExactly("schemaVersion", "default")
        assertThat(properties).containsKeys("schemaVersion", "default", "others")
        assertThat(properties?.get("others")?.jsonObject?.get("type")?.jsonPrimitive?.content)
            .isEqualTo("array")

        val additional = definitions?.get("InitialisationOrganisation")?.jsonObject
        val additionalRequired = additional?.get("required")?.jsonArray?.map { it.jsonPrimitive.content }
        val additionalProperties = additional?.get("properties")?.jsonObject

        assertThat(additionalRequired).doesNotContain("id")
        assertThat(additionalProperties?.get("id")?.jsonObject?.get("format")?.jsonPrimitive?.content)
            .isEqualTo("uuid")

        val section = definitions?.get("InitialisationSection")?.jsonObject
        val sectionRequired = section?.get("required")?.jsonArray?.map { it.jsonPrimitive.content }
        val ownerInvitees = section?.get("properties")?.jsonObject?.get("ownerInvitees")?.jsonObject

        assertThat(sectionRequired).containsExactly("organisation")
        assertThat(ownerInvitees?.get("type")?.jsonArray?.map { it.jsonPrimitive.content })
            .containsExactly("array", "null")
        assertThat(ownerInvitees?.get("items")?.jsonObject?.get("format")?.jsonPrimitive?.content)
            .isEqualTo("email")
    }
}

/**
 * Guards the stable enum codes published by the generated organisation schemas.
 */
class GeneratedOrganisationImportSchemaTest {
    private val stableRoleCodes = listOf(
        "organisation_owner",
        "organisation_member",
        "organisation_user_admin",
        "process_owner",
        "project_owner",
        "team_manager",
        "authentication_profile_admin",
        "platform_admin",
        "organisation_provisioning",
    )
    private val stableHolderTypeCodes = listOf("individual", "team")

    @Test
    fun `the generated import schema publishes the stable role enum codes`() {
        // Given
        val schema = readJson("organisation-import.schema.json")
        val definitions = schema["\$defs"]?.jsonObject

        // When / Then
        assertThat(definitions?.get("Role")?.jsonObject?.get("enum")?.jsonArray?.map { it.jsonPrimitive.content })
            .containsExactlyElementsOf(stableRoleCodes)
        assertThat(
            definitions?.get("RoleHolderType")?.jsonObject?.get("enum")?.jsonArray?.map { it.jsonPrimitive.content }
        ).containsExactlyElementsOf(stableHolderTypeCodes)
    }

    @Test
    fun `the generated OpenAPI documents publish the stable role enum codes`() {
        // Given
        val documents = listOf("org/openapi-org.json", "openapi.json")

        // When / Then
        documents.forEach { path ->
            val schemas = readJson(path)["components"]?.jsonObject?.get("schemas")?.jsonObject

            assertThat(schemas?.get("Role")?.jsonObject?.get("enum")?.jsonArray?.map { it.jsonPrimitive.content })
                .containsExactlyElementsOf(stableRoleCodes)
            assertThat(
                schemas?.get("RoleHolderType")?.jsonObject?.get("enum")?.jsonArray?.map { it.jsonPrimitive.content }
            ).containsExactlyElementsOf(stableHolderTypeCodes)
        }
    }

    private fun readJson(path: String): JsonObject =
        Json.parseToJsonElement(
            Path.of("build", "generated", "json", path).toFile().readText()
        ).jsonObject
}
