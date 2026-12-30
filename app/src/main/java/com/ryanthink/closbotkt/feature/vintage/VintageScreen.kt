package com.ryanthink.closbotkt.feature.vintage

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalGridApi
import androidx.compose.foundation.layout.Grid
import androidx.compose.foundation.layout.GridFlow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.ryanthink.closbotkt.ui.theme.ClosBotTheme
import timber.log.Timber

@OptIn(ExperimentalGridApi::class)
@Composable
fun VintageScreen(modifier: Modifier = Modifier) {
    Accordion(label = "Vintage Report") {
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
            Text(
                "A cooler year, neither particularly good nor bad. A winegrower's vintage, so always make sure you check the producer"
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun VintageScreenPreview() {
    ClosBotTheme {
        VintageScreen()
    }
}

@Composable
fun Accordion(
    modifier: Modifier = Modifier,
    label: String,
    startsOpen: Boolean = true,
    content: @Composable () -> Unit,
) {
    val expandedState = remember {
        MutableTransitionState(startsOpen).apply {
            targetState = true
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Button(
            onClick = {
                val newVal = !expandedState.currentState
                Timber.i("Button clicked. Current state %s, new state should be %s", expandedState.currentState, newVal)
                expandedState.targetState = !expandedState.targetState
            },
            Modifier.fillMaxWidth(),
        ) {
            Text(label)
        }

        if (expandedState.currentState) {
            content()
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AccordionPreview() {
    ClosBotTheme {
        Accordion(label = "Open Label") {
            Text("Hi, I'm the open accordion content")
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AccordionPreviewClosed() {
    ClosBotTheme {
        Accordion(label = "Closed Label", startsOpen = false) {
            Text("Hi, I'm the closed accordion content")
        }
    }
}
