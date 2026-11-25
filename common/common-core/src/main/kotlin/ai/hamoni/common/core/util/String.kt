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

import kotlin.uuid.Uuid

/*
 * String extension functions
 */

/*
 * A deliberately pragmatic email shape: local part, domain labels and an alphabetic top-level domain.
 * It is not RFC 5322 complete, but it rejects spaces, IP literals, malformed labels and single-label domains.
 */
private val EMAIL_PATTERN =
    Regex(
        """^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*@(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\.)+[A-Za-z]{2,63}$""",
    )

/*
 * Domains reserved for documentation and examples, plus non-public pseudo top-level domains.
 */
private val RESERVED_EMAIL_DOMAINS =
    setOf(
        "example.com",
        "example.edu",
        "example.net",
        "example.org",
    )

private val RESERVED_EMAIL_TLDS =
    setOf(
        "example",
        "invalid",
        "local",
        "localhost",
        "test",
    )

private const val MAX_EMAIL_ADDRESS_LENGTH = 254
private const val MAX_EMAIL_LOCAL_PART_LENGTH = 64

/**
 * Clean a url by removing a trailing slash if it is not the root.
 */
fun String.cleanUrl(): String = if (this.length > 1 && this.endsWith('/', false)) this.dropLast(1) else this

/**
 * Check if a string is a parsable UUID
 */
fun String.isValidUuid(): Boolean = runCatching { Uuid.parse(this) }.isSuccess

/**
 * Check if a string is a plausible email address.
 *
 * This is deliberately not a full RFC 5322 parser. It accepts the common `local@domain.tld` form and rejects
 * IP-literal domains and the reserved documentation and pseudo domains, so a placeholder or synthetic address
 * supplied by an identity provider is filtered out.
 */
fun String.isValidEmail(): Boolean {
    if (length > MAX_EMAIL_ADDRESS_LENGTH || !EMAIL_PATTERN.matches(this)) return false

    if (substringBeforeLast('@').length > MAX_EMAIL_LOCAL_PART_LENGTH) return false

    val domain = substringAfterLast('@').lowercase()
    return !isReservedEmailDomain(domain)
}

/**
 * Check if [domain] is reserved for documentation or is a non-public pseudo domain.
 */
private fun isReservedEmailDomain(domain: String): Boolean =
    RESERVED_EMAIL_DOMAINS.any { domain == it || domain.endsWith(".$it") } ||
        RESERVED_EMAIL_TLDS.any { domain == it || domain.endsWith(".$it") }
