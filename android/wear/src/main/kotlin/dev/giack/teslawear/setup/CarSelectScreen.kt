package dev.giack.teslawear.setup

import android.app.Application
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.giack.teslawear.R
import dev.giack.teslawear.core.fleet.FleetResult
import dev.giack.teslawear.graph
import dev.giack.teslawear.ui.UiText
import dev.giack.teslawear.ui.string
import dev.giack.teslawear.ui.text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** One row in the car list. [vin] is not drawn. */
data class CarChoice(val vin: String, val name: String, val active: Boolean)

data class CarSelectUi(
    val cars: List<CarChoice> = emptyList(),
    val busy: Boolean = false,
    val message: UiText? = null,
)

class CarSelectViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph
    private val _ui = MutableStateFlow(CarSelectUi(cars = choices()))
    val ui: StateFlow<CarSelectUi> = _ui

    init {
        refresh()
    }

    /** Reads the account list when Fleet mode is signed in. The list does not wake a car. */
    fun refresh() {
        val api = graph.provisioned()?.fleet?.takeIf { it.tokens.hasTokens }?.fleetApi
        if (api == null) {
            _ui.value = CarSelectUi(cars = choices())
            return
        }
        _ui.value = _ui.value.copy(busy = true, cars = choices())
        viewModelScope.launch {
            val message = try {
                when (val listed = api.listVehicles()) {
                    is FleetResult.Ok -> {
                        graph.setup.mergeFleetList(listed.value)
                        graph.namesAttempted = true
                        null
                    }
                    else -> text(R.string.car_select_failed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                text(R.string.car_select_failed)
            }
            _ui.value = CarSelectUi(cars = choices(), message = message)
        }
    }

    /**
     * Makes [vin] the active car and shows the snapshot already stored for it.
     * Returns that snapshot's presence only so the caller can redraw Home. No Fleet call.
     */
    fun select(vin: String, onSelected: () -> Unit) {
        if (_ui.value.busy) return
        viewModelScope.launch {
            graph.activateCar(vin)
            _ui.value = _ui.value.copy(cars = choices())
            onSelected()
        }
    }

    private fun choices(): List<CarChoice> {
        val state = graph.setup.state
        val unnamed = getApplication<Application>().getString(R.string.car_unnamed)
        return state.cars.mapNotNull { car ->
            val vin = car.car.vin ?: return@mapNotNull null
            CarChoice(vin, car.displayName.trim().ifEmpty { unnamed }, car.car.localName == state.activeLocalName)
        }
    }
}

@Composable
fun CarSelectScreen(vm: CarSelectViewModel = viewModel(), onSelected: () -> Unit = {}) {
    val ui by vm.ui.collectAsState()
    CarSelectContent(ui.cars, ui.message, onSelect = { vm.select(it, onSelected) })
}

/** The list a screenshot can draw without a view model or a network. */
@Composable
fun CarSelectContent(cars: List<CarChoice>, message: UiText? = null, onSelect: (String) -> Unit = {}) {
    val state = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                Text(
                    stringResource(R.string.car_select_title),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                )
            }
            if (cars.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.car_select_empty),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            cars.forEach { car ->
                item {
                    Button(
                        onClick = { onSelect(car.vin) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    ) {
                        Text(
                            if (car.active) stringResource(R.string.car_select_active, car.name) else car.name,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.car_select_cached),
                    textAlign = TextAlign.Center,
                    fontSize = 11.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
            }
            message?.let { item { Text(it.string(), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) } }
        }
    }
}
