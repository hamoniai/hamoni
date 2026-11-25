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
package ai.hamoni.common.core.util

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID

/*
 * java.util.UUID extension functions
 */

/**
 * Create a name-based version 5 UUID from this namespace and [name].
 *
 * The namespace and the UTF-8 bytes of [name] are hashed with SHA-1 as defined
 * by RFC 4122 section 4.3, and the result is marked as version 5 with the
 * RFC 4122 variant.
 */
fun UUID.v5(name: String): UUID = v5(name.toByteArray(Charsets.UTF_8))

/**
 * Create a name-based version 5 UUID from this namespace and [name].
 */
fun UUID.v5(name: ByteArray): UUID {
    val namespace =
        ByteBuffer.allocate(16)
            .putLong(mostSignificantBits)
            .putLong(leastSignificantBits)
            .array()

    val hash =
        MessageDigest.getInstance("SHA-1")
            .apply {
                update(namespace)
                update(name)
            }
            .digest()

    val a = hash[6]
    hash[6] = ((hash[6].toInt() and 0x0F) or 0x50).toByte()
    hash[8] = ((hash[8].toInt() and 0x3F) or 0x80).toByte()

    return UUID(
        ByteBuffer.wrap(hash, 0, 8).long,
        ByteBuffer.wrap(hash, 8, 8).long,
    )
}
