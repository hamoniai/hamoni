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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Behaviour of the [UUID] helpers.
 */
class UUIDTest {
    private val dnsNamespace = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8")
    private val urlNamespace = UUID.fromString("6ba7b811-9dad-11d1-80b4-00c04fd430c8")

    @Test
    @DisplayName("v5/known-vector: produces the RFC 4122 name-based SHA-1 UUID")
    fun v5KnownVector() {
        // When
        val uuid = dnsNamespace.v5("python.org")

        // Then
        assertThat(uuid).isEqualTo(UUID.fromString("886313e1-3b8a-5372-9b90-0c9aee199e5d"))
        assertThat(uuid.version()).isEqualTo(5)
        assertThat(uuid.variant()).isEqualTo(2)
    }

    @Test
    @DisplayName("v5/stable: the same namespace and name produce the same UUID")
    fun v5Stable() {
        // When
        val first = dnsNamespace.v5("www.example.com")
        val second = dnsNamespace.v5("www.example.com")

        // Then
        assertThat(first).isEqualTo(second)
    }

    @Test
    @DisplayName("v5/distinct: the namespace and name both affect the result")
    fun v5Distinct() {
        // When
        val byNamespace = urlNamespace.v5("python.org")
        val byName = dnsNamespace.v5("example.com")

        // Then
        assertThat(byNamespace).isNotEqualTo(dnsNamespace.v5("python.org"))
        assertThat(byName).isNotEqualTo(dnsNamespace.v5("python.org"))
    }

    @Test
    @DisplayName("v5/bytes: the byte form matches the UTF-8 string form")
    fun v5Bytes() {
        // When
        val fromString = dnsNamespace.v5("python.org")
        val fromBytes = dnsNamespace.v5("python.org".toByteArray(Charsets.UTF_8))

        // Then
        assertThat(fromBytes).isEqualTo(fromString)
    }
}
