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
@file:OptIn(ExperimentalSerializationApi::class)

package ai.hamoni.control_room.data

import ai.hamoni.common.core.annotation.AccessScope
import ai.hamoni.common.core.annotation.AttributeScope
import ai.hamoni.common.platform.serialization.InstantIso8601Serializer
import ai.hamoni.common.platform.serialization.UUIDSerializer
import ai.hamoni.control_room.Role
import jakarta.persistence.Column
import jakarta.persistence.Id
import jakarta.persistence.MappedSuperclass
import jakarta.persistence.Version
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.jsonObject
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.hibernate.Hibernate
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import org.hibernate.annotations.UuidGenerator
import java.time.Instant
import java.util.UUID

/*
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
abstract class AutoKeyedEntity : io.quarkus.data.hibernate.RecordEntity.Reactive.CustomId {
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NEVER)
    @Column(name = "id", nullable = false, updatable = false, unique = true, comment = "The object identifier")
    @Id
    @Schema(readOnly = true)
    @Serializable(with = UUIDSerializer::class)
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    var id: UUID? = null

    @AttributeScope(update = AccessScope.NEVER, read = AccessScope.FULL)
    @Column(name = "created", nullable = false, updatable = false, comment = "Date the object was created (UTC)")
    @CreationTimestamp
    @Schema(readOnly = true)
    @Serializable(with = InstantIso8601Serializer::class)
    var created: Instant? = null

    @AttributeScope(update = AccessScope.NEVER, read = AccessScope.FULL)
    @Column(name = "updated", nullable = false, updatable = true, comment = "Date the object was last updated (UTC)")
    @Schema(readOnly = true)
    @Serializable(with = InstantIso8601Serializer::class)
    @UpdateTimestamp
    var updated: Instant? = null

    @AttributeScope(update = AccessScope.NEVER, read = AccessScope.NEVER)
    @Column(name = "record_version", nullable = false, updatable = true, comment = "Internal version for locking")
    @Version
    @Transient
    var version: Long? = null

    override fun toString(): String = "${this::class.simpleName}<$id>"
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
abstract class KeyedEntity : io.quarkus.data.hibernate.RecordEntity.Reactive.CustomId {
    @AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NEVER)
    @Column(name = "id", nullable = false, updatable = false, unique = true, comment = "The object identifier")
    @Id
    @Schema(readOnly = true)
    @Serializable(with = UUIDSerializer::class)
    var id: UUID? = null

    @AttributeScope(update = AccessScope.NEVER, read = AccessScope.FULL)
    @CreationTimestamp
    @Column(name = "created", nullable = false, updatable = false, comment = "Date the object was created (UTC)")
    @Schema(readOnly = true)
    @Serializable(with = InstantIso8601Serializer::class)
    var created: Instant? = null

    @AttributeScope(update = AccessScope.NEVER, read = AccessScope.FULL)
    @Column(name = "updated", nullable = false, updatable = true, comment = "Date the object was last updated (UTC)")
    @Schema(readOnly = true)
    @Serializable(with = InstantIso8601Serializer::class)
    @UpdateTimestamp
    var updated: Instant? = null

    @AttributeScope(update = AccessScope.NEVER, read = AccessScope.NEVER)
    @Column(name = "record_version", nullable = false, updatable = true, comment = "Internal version for locking")
    @Version
    @Transient
    var version: Long? = null

    override fun toString(): String = "${this::class.simpleName}<$id>"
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
abstract class CommonCollection {
    @AttributeScope(update = AccessScope.NEVER, read = AccessScope.FULL)
    @CreationTimestamp
    @Column(name = "created", nullable = false, updatable = false, comment = "Date the object was created (UTC)")
    @Schema(readOnly = true)
    @Serializable(with = InstantIso8601Serializer::class)
    var created: Instant? = null

    @AttributeScope(update = AccessScope.NEVER, read = AccessScope.FULL)
    @Column(name = "updated", nullable = false, updatable = true, comment = "Date the object was last updated (UTC)")
    @Schema(readOnly = true)
    @Serializable(with = InstantIso8601Serializer::class)
    @UpdateTimestamp
    var updated: Instant? = null
}

/**
 * An object that owns a collection of role grants.
 */
interface RoleEntity<T : RoleHolderEntity> {
    var roles: MutableList<T>
}

/**
 * A role grant row held in a [RoleEntity]'s collection.
 */
interface RoleHolderEntity {
    var role: Role
    var holderId: UUID
    var holderType: RoleHolderType
}

/**
 * The kind of holder a role grant applies to.
 */
@Schema(enumeration = ["individual", "team"])
@Serializable
enum class RoleHolderType {
    /**
     * An individual person, identified by the identity identifier.
     */
    @SerialName("individual")
    INDIVIDUAL,

    /**
     * A delegate team, identified by the team identifier.
     */
    @SerialName("team")
    TEAM,
}

/**
 * A standard serializer implementation
 */
abstract class ScopedFilteringSerializer<T>(
    serializer: KSerializer<T>,
    private val readOnlyFields: Set<String> = emptySet(),
    private val writeOnlyFields: Set<String> = emptySet(),
) : JsonTransformingSerializer<T>(serializer) {

    override fun transformDeserialize(element: JsonElement): JsonElement =
        JsonObject(element.jsonObject.filterKeys { it !in readOnlyFields })

    override fun transformSerialize(element: JsonElement): JsonElement =
        JsonObject(element.jsonObject.filterKeys { it !in writeOnlyFields })
}

/**
 * A serializer that can handle lazy property initialisation. Does not need to directly serialize to JSON.
 */
abstract class LazyAwareListSerializer<T>(serializer: KSerializer<T>) : KSerializer<List<T>?> {
    private val delegateSerializer = ListSerializer(serializer)
    override val descriptor: SerialDescriptor = delegateSerializer.descriptor.nullable

    override fun serialize(encoder: Encoder, value: List<T>?) =
        if (!Hibernate.isInitialized(value) || value == null) {
            encoder.encodeNull()
        } else {
            encoder.encodeNotNullMark()
            encoder.encodeSerializableValue(delegateSerializer, value)
        }

    override fun deserialize(decoder: Decoder): List<T>? =
        if (decoder.decodeNotNullMark()) {
            decoder.decodeSerializableValue(delegateSerializer)
        } else {
            decoder.decodeNull()
        }
}
