package com.bailan.islandright.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.defaultTextStyles

@Composable
fun IslandRightTheme(content: @Composable () -> Unit) {
    val controller = remember {
        ThemeController(colorSchemeMode = ColorSchemeMode.System)
    }
    val systemTextStyles = rememberSystemTextStyles()
    MiuixTheme(
        controller = controller,
        textStyles = systemTextStyles,
        content = content,
    )
}

/**
 * Keeps Miuix's built-in sizes and weights but pins every text style to the
 * platform's default font family, i.e. whatever font the system (Xiaomi theme)
 * currently uses. The app does not bundle or ship a font.
 */
@Composable
private fun rememberSystemTextStyles(): TextStyles {
    val defaults = remember { defaultTextStyles() }
    return remember(defaults) {
        defaults.copy(
            main = defaults.main.copy(fontFamily = FontFamily.Default),
            paragraph = defaults.paragraph.copy(fontFamily = FontFamily.Default),
            body1 = defaults.body1.copy(fontFamily = FontFamily.Default),
            body2 = defaults.body2.copy(fontFamily = FontFamily.Default),
            button = defaults.button.copy(fontFamily = FontFamily.Default),
            footnote1 = defaults.footnote1.copy(fontFamily = FontFamily.Default),
            footnote2 = defaults.footnote2.copy(fontFamily = FontFamily.Default),
            headline1 = defaults.headline1.copy(fontFamily = FontFamily.Default),
            headline2 = defaults.headline2.copy(fontFamily = FontFamily.Default),
            subtitle = defaults.subtitle.copy(fontFamily = FontFamily.Default),
            title1 = defaults.title1.copy(fontFamily = FontFamily.Default),
            title2 = defaults.title2.copy(fontFamily = FontFamily.Default),
            title3 = defaults.title3.copy(fontFamily = FontFamily.Default),
            title4 = defaults.title4.copy(fontFamily = FontFamily.Default),
        )
    }
}
