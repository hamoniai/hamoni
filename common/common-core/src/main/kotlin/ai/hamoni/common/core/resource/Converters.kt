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

package ai.hamoni.common.core.resource

import jakarta.inject.Inject
import jakarta.ws.rs.ext.ParamConverter
import jakarta.ws.rs.ext.ParamConverterProvider
import jakarta.ws.rs.ext.Provider
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.serializerOrNull
import java.lang.reflect.Type

/**
 * Custom converters
 */

/**
 * A converter provider for enums. The standard converter is not aware of serializable annotations.
 */
@Provider
class KotlinSerializationAwareParamConverterProvider @Inject constructor(
    private val json: Json
) : ParamConverterProvider {

    override fun <T> getConverter(
        rawType: Class<T>,
        genericType: Type,
        annotations: Array<out Annotation>
    ): ParamConverter<T>? =
        if (rawType.isEnum && rawType.isAnnotationPresent(Serializable::class.java)) {
            json.serializersModule.serializerOrNull(genericType)?.let { ser->
                @Suppress("UNCHECKED_CAST")
                KotlinSerializationEnumConverter(json, ser as KSerializer<T>)
            }
        } else {
            null
        }
}

/**
 * Kotlin serialization aware enum serializer. Only use for Enums as it takes shortcuts that are not safe for
 * other types.
 */
class KotlinSerializationEnumConverter<T>(
    private val json: Json,
    private val serializer: KSerializer<T>
) : ParamConverter<T> {

    override fun fromString(value: String?): T? =
        value?.let {
            json.decodeFromJsonElement(serializer, JsonPrimitive(value))
        }

    override fun toString(value: T?): String? =
        value?.let {
            (json.encodeToJsonElement(serializer, value) as JsonPrimitive).contentOrNull
        }
}

