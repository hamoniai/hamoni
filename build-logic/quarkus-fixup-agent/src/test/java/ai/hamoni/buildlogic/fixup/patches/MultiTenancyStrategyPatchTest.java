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
import org.junit.jupiter.api.Test;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MultiTenancyStrategyPatchTest {

    private static final ClassDesc STRATEGY_TYPE =
            ClassDesc.of("io.quarkus.hibernate.orm.runtime.migration.MultiTenancyStrategy");
    private static final ClassDesc SUBJECT = ClassDesc.of("test.Subject");

    @Test
    void replacesNoneWithSchema() {
        byte[] original = ClassFile.of().build(SUBJECT, builder -> builder.withMethodBody(
                "buildReactivePersistenceUnitFromConfig",
                MethodTypeDesc.of(STRATEGY_TYPE),
                ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                code -> {
                    code.getstatic(STRATEGY_TYPE, "NONE", STRATEGY_TYPE);
                    code.areturn();
                }));

        PatchResult result = new MultiTenancyStrategyPatch().apply(original);

        assertThat(result.applied()).isTrue();
        assertThat(fieldNames(result.bytes(), "buildReactivePersistenceUnitFromConfig"))
                .contains("SCHEMA");
    }

    @Test
    void reportsNotAppliedWhenTheTargetMethodIsMissing() {
        byte[] original = ClassFile.of().build(SUBJECT, builder -> {
        });

        PatchResult result = new MultiTenancyStrategyPatch().apply(original);

        assertThat(result.applied()).isFalse();
        assertThat(result.bytes()).isSameAs(original);
    }

    private static List<String> fieldNames(byte[] bytes, String methodName) {
        ClassModel model = ClassFile.of().parse(bytes);
        MethodModel method = model.methods().stream()
                .filter(candidate -> candidate.methodName().stringValue().equals(methodName))
                .findFirst()
                .orElseThrow(() -> new AssertionError("method not found: " + methodName));

        return method.code().orElseThrow().elementStream()
                .filter(FieldInstruction.class::isInstance)
                .map(FieldInstruction.class::cast)
                .map(field -> field.name().stringValue())
                .toList();
    }
}
