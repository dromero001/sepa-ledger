package io.github.dromero001.sepaledger.domain

/**
 * The result of an operation that can fail for a business reason.
 *
 * Business rules never throw: a broken rule is a [Failure] carrying a typed error, so callers are forced by the
 * compiler to handle it. Exceptions are kept for bugs and for infrastructure failures.
 */
sealed interface Outcome<out E, out T> {
    data class Success<out T>(
        val value: T,
    ) : Outcome<Nothing, T>

    data class Failure<out E>(
        val error: E,
    ) : Outcome<E, Nothing>
}

fun <T> success(value: T): Outcome<Nothing, T> = Outcome.Success(value)

fun <E> failure(error: E): Outcome<E, Nothing> = Outcome.Failure(error)

inline fun <E, T, R> Outcome<E, T>.map(transform: (T) -> R): Outcome<E, R> =
    when (this) {
        is Outcome.Success -> Outcome.Success(transform(value))
        is Outcome.Failure -> this
    }

inline fun <E, T, R> Outcome<E, T>.flatMap(transform: (T) -> Outcome<E, R>): Outcome<E, R> =
    when (this) {
        is Outcome.Success -> transform(value)
        is Outcome.Failure -> this
    }

inline fun <E, F, T> Outcome<E, T>.mapError(transform: (E) -> F): Outcome<F, T> =
    when (this) {
        is Outcome.Success -> this
        is Outcome.Failure -> Outcome.Failure(transform(error))
    }

/** Returns the value, or the result of [onFailure]; typically used with an early `return` in the caller. */
inline fun <E, T> Outcome<E, T>.getOrElse(onFailure: (E) -> T): T =
    when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> onFailure(error)
    }

fun <E, T> Outcome<E, T>.getOrNull(): T? = (this as? Outcome.Success)?.value
