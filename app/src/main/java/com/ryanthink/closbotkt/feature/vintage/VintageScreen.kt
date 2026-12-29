package com.ryanthink.closbotkt.feature.vintage

import androidx.compose.foundation.layout.ExperimentalGridApi
import androidx.compose.foundation.layout.Grid
import androidx.compose.foundation.layout.GridFlow
import androidx.compose.foundation.layout.GridTrackSize.Companion.Fixed
import androidx.compose.foundation.layout.GridTrackSize.Companion.Percentage
import androidx.compose.foundation.layout.columns
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ryanthink.closbotkt.ui.theme.ClosBotTheme

@OptIn(ExperimentalGridApi::class)
@Composable
fun VintageScreen(modifier: Modifier = Modifier) {
    Grid(
        config = {
            columns(Fixed(120.dp), Percentage(0.33f), Percentage(0.33f), Percentage(0.33f))
            // Rows are implicit
            flow = GridFlow.Row // Default
            gap(4.dp)
        }
    ) {
        Text("Year")
        Text("Reds")
        Text("Whites")
        Text("Notes")

        Text("2024")
        Text("17/20. Aside from the best reds, the full-bodied, fruity reds should be drunk young")
        Text("17.5/20. Better in Yonne, Challonaise, Maconnais")
        Text("A cooler year, neither particularly good nor bad. A winegrower's vintage, so always make sure you check the producer")
    }}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true)
@Composable
private fun VintageScreenPreview() {
    ClosBotTheme {
        VintageScreen()
    }
}
