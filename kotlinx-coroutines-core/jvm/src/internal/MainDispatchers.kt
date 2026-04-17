package kotlinx.coroutines.internal

import kotlinx.coroutines.*
import java.util.*

/**
 * Name of the boolean property that enables using of [FastServiceLoader].
 */
private const val FAST_SERVICE_LOADER_PROPERTY_NAME = "kotlinx.coroutines.fast.service.loader"

// Lazy loader for the main dispatcher
internal object MainDispatcherLoader {

    private val FAST_SERVICE_LOADER_ENABLED = systemProp(FAST_SERVICE_LOADER_PROPERTY_NAME, true)

    @JvmField
    val dispatcher: Result<MainCoroutineDispatcher> = runCatching { loadMainDispatcher() }

    private fun loadMainDispatcher(): MainCoroutineDispatcher {
        val factories: List<MainDispatcherFactory>
        val preferredFactory = try {
            factories = if (FAST_SERVICE_LOADER_ENABLED) {
                FastServiceLoader.loadMainDispatcherFactory()
            } else {
                // We are explicitly using the
                // `ServiceLoader.load(MyClass::class.java, MyClass::class.java.classLoader).iterator()`
                // form of the ServiceLoader call to enable R8 optimization when compiled on Android.
                ServiceLoader.load(
                    MainDispatcherFactory::class.java,
                    MainDispatcherFactory::class.java.classLoader
                ).iterator().asSequence().toList()
            }
            factories.maxByOrNull { it.loadPriority }
        } catch (e: Throwable) {
            // Service loading failed for some internal, unpredictable reason.
            // The best we can do is to rethrow the exception, mentioning broadly that it's Dispatchers.Main-related.
            throw IllegalStateException("Failed to load Dispatchers.Main", e)
        }
        check(preferredFactory != null) {
            "Module with the Main dispatcher is missing. " +
                "Add a dependency providing the Main dispatcher, such as 'kotlinx-coroutines-android' " +
                "and ensure it has the same version as 'kotlinx-coroutines-core'"
        }
        return try {
            preferredFactory.createDispatcher(factories)
        } catch (cause: Throwable) {
            val message = buildString {
                append("Module with the Main dispatcher had failed to initialize")
                preferredFactory.hintOnError()?.let {
                    append(". ")
                    append(it)
                }
            }
            throw IllegalStateException(message, cause)
        }

    }
}
