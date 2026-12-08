package dev.wearcodec.poc

import android.os.RemoteException
import android.util.Log
import java.lang.reflect.InvocationTargetException

internal object LogBook {
    private const val TAG = "WearCodecPoC"
    private val address = Regex("(?i)(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}")

    fun info(message: String) {
        write(Log.INFO, message)
    }

    private fun write(priority: Int, message: String) {
        // Keep long Binder traces and capability lists inside logcat's per-entry size limit.
        address.replace(message, "[device]").chunked(900).forEach { Log.println(priority, TAG, it) }
    }

    fun failure(operation: String, error: Throwable): String {
        val cause = if (error is InvocationTargetException) error.targetException else error
        val kind = when (cause) {
            is SecurityException -> "permission denied"
            is NoSuchMethodException -> "method absent or hidden by Android"
            is IllegalAccessException -> "method inaccessible"
            is RemoteException -> "Binder failure"
            is LinkageError -> "incompatible framework"
            else -> cause.javaClass.simpleName
        }
        val detail = address.replace("$operation — $kind (${cause.javaClass.simpleName}): ${cause.message}", "[device]")
        write(Log.ERROR, detail + "\n" + error.stackTraceToString())
        return detail
    }
}

internal fun <T> probe(operation: String, block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (error: Exception) {
        Result.failure(IllegalStateException(LogBook.failure(operation, error), error))
    } catch (error: LinkageError) {
        Result.failure(IllegalStateException(LogBook.failure(operation, error), error))
    }
