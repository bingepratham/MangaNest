package com.example.manhwanest.scrapers

/** Lazy provider holder so unused sources are not initialized unnecessarily. */
class ParserEntry<T : BaseParser>(
    val displayName: String,
    factory: () -> T
) {
    private val delegate = lazy(LazyThreadSafetyMode.SYNCHRONIZED, factory)
    val parser: T get() = delegate.value
    internal fun clearStatusIfInitialized() {
        if (delegate.isInitialized()) delegate.value.setUserText("")
    }
}

abstract class BaseSources<T : BaseParser> {
    abstract val sources: List<ParserEntry<T>>
    val names: List<String> get() = sources.map { it.displayName }

    operator fun get(index: Int): T = sources.getOrNull(index)?.parser
        ?: sources.firstOrNull()?.parser
        ?: error("No scraper sources have been registered")

    fun flushText() = sources.forEach { it.clearStatusIfInitialized() }
}
