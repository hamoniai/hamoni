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
package ai.hamoni.control_room.service

import ai.hamoni.common.core.exception.EntityNotFoundException
import ai.hamoni.control_room.ControlRoomTest
import ai.hamoni.control_room.ID_ATTRIBUTE_SYSTEM
import ai.hamoni.control_room.Role
import ai.hamoni.control_room.TestSecurityRoles
import ai.hamoni.control_room.WithDatabaseProfile
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.quarkus.test.security.TestSecurity
import io.quarkus.test.vertx.RunOnVertxContext
import io.quarkus.test.vertx.UniAsserter
import jakarta.inject.Inject
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Live-data behaviour of the not-found exception mapping.
 *
 * The two lookups use different data APIs: [OrganisationService.getIdentityProvider] uses a
 * Hibernate/Panache single result (a Jakarta Persistence exception) while
 * [IdentityProviderIndexService.get] uses a Jakarta Data query (a Jakarta Data exception). Both
 * must be mapped to [EntityNotFoundException].
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
class OrganisationServiceDataTest : ControlRoomTest() {

    @Inject
    lateinit var organisationService: OrganisationService

    @Inject
    lateinit var identityProviderIndexService: IdentityProviderIndexService

    private val missingProviderId = UUID.fromString("99999999-9999-9999-9999-999999999999")

    @Test
    @DisplayName("getIdentityProvider/not-found: fail on an unknown identity provider")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun getIdentityProviderNotFound(asserter: UniAsserter) {
        // Given

        // When
        val supplier = { organisationService.getIdentityProvider(missingProviderId) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(EntityNotFoundException::class.java)
        }
    }

    @Test
    @DisplayName("getIdentityProvider/not-found with enabled filter: fail on an unknown identity provider")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun getIdentityProviderNotFoundWithEnabled(asserter: UniAsserter) {
        // Given

        // When
        val supplier = { organisationService.getIdentityProvider(missingProviderId, true) }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(EntityNotFoundException::class.java)
        }
    }

    @Test
    @DisplayName("identityProviderIndex/not-found: fail on an unknown identity provider index")
    @TestSecurity(user = ID_ATTRIBUTE_SYSTEM)
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    @RunOnVertxContext
    fun identityProviderIndexNotFound(asserter: UniAsserter) {
        // Given

        // When
        val supplier = {
            identityProviderIndexService.get(
                missingProviderId,
                setOf(ControlRoomTest.defaultOrganisationUuid)
            )
        }

        // Then
        asserter.assertFailedWith(supplier) { failure ->
            assertThat(failure).isInstanceOf(EntityNotFoundException::class.java)
        }
    }

}
