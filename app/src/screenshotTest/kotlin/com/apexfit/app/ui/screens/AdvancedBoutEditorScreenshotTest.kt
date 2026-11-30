package com.apexfit.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.apexfit.app.data.ActiveSet
import com.apexfit.app.ui.theme.ApexFitTheme
import com.apexfit.app.utils.*

@PreviewTest
@Preview(widthDp = 390, heightDp = 884, locale = "en-US")
@Composable
fun AdvancedDropBoutCorrection() {
    val details = AdvancedSetDetails(AdvancedSetKind.DROP, SetOutcome.NOT_FAILURE,
        listOf(SetContinuation(15.0, 6, 0, SetOutcome.UNKNOWN),
            SetContinuation(10.0, 5, 5, SetOutcome.NOT_FAILURE)))
    val set = ActiveSet(1, 20.0, 10, completed = true,
        advancedDetails = AdvancedSets.encode(20.0, details))
    ApexFitTheme {
        AdvancedBoutEditor(set, onDismiss = {}, onSave = { _, _, _ -> }, correcting = true)
    }
}

@PreviewTest
@Preview(widthDp = 360, heightDp = 800, locale = "en-US", fontScale = 1.3f)
@Composable
fun AdvancedRestPauseCorrectionError() {
    val details = AdvancedSetDetails(AdvancedSetKind.REST_PAUSE, SetOutcome.UNKNOWN,
        listOf(SetContinuation(20.0, 3, 20, SetOutcome.NOT_FAILURE)))
    val set = ActiveSet(1, 20.0 * AppConstants.KG_TO_LBS, 10, completed = true,
        weightUnit = "lbs", advancedDetails = AdvancedSets.encode(20.0, details))
    ApexFitTheme {
        AdvancedBoutEditor(set, onDismiss = {}, onSave = { _, _, _ -> }, correcting = true,
            error = "Correction could not be saved. Your previous bout is unchanged.")
    }
}
