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

/**
 * One temporary Quarkus class-file fixup.
 *
 * <p>Each patch is independent so that it can be disabled (comment out its
 * {@code addTransformer} line) or deleted when the upstream fix lands. There is
 * no shared state between patches.</p>
 */
public interface QuarkusClassPatch {

    /**
     * The upstream issue number, used in the log output.
     *
     * @return the issue number, without a leading {@code #}
     */
    String id();

    /**
     * The internal (slash-separated) name of the class this patch transforms.
     *
     * @return the target class name
     */
    String targetClass();

    /**
     * A short description of the upstream defect, used in the log output.
     *
     * @return the description
     */
    String description();

    /**
     * Apply the patch.
     *
     * @param classfileBuffer the class bytes as loaded
     * @return the result; {@link PatchResult#applied()} is {@code false} when the
     *         expected shape was not found, which means the patch is probably no
     *         longer needed
     */
    PatchResult apply(byte[] classfileBuffer);
}
