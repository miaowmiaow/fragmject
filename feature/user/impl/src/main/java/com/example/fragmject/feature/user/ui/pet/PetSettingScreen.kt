package com.example.fragmject.feature.user.ui.pet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fragmject.core.designsystem.AppTheme
import com.example.fragmject.core.domain.pet.PetSettings
import com.example.fragmject.core.navigation.runtime.LocalOnNavigateUp
import com.example.fragmject.core.ui.components.TitleBar
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.ui.res.stringResource
import com.example.fragmject.feature.user.impl.R

/**
 * 漂浮宠物配置页：开关 + 透明度 / 大小 / 游动速度三个滑杆。
 *
 * ============================ 为什么没有预览框 ============================
 * 不需要：宠物本身就被 `:app` 挂在组合根、浮在本页之上，改完参数松手后
 * **屏幕上那只就是实时预览**。再放一个预览框反而会在同一屏出现两条鱼。
 *
 * ============================ 写入时机 ============================
 * 滑杆只在**松手时**落库（`onValueChangeFinished`），拖动过程中只改本地状态。
 * 否则一次拖动会写几十次 KV，每次写入又经 Room Flow 回推、触发重组，滑杆会发涩。
 */
@Composable
fun PetSettingScreen(
    viewModel: PetSettingViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val onNavigateUp = LocalOnNavigateUp.current

    Scaffold(
        topBar = {
            TitleBar(
                title = stringResource(R.string.user_pet_entry),
                onNavigateUp = onNavigateUp,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            PetSwitchRow(
                label = stringResource(R.string.user_pet_show),
                checked = settings.enabled,
                onCheckedChange = viewModel::setEnabled,
            )
            HorizontalDivider()

            PetSliderRow(
                label = stringResource(R.string.user_pet_opacity),
                value = settings.opacity,
                valueRange = PetSettings.MIN_OPACITY..PetSettings.MAX_OPACITY,
                display = "${(settings.opacity * 100).roundToInt()}%",
                onCommit = viewModel::setOpacity,
            )
            HorizontalDivider()

            PetSliderRow(
                label = stringResource(R.string.user_pet_size),
                value = settings.sizeScale,
                valueRange = PetSettings.MIN_SIZE_SCALE..PetSettings.MAX_SIZE_SCALE,
                display = formatScale(settings.sizeScale),
                onCommit = viewModel::setSizeScale,
            )
            HorizontalDivider()

            PetSliderRow(
                label = stringResource(R.string.user_pet_speed),
                value = settings.speedScale,
                valueRange = PetSettings.MIN_SPEED_SCALE..PetSettings.MAX_SPEED_SCALE,
                display = formatScale(settings.speedScale),
                onCommit = viewModel::setSpeedScale,
            )

            Text(
                text = stringResource(R.string.user_pet_note),
                modifier = Modifier.padding(horizontal = 25.dp, vertical = 16.dp),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )
        }
    }
}

@Composable
private fun PetSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .fillMaxWidth()
            .height(45.dp)
            .padding(horizontal = 25.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, modifier = Modifier.weight(1f), fontSize = 13.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * 带本地拖动态的滑杆。
 *
 * stateful 的 [SliderState] 以 (value, valueRange) 为 remember key：拖动中外部值不变，
 * 本地 state 随手指更新；松手提交后外部值回流，重建 state 把本地值对齐一次
 * （防止提交被夹紧后显示与库内不一致）。
 */
@Composable
private fun PetSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    display: String,
    onCommit: (Float) -> Unit,
) {
    val state = remember(value, valueRange) {
        SliderState(value = value, trackRange = valueRange)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 25.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, modifier = Modifier.weight(1f), fontSize = 13.sp)
            Text(text = display, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            state = state,
            onValueChange = { state.value = it },
            onValueChangeFinished = { onCommit(state.value) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 显示成 `×1.2` 这类倍率，避免把 0.6~1.8 的裸浮点直接怼给用户。
 *
 * 显式传 [Locale.ROOT]：默认 locale 在阿拉伯语等环境会用不同数字字形，倍率显示会跳变。
 */
private fun formatScale(scale: Float): String = "×%.1f".format(Locale.ROOT, scale)

@Preview(showBackground = true, backgroundColor = 0xFFF0F0F0)
@Composable
fun PetSettingScreenPreview() {
    AppTheme { PetSettingScreen() }
}
