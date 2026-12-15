/*
 * Hamoni: Cloud workflow platform
 * Copyright (C) 2026  Hamoni Limited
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

package ai.hamoni.common.core.data

import ai.hamoni.common.core.shared.SettingKey
import java.util.UUID

/*
 * Objects and entities that are global. This also contains associated enums if they are used in the API.
 */

/**
 * Interface for defining which authorisation is required on read/update calls to a hydrated service
 */
interface HydrationSecurityLevel {
    val readRequiresFull: Boolean
    val updateRequiresFull: Boolean
}

/**
 * Interface that an entity that is access controlled must implement
 */
interface PermissibleEntity {
    val id: UUID?
}

/**
 * Interface that any entity implementing settings must provide
 */
interface SettingsEntity <T: SettingsHolderEntity<out SettingKey<out Any>>> {
    var settings: MutableSet<T>
}

/**
 * An interface for the actual settings table
 */
interface SettingsHolderEntity<T : SettingKey<out Any>> {
    var key: T
    var value: String
}
