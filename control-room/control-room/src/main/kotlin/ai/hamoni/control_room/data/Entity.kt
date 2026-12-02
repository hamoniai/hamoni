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

package ai.hamoni.control_room.data

import ai.hamoni.common.core.annotation.AccessScope
import ai.hamoni.common.core.annotation.AttributeScope
import ai.hamoni.common.platform.serialization.InstantIso8601Serializer
import ai.hamoni.common.platform.serialization.UUIDSerializer
import jakarta.persistence.Column
import jakarta.persistence.Id
import jakarta.persistence.MappedSuperclass
import jakarta.persistence.Version
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.jsonObject
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.hibernate.annotations.UuidGenerator
import java.time.Instant
import java.util.UUID

/**
 * Common entity definitions in here.
 *
 * In these classes, we are not using any WithId parents, they are too problematic in Kotlin.
 *
 * If serializing these, remember to create a custom serializer or deserializer that handles readOnly/writeOnly fields.
 */

/**
 * The base table type to avoid ugliness on the entity annotations. This auto generates keys.
 */
@MappedSuperclass
@Serializable
abstract class AutoKeyedEntity :
    io.quarkus.data.hibernate.RecordEntity.Reactive.CustomId
{
    @Id
    @Column(name = "id", nullable = false, updatable = false, unique = true, comment = "The object identifier")
    @Schema(readOnly = true)
    @Serializable(with = UUIDSerializer::class)
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    var id: UUID? = null

    @CreationTimestamp
    @Column(name = "created", nullable = false, updatable = false, comment = "Date the object was created (UTC)")
    @Schema(readOnly = true)
    @Serializable(with = InstantIso8601Serializer::class)
    var created: Instant? = null

    @Column(name = "updated", nullable = false, updatable = true, comment = "Date the object was last updated (UTC)")
    @Schema(readOnly = true)
    @Serializable(with = InstantIso8601Serializer::class)
    @UpdateTimestamp
    var updated: Instant? = null

    @field:AttributeScope(update = AccessScope.NONE)
    @Column(name = "record_version", nullable = false, updatable = true, comment = "Internal version for locking")
    @Version
    @Transient
    var version: Long? = null

    override fun toString(): String = "${this::class.simpleName}<${id}>"
}

/**
 * The base table type to avoid ugliness on the entity annotations. this relies on keys being
 * specified before persisting.
 *
 * This has one annoying issue with Kotlin serialization. We cannot provide the ID on the constructor arguments
 * because it is not overridable
 */
@MappedSuperclass
@Serializable
abstract class KeyedEntity :
    io.quarkus.data.hibernate.RecordEntity.Reactive.CustomId
{
    @field:AttributeScope(update = AccessScope.NONE)
    @Id
    @Column(name = "id", nullable = false, updatable = false, unique = true, comment = "The object identifier")
    @Schema(readOnly = true)
    @Serializable(with = UUIDSerializer::class)
    var id: UUID? = null

    @field:AttributeScope(update = AccessScope.NONE)
    @CreationTimestamp
    @Column(name = "created", nullable = false, updatable = false, comment = "Date the object was created (UTC)")
    @Schema(readOnly = true)
    @Serializable(with = InstantIso8601Serializer::class)
    var created: Instant? = null

    @field:AttributeScope(update = AccessScope.NONE)
    @Column(name = "updated", nullable = false, updatable = true, comment = "Date the object was last updated (UTC)")
    @Schema(readOnly = true)
    @Serializable(with = InstantIso8601Serializer::class)
    @UpdateTimestamp
    var updated: Instant? = null

    @field:AttributeScope(update = AccessScope.NONE)
    @Column(name = "record_version", nullable = false, updatable = true, comment = "Internal version for locking")
    @Version
    @Transient
    var version: Long? = null

    override fun toString(): String = "${this::class.simpleName}<${id}>"
}

/**
 * A standard serializer implementation
 */
abstract class FilteringSerializer<T>(
    serializer: KSerializer<T>,
    private val readOnlyFields: Set<String> = emptySet(),
    private val writeOnlyFields: Set<String> = emptySet()
) : JsonTransformingSerializer<T>(serializer) {

    override fun transformDeserialize(element: JsonElement): JsonElement =
        JsonObject(element.jsonObject.filterKeys { it !in readOnlyFields })

    override fun transformSerialize(element: JsonElement): JsonElement =
        JsonObject(element.jsonObject.filterKeys { it !in writeOnlyFields })
}
