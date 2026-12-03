package ru.tinyops.android.multiverse.core.database

internal suspend inline fun <reified T : Throwable> expectFailure(block: suspend () -> Unit): T {
    var caught: Throwable? = null
    try {
        block()
    } catch (error: Throwable) {
        caught = error
    }
    val failure = caught ?: throw AssertionError("expected ${T::class.java.simpleName}")
    if (failure is T) {
        return failure
    }
    throw failure
}
