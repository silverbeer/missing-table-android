package com.missingtable.scorer.ui.common

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.ui.theme.MtTheme

/** One light and one dark preview. Wrap the content in [PreviewPage]. */
@Preview(name = "Light", widthDp = 360)
@Preview(name = "Dark", widthDp = 360, uiMode = UI_MODE_NIGHT_YES)
annotation class LightDarkPreviews

/** The app's page behind a preview, so contrast looks as it does on a screen. */
@Composable
internal fun PreviewPage(content: @Composable ColumnScope.() -> Unit) {
    MtTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}
