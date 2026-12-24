package com.pbm.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ExperimentalComposeRuntimeApi
import androidx.compose.runtime.RecomposeScope
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.tooling.CompositionObserver
import androidx.compose.runtime.tooling.ObservableComposition
import androidx.compose.runtime.tooling.setObserver
import java.lang.reflect.Method

/**
 * Counts how often composable functions run (first composition or recomposition), for tests
 * that measure recomposition. Put [Install] first in the content under test; it observes that
 * composition and its subcompositions (lazy list items, navigation destinations, ...).
 *
 * A function is named after the code that entered its recompose scope, as `FileKt.function`
 * (for example `TrackRowKt.TrackRow`). A call that skips (its parameters didn't change) isn't
 * counted. A composable lambda of the app is named `λ` and its class (for example a lazy list's
 * item content, `λ LibraryScreenKt$SongsTab$...$$inlined$itemsIndexed$3`), except the first time it
 * runs, when it counts under the code that invoked it.
 */
@OptIn(ExperimentalComposeRuntimeApi::class)
class CompositionCounter {
    private val counts = HashMap<String, Int>()
    private val walker = StackWalker.getInstance()

    /** The scopes entered and not yet exited, innermost last. */
    private val open = ArrayDeque<OpenScope>()

    /** [name] is null when the scope is only re-reading its states, not running its code. */
    private class OpenScope(val scope: RecomposeScope, var name: String?)

    /** How many times [function] ran since the last [reset]. */
    operator fun get(function: String): Int = counts[function] ?: 0

    fun reset() = counts.clear()

    /** The [limit] functions that ran most often, for reports. */
    fun top(limit: Int = 25): List<Pair<String, Int>> =
        counts.entries.sortedByDescending { it.value }.take(limit).map { it.key to it.value }

    private fun nameOf(scope: RecomposeScope): String {
        val caller = walker.walk { frames ->
            frames.filter { frame ->
                val name = frame.className
                !name.startsWith("androidx.compose.runtime.") && !name.startsWith(CompositionCounter::class.java.name)
            }.findFirst().orElse(null)
        }
        if (caller != null && caller.className.startsWith(APP_PACKAGE)) {
            return caller.className.substringAfterLast('.') + "." + caller.methodName
        }
        // A lambda's scope is started by the runtime; name it after the lambda's class if it has run before.
        lambdaClass(scope)?.let { return "λ " + it.substringAfterLast('.') }
        return caller?.let { it.className.substringAfterLast('.') + "." + it.methodName } ?: "?"
    }

    private val observer = object : CompositionObserver {
        override fun onScopeEnter(scope: RecomposeScope) {
            // The runtime also enters a scope to re-read the states it depends on, without running
            // it, when a derived state it read was recalculated to the same value.
            val rereading = walker.walk { frames ->
                frames.filter { it.className.startsWith("androidx.compose.runtime.") }.findFirst()
                    .map { it.methodName != "enterRecomposeScope" }.orElse(false)
            }
            open.addLast(OpenScope(scope, if (rereading) null else nameOf(scope)))
        }

        override fun onScopeExit(scope: RecomposeScope) {
            val entered = open.removeLastOrNull() ?: return
            val name = entered.name ?: return
            if (!isSkipped(scope)) counts.merge(name, 1, Int::plus)
        }

        // A lambda compiled with invokedynamic has no telling class name; the code running when
        // it reads a state names it instead.
        override fun onReadInScope(scope: RecomposeScope, value: Any) {
            val entered = open.lastOrNull()?.takeIf { it.scope === scope && it.name?.contains("\$\$Lambda") == true } ?: return
            val frame = walker.walk { frames ->
                frames.filter { it.className.startsWith(APP_PACKAGE) && !it.className.startsWith(CompositionCounter::class.java.name) }
                    .findFirst().orElse(null)
            }?.takeUnless { "Test" in it.className } ?: return
            entered.name = "λ " + frame.className.substringAfterLast('.') + "." + frame.methodName
        }

        override fun onBeginComposition(composition: ObservableComposition) = Unit
        override fun onEndComposition(composition: ObservableComposition) = Unit
        override fun onScopeInvalidated(scope: RecomposeScope, value: Any?) = Unit
        override fun onScopeDisposed(scope: RecomposeScope) = Unit
    }

    /** Starts counting for the composition this is composed in and all its subcompositions. */
    @Composable
    fun Install() {
        val composition = currentComposer.composition
        DisposableEffect(composition) {
            val handle = composition.setObserver(observer)
            onDispose { handle?.dispose() }
        }
    }

    /** How many times functions or lambdas whose name matches [filter] ran since the last [reset]. */
    fun sum(filter: (String) -> Boolean): Int = counts.entries.sumOf { if (filter(it.key)) it.value else 0 }

    companion object {
        private const val APP_PACKAGE = "com.pbm."

        /**
         * A list item recomposed by its list (for example because the list's content changed):
         * the lazy list's provider runs again for each such item.
         */
        const val LIST_ITEM = "LazyListItemProviderImpl.Item"

        private val blockField by lazy {
            Class.forName("androidx.compose.runtime.RecomposeScopeImpl").getDeclaredField("block").apply { isAccessible = true }
        }

        /** The class of the app lambda a scope restarts, found through the runtime's restart block. */
        private fun lambdaClass(scope: RecomposeScope): String? {
            val restart = blockField.get(scope) ?: return null
            val lambda = restart.javaClass.declaredFields.firstNotNullOfOrNull { field ->
                field.isAccessible = true
                field.get(restart)?.takeIf { it.javaClass.name == "androidx.compose.runtime.internal.ComposableLambdaImpl" }
            } ?: return null
            val block = lambda.javaClass.getDeclaredField("_block").apply { isAccessible = true }.get(lambda) ?: return null
            return block.javaClass.name.takeIf { it.startsWith(APP_PACKAGE) }
        }

        /**
         * The runtime enters a function's scope before the function decides to skip, and marks the
         * scope as skipped if it did (`RecomposeScopeImpl.skipped`, internal).
         */
        private var skippedGetter: Method? = null

        private fun isSkipped(scope: RecomposeScope): Boolean {
            val getter = skippedGetter ?: scope.javaClass.methods.first { it.name.startsWith("getSkipped") }
                .also { skippedGetter = it }
            return getter.invoke(scope) as Boolean
        }
    }
}
