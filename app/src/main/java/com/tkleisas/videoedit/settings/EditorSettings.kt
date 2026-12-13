package com.tkleisas.videoedit.settings

data class EditorSettings(
    val fullScreen: Boolean = false,
    val keepScreenOn: Boolean = true,
    val haptics: Boolean = true,
    val safeAreaGuides: Boolean = false,
)
