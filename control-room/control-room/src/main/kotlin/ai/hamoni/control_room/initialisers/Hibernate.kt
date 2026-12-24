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
package ai.hamoni.control_room.initialisers

import ai.hamoni.control_room.SecurityHelpers
import io.quarkus.arc.Arc
import io.quarkus.arc.properties.IfBuildProperty
import io.quarkus.runtime.StartupEvent
import io.quarkus.security.identity.CurrentIdentityAssociation
import jakarta.annotation.Priority
import jakarta.enterprise.event.Observes
import jakarta.inject.Inject
import jakarta.inject.Singleton
import jakarta.interceptor.Interceptor
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.hibernate.reactive.mutiny.Mutiny

/**
 * Registers the repository queries that need runtime-generated SQL.
 *
 * The registration is deliberately a startup step: schema resolution, identifier quoting and
 * dialect-specific SQL are evaluated once, rather than on every repository call.
 */
@Singleton
@IfBuildProperty(name = "quarkus.hibernate-orm.enabled", stringValue = "true", enableIfMissing = true)
@Suppress("unused")
class HibernateInitialiser @Inject constructor(
    private val securityHelpers: SecurityHelpers,
    currentIdentityAssociation: CurrentIdentityAssociation,
) : Initialiser(currentIdentityAssociation) {

    /**
     * Register the repository queries before the application starts serving requests.
     */
    @Suppress("unused")
    fun onStart(
        @Observes
        @Priority(Interceptor.Priority.PLATFORM_BEFORE)
        @Suppress("UNUSED_PARAMETER")
        event: StartupEvent,
    ) {
        val instance = Arc.container().select(Mutiny.SessionFactory::class.java)

        if (instance.isResolvable && instance.getHandle().getBean().isActive) {
            startupAsync {
                securityHelpers.databaseWarmup()
            }
        }
    }
}
