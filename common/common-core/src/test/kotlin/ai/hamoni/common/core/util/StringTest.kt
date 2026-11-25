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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/**
 * Behaviour of the [String] helpers.
 */
class StringTest {
    @ParameterizedTest(name = "isValidEmail/valid: {0}")
    @ValueSource(
        strings = [
            "jane.doe@company.co.uk",
            "Jane.Doe@Company.COM",
            "jane+tag@company.com",
            "jane_doe@sub.company.com",
            "jane-doe@company.io",
        ],
    )
    fun isValidEmailValid(email: String) {
        assertThat(email.isValidEmail()).isTrue()
    }

    @ParameterizedTest(name = "isValidEmail/invalid: {0}")
    @ValueSource(
        strings = [
            "",
            "jane",
            "@company.com",
            "jane@",
            "jane @company.com",
            "jane@company.com ",
            "jane..doe@company.com",
            ".jane@company.com",
            "jane.@company.com",
            "jane@company..com",
            "jane@-company.com",
            "jane@company-.com",
            "jane@company",
            "jane@company.c",
            "jane@localhost",
            "jane@company.test",
            "jane@company.invalid",
            "jane@company.local",
            "jane@company.localhost",
            "jane@example.com",
            "jane@sub.example.com",
            "jane@example.edu",
            "jane@example.net",
            "jane@example.org",
            "jane@[192.168.1.1]",
            "jane@192.168.1.1",
        ],
    )
    fun isValidEmailInvalid(email: String) {
        assertThat(email.isValidEmail()).isFalse()
    }

    @Test
    @DisplayName("isValidEmail/limits: overlong addresses are rejected")
    fun isValidEmailLimits() {
        // Given
        val overlongLocalPart = "a".repeat(65) + "@company.com"
        val overlongAddress =
            "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63) + "." + "d".repeat(63) + ".com"

        // When / Then
        assertThat(overlongLocalPart.isValidEmail()).isFalse()
        assertThat(overlongAddress.isValidEmail()).isFalse()
    }
}
