package com.multirecognize.app.ui

import com.multirecognize.app.data.RecognitionResult

/** 主界面识别状态机 */
sealed interface UiState {
    data object Idle : UiState
    data object Recording : UiState
    data object Recognizing : UiState
    data class Success(val result: RecognitionResult) : UiState
    data class Error(val message: String) : UiState
}
