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
package ai.hamoni.control_room

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.eclipse.microprofile.openapi.annotations.media.Schema

/*
 * Control room specific constants
 */
const val API_PATH = "/api/"
const val AUTH_PATH = "${API_PATH}auth/"
const val LOGIN_PATH = "${AUTH_PATH}login"
const val IDENTITY_PROVIDERS_PATH = "${AUTH_PATH}identityProviders"
const val LANDING_PATH = "/"

/*
 * Standard role definitions. Most of the roles or permissions are dynamically evaluated based on object holding.
 * However, there are a few standard roles that override those access permissions
 */

@Schema(
    enumeration = [
        "organisation_owner",
        "organisation_member",
        "organisation_user_admin",
        "process_owner",
        "project_owner",
        "team_manager",
        "authentication_profile_admin",
        "platform_admin",
        "organisation_provisioning",
    ]
)
@Serializable
enum class Role {
    /**
     * Obtained by being the organisation owner, by being a member of a team nominated to be the organisation admins.
     * The role is organisation specific, so being an organisation admin of one organisation does not enable the
     * permission on other organisations. It does not dictate which organisation, but as there can only be one
     * organisation, that is implied.
     *
     * This role is evaluated for each call, so the effect will be immediate and does not require logout.
     *
     * Allows configuration of the organisation (as a member of that organisation).
     *
     * Scope: organisation
     */
    @SerialName("organisation_owner")
    ORG_ORGANISATION_OWNER,

    /**
     * Obtained by being a member of an organisation. This provides general access to an organisation. It is obtained
     * by having an active "user profile" in the organisation. This is a precursor role, so if the identity does not
     * have it role, it cannot have any higher roles in the organisation.
     *
     * This role is evaluated for each call, so the effect will be immediate and does not require logout.
     *
     * Scope: organisation
     */
    @SerialName("organisation_member")
    ORG_ORGANISATION_MEMBER,

    /**
     * Delegated administrator of the organisation's user profiles. Obtained by an individual role grant in the
     * organisation's role table, or passed to a system identity.
     *
     * Scope: organisation
     */
    @SerialName("organisation_user_admin")
    ORG_USER_ADMIN,

    /**
     * This is a dynamic role obtained by being the owner of one or more processes. It does not dictate process access,
     * only that this person owns one or more processes.
     *
     * This role is evaluated for each call, so the effect will be immediate and does not require logout.
     *
     * Scope: organisation
     */
    @SerialName("process_owner")
    ORG_PROCESS_OWNER,

    /**
     * This is a dynamic role obtained by being the owner of one or more projects. It does not dictate project
     * access, only that this person owns one or more projects.
     *
     * Scope: organisation
     */
    @SerialName("project_owner")
    ORG_PROJECT_OWNER,

    /**
     * This is a dynamic role obtained by being the owner of one or more teams. It does not dictate project
     * access, only that this person owns one or more teams.
     *
     * Scope: organisation
     */
    @SerialName("team_manager")
    ORG_TEAM_MANAGER,

    /**
     * Obtained by manual configuration of the platform startup. This is usually a service account credential,
     * though there is nothing stopping this being assigned to any user. However, be exceptionally careful about
     * assigning this in a multi-organisation mode, it allows the configuration of the authentication underlying all
     * organisations. It will not allow data access to the organisations, but can easily corrupt the runtime
     * environment.
     *
     * Allows configuration of the authentication profiles, including enabling/disabling users. Should not be required
     * often as this area of the platform is self-administered.
     *
     * Scope: platform
     */
    @SerialName("authentication_profile_admin")
    PFM_AUTHENTICATION_PROFILE_ADMIN,

    /**
     * Obtained by manual configuration of the platform startup. This is usually a service account credential,
     * though there is nothing stopping this being assigned to any user. However, be exceptionally careful about
     * assigning this in a multi-organisation mode, it allows the configuration of the platform underlying all
     * organisations. It will not allow data access to the organisations, but can easily corrupt the runtime
     * environment.
     *
     * Allows configuration of the environments, runners etc. It does not allow across organisation access.
     *
     * Scope: platform
     */
    @SerialName("platform_admin")
    PFM_PLATFORM_ADMIN,

    /**
     * Permission to perform organisation provisioning. Granted by static assignment.
     *
     * Scope: platform
     */
    @SerialName("organisation_provisioning")
    PFM_ORGANISATION_PROVISIONING,
}

/**
 * The attribute ID in the security identity that contains the authentication profile identifier. This is used
 * by the identities created by [SecurityHelpers].
 */
const val ID_ATTRIBUTE_ID = "id"

/**
 * Stores a reference to an original principal that this [io.quarkus.security.identity.SecurityIdentity] or
 * [java.security.Principal] is acting on behalf of.
 */
const val ID_ATTRIBUTE_ON_BEHALF_OF = "onBehalfOf"

/**
 * Role to identify the agent credential.
 */
const val ID_ATTRIBUTE_ID_TYPE = "type"

/**
 * The ID type for non login users
 */
enum class IdType {
    /**
     * Role to identify the agent credential.
     */
    @SerialName("agent")
    AGENT,

    /**
     * Role to identify the system credential. We do not rely on the name of the credential being this value because
     * it could be that the system providing the identity information could have set that value.
     */
    @SerialName("system")
    SYSTEM,

    /**
     * A regular OIDC user
     */
    @SerialName("user")
    USER,
}
