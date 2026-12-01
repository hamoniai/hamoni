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
package ai.hamoni.common.core.annotation

import ai.hamoni.common.core.data.PermissibleEntity
import kotlin.reflect.KClass

/**
 * Declares the [PermissibleEntity] whose permission scope governs the annotated entity.
 *
 * Optional. An absent annotation means the entity governs itself when it implements
 * [PermissibleEntity]. It is build-time documentation metadata only; the permission
 * matrix remains authoritative (feature 0001, spec §4.5).
 *
 * @property governedBy the governing permissible entity, for example
 * `Organisation` for `OrganisationIdentityProvider`
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
@MustBeDocumented
annotation class PermissionScope(
    val governedBy: KClass<out PermissibleEntity>,
)

/**
 * The scope of an attribute on one axis.
 */
enum class AccessScope {
    /**
     * The base read/update scope.
     */
    NORMAL,

    /**
     * The restricted full read/update scope.
     */
    FULL,

    /**
     * Never on this axis: write-only when used for read, immutable or system-managed when used for
     * update.
     */
    NONE,
}

/**
 * Declares the read and update scope of an entity attribute.
 *
 * Place it on the backing field (`@field:AttributeScope`). Optional; an absent annotation means
 * [AccessScope.NORMAL] on both axes. It is build-time documentation metadata only; the permission
 * matrix remains authoritative (feature 0001, spec §4.5).
 *
 * @property read the read scope of the attribute
 * @property update the update scope of the attribute
 */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.BINARY)
@MustBeDocumented
annotation class AttributeScope(
    val read: AccessScope = AccessScope.NORMAL,
    val update: AccessScope = AccessScope.NORMAL,
)
