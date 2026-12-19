package com.example.fragmject.app.pet

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.example.fragmject.app.pet.input.PetInputHub
import com.example.fragmject.app.pet.input.fishPointerObserver
import com.example.fragmject.app.pet.input.rememberPetInputHub
import com.example.fragmject.app.pet.ui.FishPet
import com.example.fragmject.app.pet.ui.FishPetDefaultHeadRadius

/**
 * 漂浮宠物的唯一入口：**触摸观察 + 事件组装 + 装饰层**一次挂到组合根。
 *
 * 调用方只需要把用户配置翻译成参数、把 `content` 入参接到导航返回栈变化上；
 * 观察器挂哪一层、绘制顺序、事件清理、穿越判定都由本组件内部保证，
 * 不需要（也无法）自己拼装 [FishPet] 与 `fishPointerObserver`。
 *
 * ============================ 为什么观察器挂在包裹层 ============================
 * 只有**包裹内容**的容器才在命中链里、且不拦截子节点：父节点收到事件后仍会向下分发，
 * 页面自己的点击/滚动照常工作（观察器用 `PointerEventPass.Initial` 只看不消费）。
 *
 * 反例（踩过）：把观察器挂到与内容**平级**、铺满全屏的兄弟节点上，那个节点会把点击
 * 全部吃掉——Compose 的命中测试不会把事件"共享"给下层兄弟，整页就点不动了。
 *
 * ============================ 为什么装饰层放最后 ============================
 * [FishPet] 是纯绘制层（自身不持有 `pointerInput`），放在内容之后即"画在最上层"，
 * 不会参与命中，也不影响内容的命中优先级。
 *
 * ============================ 关闭时为什么在 onDispose 清理 ============================
 * [PetInputHub] 的寿命长于装饰层（前者随宿主，后者随开关进出组合）。若关闭时不清理，
 * 重新开启的首次组合会把旧事件重放一遍：旧穿越坐标在 `bounds = Size.Zero` 下被夹到左上角。
 *
 * 清理挂在装饰层子树的 `onDispose`，而不是监听 [enabled]：不变量是
 * 「装饰层离开组合 ⇒ 事件已清空」，与**为什么**离开无关。以后若给 [FishPet] 加别的显示条件，
 * 监听 `enabled` 的写法会漏掉那些路径，`onDispose` 不会。
 *
 * @param enabled 用户开关；关闭时不再观察触摸，也不跑帧循环
 * @param sizeScale 头半径倍率（基准 [FishPetDefaultHeadRadius]）
 * @param opacity 整体不透明度 0..1
 * @param speedScale 游动速度倍率
 * @param content 页面内容；入参是「导航返回栈已变化」的信号，接到导航图的对应回调上
 */
@Composable
fun FishPetHost(
    modifier: Modifier = Modifier,
    enabled: Boolean,
    sizeScale: Float = 1f,
    opacity: Float = 1f,
    speedScale: Float = 1f,
    content: @Composable (onRouteChanged: () -> Unit) -> Unit,
) {
    val input = rememberPetInputHub()
    // 回调保持稳定：否则每次宿主重组都会换一个 lambda，让 content 无法跳过重组
    val notifyRouteChanged: () -> Unit = remember(input) {
        { input.notifyRouteChanged() }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .fishPointerObserver(
                enabled = enabled,
                onTap = input::emitTap,
                onSwipe = input::emitSwipe,
            ),
    ) {
        content(notifyRouteChanged)
        // 用户主动关闭才摘掉组件：此时本来就不该有帧循环
        if (enabled) {
            DisposableEffect(Unit) {
                onDispose { input.reset() }
            }
            // 事件状态的读取放在子 composable 里：让点击/划过的重组只到这一层，
            // 不触发宿主（以及 content 里的页面）重组
            FloatingFish(
                input = input,
                sizeScale = sizeScale,
                opacity = opacity,
                speedScale = speedScale,
            )
        }
    }
}

/** 读取事件状态并喂给 [FishPet]；单独一层是为了把重组范围限制在装饰层内。 */
@Composable
private fun FloatingFish(
    input: PetInputHub,
    sizeScale: Float,
    opacity: Float,
    speedScale: Float,
) {
    FishPet(
        headRadius = FishPetDefaultHeadRadius * sizeScale,
        opacity = opacity,
        speedScale = speedScale,
        tap = input.tap,
        swipe = input.swipe,
        teleport = input.teleport,
    )
}
