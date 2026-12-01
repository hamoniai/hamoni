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

package ai.hamoni.buildlogic.fixup;

import ai.hamoni.buildlogic.fixup.patches.MultiTenancyStrategyPatch;
import ai.hamoni.buildlogic.fixup.patches.ReactivePersistenceUnitPatch;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.IllegalClassFormatException;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;

/**
 * Java agent that hosts the temporary fixups for Quarkus defects.
 *
 * <p>Each fixup is an independent {@link QuarkusClassPatch}. To disable one,
 * comment out its {@code addTransformer} line; to remove it, delete the patch
 * class and that line. Each patch logs whether it was applied, so a Quarkus
 * upgrade that fixes the defect makes the stale patch visible in the build
 * output.</p>
 *
 * <p>The agent is attached to the JVMs that perform Quarkus augmentation
 * (build, dev mode and tests). It is Java rather than Kotlin because it is
 * loaded by the system classloader and must be a self-contained jar.</p>
 */
public final class QuarkusFixupAgent {

    private QuarkusFixupAgent() {
    }

    /**
     * Register the fixups that are currently needed.
     *
     * <p>Disable a fixup by commenting out its {@code addTransformer} line.</p>
     *
     * @param agentArguments unused
     * @param instrumentation the JVM instrumentation instance
     */
    public static void premain(String agentArguments, Instrumentation instrumentation) {
        instrumentation.addTransformer(new PatchTransformer(new MultiTenancyStrategyPatch()));
        instrumentation.addTransformer(new PatchTransformer(new ReactivePersistenceUnitPatch()));
    }

    /**
     * Applies a single patch when the JVM loads its target class.
     */
    private static final class PatchTransformer implements ClassFileTransformer {

        private final QuarkusClassPatch patch;

        private PatchTransformer(QuarkusClassPatch patch) {
            this.patch = patch;
        }

        @Override
        public byte[] transform(Module module, ClassLoader loader, String className,
                Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer)
                throws IllegalClassFormatException {
            if (!patch.targetClass().equals(className) || classfileBuffer == null) {
                return null;
            }

            try {
                PatchResult result = patch.apply(classfileBuffer);
                if (result.applied()) {
                    System.err.println("quarkus-fixup-agent: applied #" + patch.id() + " ("
                            + patch.description() + "): " + result.detail());
                } else {
                    System.err.println("quarkus-fixup-agent: #" + patch.id() + " not applied ("
                            + result.detail() + "); the upstream fix may have landed");
                }
                return result.bytes();
            } catch (RuntimeException exception) {
                IllegalClassFormatException failure = new IllegalClassFormatException(
                        "quarkus-fixup-agent: failed to apply #" + patch.id() + " to " + className);
                failure.initCause(exception);
                throw failure;
            }
        }
    }
}
