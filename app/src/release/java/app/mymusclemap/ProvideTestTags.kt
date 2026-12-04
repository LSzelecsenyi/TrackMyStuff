package app.mymusclemap

import androidx.compose.runtime.Composable

/** Release builds do not expose Compose test tags as resource ids. */
@Composable
fun ProvideTestTags(content: @Composable () -> Unit) {
    content()
}
