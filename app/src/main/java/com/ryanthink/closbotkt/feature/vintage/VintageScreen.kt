package com.ryanthink.closbotkt.feature.vintage

import androidx.compose.foundation.layout.ExperimentalGridApi
import androidx.compose.foundation.layout.Grid
import androidx.compose.foundation.layout.GridFlow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.ryanthink.closbotkt.ui.theme.ClosBotTheme

@OptIn(ExperimentalGridApi::class)
@Composable
fun VintageScreen(modifier: Modifier = Modifier) {
    Grid(
        config = {
            column(100.dp)
            column(1.fr)
            column(1.fr)
            column(2.fr)
            flow = GridFlow.Row
            gap(4.dp)
        }
    ) {
        Text("Year", fontSize = 6.em)
        Text("Reds", fontSize = 6.em)
        Text("Whites", fontSize = 6.em)
        Text("Notes", fontSize = 6.em)

        Text("2024")
        Text("17/20. Aside from the best reds, the full-bodied, fruity reds should be drunk young")
        Text("17.5/20. Better in Yonne, Challonaise, Maconnais")
        Text("A cooler year, neither particularly good nor bad. A winegrower's vintage, so always make sure you check the producer")
    }}

@Preview(showBackground = true)
@Composable
private fun VintageScreenPreview() {
    ClosBotTheme {
        VintageScreen()
    }
}
