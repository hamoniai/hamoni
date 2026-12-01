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

package ai.hamoni.buildlogic.fixup.patches;

import ai.hamoni.buildlogic.fixup.PatchResult;
import ai.hamoni.buildlogic.fixup.QuarkusClassPatch;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.constant.ClassDesc;

/**
 * Fixes quarkusio/quarkus#58249.
 *
 * <p>Hibernate Reactive's deployment processor hardcodes
 * {@code MultiTenancyStrategy.NONE} in
 * {@link #TARGET_CLASS}. This patch replaces that field access with
 * {@code SCHEMA} so schema-based multi-tenancy works.</p>
 *
 * <p>The target method name is specific to Quarkus 4.0.x; re-check it on every
 * Quarkus upgrade. The patch reports itself as not applied when the instruction
 * is no longer found.</p>
 */
public final class MultiTenancyStrategyPatch implements QuarkusClassPatch {

    private static final String TARGET_CLASS =
            "io/quarkus/hibernate/reactive/deployment/HibernateReactiveProcessor";
    private static final String TARGET_METHOD = "buildReactivePersistenceUnitFromConfig";
    private static final String STRATEGY_OWNER =
            "io/quarkus/hibernate/orm/runtime/migration/MultiTenancyStrategy";
    private static final ClassDesc STRATEGY_TYPE =
            ClassDesc.of("io.quarkus.hibernate.orm.runtime.migration.MultiTenancyStrategy");
    private static final String NONE = "NONE";
    private static final String SCHEMA = "SCHEMA";

    @Override
    public String id() {
        return "58249";
    }

    @Override
    public String targetClass() {
        return TARGET_CLASS;
    }

    @Override
    public String description() {
        return "Hibernate Reactive schema multi-tenancy (MultiTenancyStrategy.NONE -> SCHEMA)";
    }

    @Override
    public PatchResult apply(byte[] classfileBuffer) {
        ClassModel model = ClassFile.of().parse(classfileBuffer);
        boolean[] replaced = {false};
        byte[] transformed = ClassFile.of().transformClass(
                model,
                ClassTransform.transformingMethodBodies(
                        method -> TARGET_METHOD.equals(method.methodName().stringValue()),
                        (builder, element) -> {
                            if (element instanceof FieldInstruction field
                                    && field.opcode() == Opcode.GETSTATIC
                                    && STRATEGY_OWNER.equals(field.owner().asInternalName())
                                    && NONE.equals(field.name().stringValue())) {
                                builder.getstatic(STRATEGY_TYPE, SCHEMA, STRATEGY_TYPE);
                                replaced[0] = true;
                            } else {
                                builder.with(element);
                            }
                        }));

        return replaced[0]
                ? PatchResult.applied(transformed, "replaced MultiTenancyStrategy.NONE with SCHEMA")
                : PatchResult.unchanged(classfileBuffer,
                        "no MultiTenancyStrategy.NONE instruction in " + TARGET_CLASS + "#" + TARGET_METHOD);
    }
}
