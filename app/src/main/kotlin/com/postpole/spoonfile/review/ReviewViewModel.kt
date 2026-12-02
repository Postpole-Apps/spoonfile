package com.postpole.spoonfile.review

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Thin UI handle on [ReviewPrompter] for `AppNavHost`. */
@HiltViewModel
class ReviewViewModel @Inject constructor(val prompter: ReviewPrompter) : ViewModel()
