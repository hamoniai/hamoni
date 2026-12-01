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
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;

/**
 * Fixes quarkusio/quarkus#58922.
 *
 * <p>Quarkus Data records only the blocking persistence-unit name in
 * {@code QuarkusDataHibernateProcessor#recordEntityToPersistenceUnit}. In a
 * reactive-only setup ({@code quarkus.hibernate-orm.jdbc.enabled=false}) that
 * name is {@code null}, so the reactive Panache lookup reports every entity as
 * not found.</p>
 *
 * <p>This patch swaps the blocking getter call for the reactive one. The
 * platform runs reactive-only, so the reactive name is the correct one; this is
 * deliberately the simpler route until the upstream recorder is fixed.</p>
 */
public final class ReactivePersistenceUnitPatch implements QuarkusClassPatch {

    private static final String TARGET_CLASS =
            "io/quarkus/data/hibernate/deployment/QuarkusDataHibernateProcessor";
    private static final String TARGET_METHOD = "recordEntityToPersistenceUnit";
    private static final String BUILD_ITEM_OWNER =
            "io/quarkus/data/hibernate/deployment/EntityToPersistenceUnitBuildItem";
    private static final ClassDesc BUILD_ITEM_TYPE =
            ClassDesc.of("io.quarkus.data.hibernate.deployment.EntityToPersistenceUnitBuildItem");
    private static final MethodTypeDesc GETTER_TYPE = MethodTypeDesc.of(ConstantDescs.CD_String);
    private static final String BLOCKING_GETTER = "getPersistenceUnitName";
    private static final String REACTIVE_GETTER = "getReactivePersistenceUnitName";

    @Override
    public String id() {
        return "58922";
    }

    @Override
    public String targetClass() {
        return TARGET_CLASS;
    }

    @Override
    public String description() {
        return "Quarkus Data reactive-only persistence-unit mapping";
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
                            if (element instanceof InvokeInstruction invoke
                                    && invoke.opcode() == Opcode.INVOKEVIRTUAL
                                    && BUILD_ITEM_OWNER.equals(invoke.owner().asInternalName())
                                    && BLOCKING_GETTER.equals(invoke.name().stringValue())) {
                                builder.invokevirtual(BUILD_ITEM_TYPE, REACTIVE_GETTER, GETTER_TYPE);
                                replaced[0] = true;
                            } else {
                                builder.with(element);
                            }
                        }));

        return replaced[0]
                ? PatchResult.applied(transformed,
                        "swapped " + BLOCKING_GETTER + " for " + REACTIVE_GETTER)
                : PatchResult.unchanged(classfileBuffer,
                        "no " + BLOCKING_GETTER + " invocation in " + TARGET_CLASS + "#" + TARGET_METHOD);
    }
}
