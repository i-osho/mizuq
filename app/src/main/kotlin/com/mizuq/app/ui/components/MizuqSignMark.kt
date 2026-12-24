package com.mizuq.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.mizuq.app.R
import com.mizuq.app.ui.theme.LocalMizuqIsDarkTheme

/**
 * Transparent `水` brand sign (`mizuq-dark-sign.svg` / `mizuq-light-sign.svg`) that blends
 * directly onto the active dark or warm-paper background.
 */
@Composable
fun MizuqSignMark(modifier: Modifier = Modifier) {
    val isDark = LocalMizuqIsDarkTheme.current
    val drawableRes = if (isDark) R.drawable.ic_mizuq_dark_sign else R.drawable.ic_mizuq_light_sign
    Image(
        painter = painterResource(drawableRes),
        contentDescription = "mizuq",
        modifier = modifier,
    )
}
