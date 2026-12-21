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

package ai.hamoni.common.core

/*
 * Security related classes/enums
 */

/**
 * Standard permissions. Closed world, no cross implications, i.e. having READ_FULL does not imply having FULL.
 * However, having READ_FULL is usually the superset of all permissions in READ.
 *
 * Not used outside the application, therefore no Kotlin Serializable annotation, which improves performance.
 */
enum class Permission {
    /**
     * Allow creation of the object
     */
    CREATE,

    /**
     * Allow a full read of the object including sensitive properties.
     */
    READ_FULL,

    /**
     * Allow read of the object.
     */
    READ,

    /**
     * Allow a full update of the object including sensitive properties.
     */
    UPDATE_FULL,

    /**
     * Allow an update of the object
     */
    UPDATE,

    /**
     * Allow deletion of the object (may not physically delete)
     */
    DELETE,
}

/**
 * Relationship to an object
 *
 * Not used outside the application, therefore no Kotlin Serializable annotation, which improves performance.
 */
enum class Relationship {
    /**
     * The current user is the overall keeper of the object.
     */
    STEWARD,

    /**
     * The current user is the owner of the object, either directly or through a delegate team assignment.
     * The object is subordinate to the current user.
     */
    OWNER,

    /**
     * 1) The current user has an owned relationship with the object, i.e. the object encapsulates the current user.
     *    For example, the current user is a member of a team, the current user is assigned work in a process
     *    instance etc. The current user is subordinate to the object.
     * 2) The user is peer with the object, for example when one person in an organisation needs profile
     *    information from another, they are peers.
     * 3) People in the same organisation.
     */
    AFFILIATED,

    /**
     * The current user has no relation to the object.
     */
    NONE,
}
