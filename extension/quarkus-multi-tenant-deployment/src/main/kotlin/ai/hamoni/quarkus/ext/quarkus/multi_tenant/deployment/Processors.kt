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

@file:Suppress("unused")
package ai.hamoni.quarkus.ext.quarkus.multi_tenant.deployment

import io.quarkus.deployment.annotations.BuildProducer
import io.quarkus.deployment.annotations.BuildStep
import io.quarkus.deployment.builditem.BytecodeTransformerBuildItem
import io.quarkus.deployment.builditem.FeatureBuildItem
import org.objectweb.asm.ClassVisitor

/**
 * The main processor for the extension
 */
internal class QuarkusMultiTenantProcessor {
    companion object {
        private const val FEATURE = "quarkus-multi-tenant"
        private const val QUARKUS_SQL_CLIENT_POOL =
            "io.quarkus.hibernate.reactive.runtime.customized.QuarkusSqlClientPool"
    }

    @BuildStep
    fun feature(): FeatureBuildItem {
        return FeatureBuildItem(FEATURE)
    }

    /**
     * Build step to transform the QuarkusSqlClientPool.
     */
    @BuildStep
    fun instrumentQuarkusClasses(
        bytecodeTransformers: BuildProducer<BytecodeTransformerBuildItem>
    ) {
        val transformers: Map<String, (ClassVisitor) -> ClassVisitor> = mapOf(
            QUARKUS_SQL_CLIENT_POOL to ::QuarkusSqlClientPoolClassTransformer,
        )

        transformers
            .map { (className, transformer) ->
                BytecodeTransformerBuildItem.Builder()
                    .setClassToTransform(className)
                    .setVisitorFunction { _, visitor -> transformer(visitor) }
                    .build()
            }
            .forEach {
                bytecodeTransformers.produce(it)
            }
    }

    /**
     * Set the tenant schema placeholder at static init.
     *
     * This is the ServiceRegistrar replacement for the deprecated `@Recorder`. The
     * resolved placeholder is captured as a String so only a plain value crosses
     * into the generated static-init action.
     *
     * Left disabled: enabling it still triggers quarkusio/quarkus#58349, where the
     * `@ConfigMapping` class is loaded by a different classloader in a Gradle
     * extension subproject (SRCFG00027). It is expected to be fixed in Quarkus 4.1;
     * re-enable and verify then.
     */
//    @BuildStep
//    fun setupConstants(
//        serviceRegistrar: io.quarkus.core.deployment.service.ServiceRegistrar,
//        config: ai.hamoni.quarkus.ext.quarkus.multi_tenant.Config
//    ) {
//        val placeholder = config.placeholder()
//        serviceRegistrar
//            .forService("ai.hamoni.quarkus.multi-tenant.tenant-schema-placeholder")
//            .atPhase(io.quarkus.core.Phase.STATIC_INIT)
//            .onStart { _ ->
//                ai.hamoni.quarkus.ext.quarkus.multi_tenant.runtime.TenantSqlConnection
//                    .TENANT_SCHEMA_PLACEHOLDER = placeholder
//            }
//    }
}