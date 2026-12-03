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
package ai.hamoni.control_room.initialisers

import ai.hamoni.control_room.SecurityHelpers
import ai.hamoni.control_room.data.Organisation
import io.quarkus.runtime.StartupEvent
import io.quarkus.vertx.VertxContextSupport
import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.context.control.RequestContextController
import jakarta.enterprise.event.Observes
import jakarta.inject.Inject
import jakarta.interceptor.Interceptor
import org.hibernate.reactive.mutiny.Mutiny

/**
 * Registers the repository queries that need runtime-generated SQL.
 *
 * The registration is deliberately a startup step: schema resolution, identifier quoting and
 * dialect-specific SQL are evaluated once, rather than on every repository call.
 */
@ApplicationScoped
class HibernateInitialiser @Inject constructor(
    private val securityHelpers: SecurityHelpers,
) {

    /**
     * Register the repository queries before the application starts serving requests.
     */
    @Suppress("unused")
    fun onStart(
        @Observes @Priority(Interceptor.Priority.PLATFORM_AFTER)
        @Suppress("UNUSED_PARAMETER") event: StartupEvent,
    ) {
        VertxContextSupport.subscribeAndAwait {
            securityHelpers.databaseWarmup()
        }
    }
}
