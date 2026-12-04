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

import io.quarkus.security.identity.CurrentIdentityAssociation
import io.quarkus.vertx.VertxContextSupport
import io.smallrye.mutiny.Uni
import io.smallrye.mutiny.infrastructure.Infrastructure
import io.vertx.mutiny.core.Vertx
import java.util.function.Supplier

/**
 * Base class for all initialisers to provide some common features
 */
abstract class Initialiser (
    protected val currentIdentityAssociation: CurrentIdentityAssociation
) {

    /**
     * Execute some a Uni in the startup sequence
     */
    fun <T> startupAsync(uniSupplier: Supplier<Uni<T>>): T =
        VertxContextSupport.subscribeAndAwait {
            executeBlocking(currentIdentityAssociation.deferredIdentity)
                .onItem().transformToUni{ _ -> uniSupplier.get()}
        }

    /**
     * Execute a supplier that performs some blocking code on the correct thread. After performing the blocking code
     * it will switch back to the original run context.
     */
    fun <T> executeBlocking(supplier: Supplier<T>): Uni<T> {
        val eventLoopContext = Vertx.currentContext()
        return Uni.createFrom().item(supplier)
            .runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
            .emitOn { command -> eventLoopContext?.runOnContext { command.run() } ?: command.run() }
    }

    /**
     * Execute a Uni that performs some blocking code on the correct thread. After performing the blocking code it
     * will switch back to the original run context.
     */
    fun <T> executeBlocking(uni: Uni<T>): Uni<T> {
        val eventLoopContext = Vertx.currentContext()
        return uni
            .runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
            .emitOn { command -> eventLoopContext?.runOnContext { command.run() } ?: command.run() }
    }
}