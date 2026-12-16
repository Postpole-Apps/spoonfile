package com.postpole.spoonfile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/** Width, in dp, from which tablet / landscape layouts apply. Narrower screens keep the phone layout. */
internal const val WIDE_LAYOUT_MIN_DP = 600

/** True when the window is at least [WIDE_LAYOUT_MIN_DP] wide. Follows rotation and window resizing. */
@Composable
internal fun isWideLayout(): Boolean = LocalConfiguration.current.screenWidthDp >= WIDE_LAYOUT_MIN_DP
