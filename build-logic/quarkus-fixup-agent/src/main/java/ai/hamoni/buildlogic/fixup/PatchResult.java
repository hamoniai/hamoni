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
 * The outcome of applying a {@link QuarkusClassPatch}.
 *
 * @param bytes   the class bytes to use; the original bytes when not applied
 * @param applied whether the expected shape was found and transformed
 * @param detail  a short explanation for the log output
 */
public record PatchResult(byte[] bytes, boolean applied, String detail) {

    /**
     * A result indicating that the patch was applied.
     *
     * @param bytes  the transformed bytes
     * @param detail what was changed
     * @return the result
     */
    public static PatchResult applied(byte[] bytes, String detail) {
        return new PatchResult(bytes, true, detail);
    }

    /**
     * A result indicating that the patch was not applicable.
     *
     * @param bytes  the original bytes, unchanged
     * @param detail what was looked for and not found
     * @return the result
     */
    public static PatchResult unchanged(byte[] bytes, String detail) {
        return new PatchResult(bytes, false, detail);
    }
}
