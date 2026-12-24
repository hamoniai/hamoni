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

package ai.hamoni.common.core.exception

import ai.hamoni.common.core.exception.ApplicationException
import ai.hamoni.common.core.exception.ServiceException
import java.lang.RuntimeException
import kotlin.reflect.KFunction

/*
 * All exceptions should extend RuntimeException, following the general Reactive style.
 */

/**
 * Base for all exceptions
 */
abstract class ApplicationException : RuntimeException {
    constructor() : super()
    constructor(message: String) : super(message)
    constructor(message: String, cause: Throwable) : super(message, cause)
    constructor(cause: Throwable) : super(cause)
}

/**
 * Base for all exceptions
 */
abstract class LocationAwareApplicationException : ApplicationException {
    // The service that generated the exception
    val method: KFunction<Any?>

    constructor(method: KFunction<Any?>) : super() {
        this.method = method
    }
    constructor(method: KFunction<Any?>, message: String) : super(message) {
        this.method = method
    }
    constructor(method: KFunction<Any?>, message: String, cause: Throwable) : super(message, cause) {
        this.method = method
    }
    constructor(method: KFunction<Any?>, cause: Throwable) : super(cause) {
        this.method = method
    }
}

/**
 * An exception thrown by the repository layer
 */
open class RepositoryException : LocationAwareApplicationException {
    constructor(repositoryMethod: KFunction<Any?>) :
            super(repositoryMethod)
    constructor(repositoryMethod: KFunction<Any?>, message: String) :
            super(repositoryMethod, message)
    constructor(repositoryMethod: KFunction<Any?>, message: String, cause: Throwable) :
            super(repositoryMethod, message, cause)
    constructor(repositoryMethod: KFunction<Any?>, cause: Throwable) :
            super(repositoryMethod, cause)
}

/**
 * An exception thrown by the service layer
 */
open class ServiceException : LocationAwareApplicationException {
    constructor(serviceMethod: KFunction<Any?>) :
            super(serviceMethod)
    constructor(serviceMethod: KFunction<Any?>, message: String) :
            super(serviceMethod, message)
    constructor(serviceMethod: KFunction<Any?>, message: String, cause: Throwable) :
            super(serviceMethod, message, cause)
    constructor(serviceMethod: KFunction<Any?>, cause: Throwable) :
            super(serviceMethod, cause)
}

/**
 * Specific service exception for when an entity is not found, and should be expected
 */
open class EntityNotFoundException : ServiceException {
    constructor(serviceMethod: KFunction<Any?>) : super(serviceMethod)
    constructor(serviceMethod: KFunction<Any?>, message: String) : super(serviceMethod, message)
    constructor(serviceMethod: KFunction<Any?>, message: String, cause: Throwable) : super(serviceMethod, message, cause)
    constructor(serviceMethod: KFunction<Any?>, cause: Throwable) : super(serviceMethod, cause)
}

/**
 * Service exception for when there is a security concern
 */
open class SecurityException : ServiceException {
    constructor(serviceMethod: KFunction<Any?>) : super(serviceMethod)
    constructor(serviceMethod: KFunction<Any?>, message: String) : super(serviceMethod, message)
    constructor(serviceMethod: KFunction<Any?>, message: String, cause: Throwable) : super(serviceMethod, message, cause)
    constructor(serviceMethod: KFunction<Any?>, cause: Throwable) : super(serviceMethod, cause)
}

/**
 * A specific subtype of a security exception
 */
open class NotAuthorisedException : SecurityException {
    constructor(serviceMethod: KFunction<Any?>) : super(serviceMethod)
    constructor(serviceMethod: KFunction<Any?>, message: String) : super(serviceMethod, message)
    constructor(serviceMethod: KFunction<Any?>, message: String, cause: Throwable) : super(serviceMethod, message, cause)
    constructor(serviceMethod: KFunction<Any?>, cause: Throwable) : super(serviceMethod, cause)
}

/**
 * Service exception for when the organisation identifier is not specified. No need the function reference, it gets
 * invoked way too early. This could be classed as a security exception, however, we want to handle it differently,
 * and do not need the service method reference.
 */
open class OrganisationNotSpecifiedException : ApplicationException {
    constructor() : super()
    constructor(message: String) : super(message)
    constructor(message: String, cause: Throwable) : super(message, cause)
    constructor(cause: Throwable) : super(cause)
}


/**
 * An exception mapping an invalid or bad input. Should not be used often, this is only for when
 * there is custom low level validation being done. All other times, the Hibernate validator should
 * be used.
 */
open class InvalidParameterException : ApplicationException {
    /**
     * A pointer to the field in error
     */
    val field: String

    constructor(field: String) : super() {
        this.field = field
    }
    constructor(field: String, message: String) : super(message) {
        this.field = field
    }
    constructor(field: String, message: String, cause: Throwable) : super(message, cause) {
        this.field = field
    }
    constructor(field: String, cause: Throwable) : super(cause) {
        this.field = field
    }
}

/**
 * Thrown when a prerequisite validation check fails
 */
open class RepositoryValidationException : RepositoryException {
    constructor(repositoryMethod: KFunction<Any?>) :
            super(repositoryMethod)
    constructor(repositoryMethod: KFunction<Any?>, message: String) :
            super(repositoryMethod, message)
    constructor(repositoryMethod: KFunction<Any?>, message: String, cause: Throwable) :
            super(repositoryMethod, message, cause)
    constructor(repositoryMethod: KFunction<Any?>, cause: Throwable) :
            super(repositoryMethod, cause)
}
