package com.ryanthink.closbotkt.feature.vintage

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalGridApi
import androidx.compose.foundation.layout.Grid
import androidx.compose.foundation.layout.GridFlow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.ryanthink.closbotkt.ui.theme.ClosBotTheme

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
    var expandedState by rememberSaveable { mutableStateOf(startsOpen) }

    Column(modifier = Modifier.fillMaxSize()) {
        Button(
            onClick = {
                expandedState = !expandedState
            },
            Modifier.fillMaxWidth(),
        ) {
            Text(label)
            Icon(
                // TODO need chevron icons
                if (expandedState) Icons.Default.MoreVert else Icons.Default.ArrowDropDown,
                contentDescription = if (expandedState) "Expand" else "Collapse",
            )
        }

        if (expandedState) {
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
