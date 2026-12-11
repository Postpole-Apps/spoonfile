package com.postpole.spoonfile.ui

import androidx.activity.ComponentActivity
import dagger.hilt.android.AndroidEntryPoint

/** Empty Hilt host so tests can compose real screens (and their `hiltViewModel()`s) without the app's UMP / update setup. */
@AndroidEntryPoint
class HiltTestActivity : ComponentActivity()
