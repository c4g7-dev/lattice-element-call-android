/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package ui

import base.ComposablePreviewProvider
import base.PaparazziPreviewRule
import base.ScreenshotTest
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.google.testing.junit.testparameterinjector.TestParameterValuesProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview

/**
 * Lattice: renders only the previews of Lattice's own views, to look at them without recording every preview:
 * `./gradlew :tests:uitests:recordPaparazziDebug --tests ui.LatticeRenderTest`. The images have the names the shards give them.
 */
object LatticeRenderPreviews : TestParameterValuesProvider() {
    private val names = listOf(
        "CallTopBarPreview",
        "CallSignalBarsButtonPreview",
        "ElementCallConnectionCardPreview",
        "CallFocusPreview",
        "CallFocusLandscapePreview",
        "ElementCallMinimizedBarPreview",
        "ElementCallScreenShareContentPreview",
        "ElementCallPreferencesContentPreview",
        "ElementCallMoreSheetContentPreview",
        "MicrophoneRefusedDialogPreview",
        "ElementCallScreenPhonePreview",
        "ElementCallScreenPhoneLandscapePreview",
        "ElementCallScreenTabletPreview",
        "ElementCallScreenSplitScreenPreview",
        "ElementCallScreenWatchingPreview",
        "ElementCallScreenTwoSharesPreview",
        "ElementCallShareViewersContentPreview",
        "ElementCallTileVolumeShareContentPreview",
        "PushToTalkButtonPreview",
        "ElementCallScreenPushToTalkPreview",
        "ElementCallScreenPushToTalkLandscapePreview",
        "ElementCallVoiceSettingsPreview",
        "VoiceLevelMeterPreview",
        "ElementCallDeveloperOptionsContentPreview",
    )

    override fun provideValues(context: Context): List<ComposablePreview<AndroidPreviewInfo>> =
        ComposablePreviewProvider.values.map { it.value }.filter { preview -> names.any { preview.methodName == it } }
}

@RunWith(TestParameterInjector::class)
class LatticeRenderTest(
    @TestParameter(valuesProvider = LatticeRenderPreviews::class)
    val preview: ComposablePreview<AndroidPreviewInfo>,
) {
    @get:Rule
    val paparazziRule = PaparazziPreviewRule.createFor(preview, locale = "en")

    @Test
    fun snapshot() {
        ScreenshotTest.runTest(paparazzi = paparazziRule, preview = preview, localeStr = "en")
    }
}
