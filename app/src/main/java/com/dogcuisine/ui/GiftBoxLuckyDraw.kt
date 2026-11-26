package com.dogcuisine.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.dogcuisine.R
import com.dogcuisine.data.CategoryEntity
import com.dogcuisine.data.RecipeEntity
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

private const val AUTO_COLLAPSE_DELAY_MS = 3000L
private const val FOOD_START_INTERVAL_MS = 68L
private const val FOOD_INTERVAL_STEP_MS = 14L
private const val FOOD_MAX_INTERVAL_MS = 190L
private const val FOOD_SWITCH_COUNT = 12
private const val POP_FRAME_DURATION_MS = 200L
private const val RESULT_CARD_DELAY_MS = 210L
private const val DIALOG_EXIT_DURATION_MS = 180L

private val FOOD_ICONS = listOf(
    R.drawable.ic_food_bowl,
    R.drawable.ic_food_fish,
    R.drawable.ic_food_shrimp,
    R.drawable.ic_food_egg,
    R.drawable.ic_food_carrot,
    R.drawable.ic_food_broccoli,
    R.drawable.ic_food_drumstick,
    R.drawable.ic_food_restaurant
)

private enum class DrawPhase { Loading, Empty, EmptyScope, Idle, Spinning, Result }

private enum class SurpriseDog { Maltese, Retriever }

private enum class ParticleShape { Star, Dot, Confetti }

private data class BurstParticle(
    val angleDeg: Float,
    val distanceDp: Float,
    val sizeDp: Float,
    val shape: ParticleShape,
    val colorSlot: Int,
    val spinDeg: Float,
    val gravityDp: Float
)

private val BURST_PARTICLES = listOf(
    BurstParticle(-90f, 88f, 11f, ParticleShape.Star, 0, 45f, 12f),
    BurstParticle(-58f, 94f, 9.5f, ParticleShape.Confetti, 1, 140f, 20f),
    BurstParticle(-28f, 86f, 10.5f, ParticleShape.Star, 0, -50f, 16f),
    BurstParticle(2f, 92f, 7.5f, ParticleShape.Dot, 2, 0f, 18f),
    BurstParticle(32f, 82f, 9f, ParticleShape.Confetti, 0, -130f, 24f),
    BurstParticle(68f, 74f, 6.5f, ParticleShape.Dot, 1, 0f, 22f),
    BurstParticle(112f, 74f, 6.5f, ParticleShape.Dot, 0, 0f, 22f),
    BurstParticle(148f, 84f, 9f, ParticleShape.Confetti, 1, 125f, 24f),
    BurstParticle(178f, 92f, 7.5f, ParticleShape.Dot, 2, 0f, 18f),
    BurstParticle(-152f, 88f, 10.5f, ParticleShape.Star, 1, 55f, 16f),
    BurstParticle(-122f, 95f, 9.5f, ParticleShape.Confetti, 0, -145f, 20f),
    BurstParticle(-75f, 64f, 7f, ParticleShape.Dot, 2, 0f, 10f),
    BurstParticle(-42f, 68f, 8.5f, ParticleShape.Star, 1, 35f, 14f),
    BurstParticle(-12f, 66f, 6.5f, ParticleShape.Dot, 0, 0f, 14f),
    BurstParticle(-105f, 64f, 7f, ParticleShape.Dot, 1, 0f, 10f),
    BurstParticle(-138f, 68f, 8.5f, ParticleShape.Star, 0, -35f, 14f),
    BurstParticle(-168f, 66f, 6.5f, ParticleShape.Dot, 2, 0f, 14f),
    BurstParticle(18f, 62f, 8f, ParticleShape.Star, 1, 40f, 16f)
)

/**
 * 首页右下角礼物盒悬浮入口：完整手绘礼盒与贴边半露礼盒两种形态。
 * 展示后 3 秒无相关操作自动贴右边缘收起，点击半露礼盒重新唤起。
 */
@Composable
fun GiftBoxEntry(
    collapsed: Boolean,
    onCollapsedChange: (Boolean) -> Unit,
    isDialogVisible: Boolean,
    onGiftBallClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var interactionTick by remember { mutableIntStateOf(0) }
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        entered = true
    }

    // 仅完整形态且弹窗关闭时计时；点击礼盒/贴边、弹窗开关都会通过 key 变化重置计时
    LaunchedEffect(collapsed, isDialogVisible, interactionTick) {
        if (!collapsed && !isDialogVisible) {
            delay(AUTO_COLLAPSE_DELAY_MS)
            onCollapsedChange(true)
        }
    }

    val enterScaleState = animateFloatAsState(
        targetValue = if (entered) 1f else 0.3f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "giftBallEnterScale"
    )
    val enterAlphaState = animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(280),
        label = "giftBallEnterAlpha"
    )

    Box(modifier = modifier, contentAlignment = Alignment.BottomEnd) {
        AnimatedVisibility(
            visible = !collapsed,
            enter = fadeIn(tween(220)) + slideInHorizontally(tween(320)) { it },
            exit = fadeOut(tween(260)) + slideOutHorizontally(tween(320)) { it }
        ) {
            GiftBall(
                animate = !collapsed && !isDialogVisible,
                enterScaleProvider = { enterScaleState.value },
                enterAlphaProvider = { enterAlphaState.value },
                modifier = Modifier.padding(end = 14.dp, bottom = 14.dp),
                onClick = {
                    // 退出动画期间内容仍在组合，忽略收起途中的点击
                    if (!collapsed) {
                        interactionTick += 1
                        onGiftBallClick()
                    }
                }
            )
        }
        AnimatedVisibility(
            visible = collapsed,
            enter = fadeIn(tween(260)) + slideInHorizontally(tween(320)) { it / 2 },
            exit = fadeOut(tween(220)) + slideOutHorizontally(tween(320)) { it }
        ) {
            EdgeTab(
                animate = collapsed && !isDialogVisible,
                onClick = {
                    if (collapsed) {
                        interactionTick += 1
                        onCollapsedChange(false)
                    }
                }
            )
        }
    }
}

@Composable
private fun GiftBall(
    animate: Boolean,
    enterScaleProvider: () -> Float,
    enterAlphaProvider: () -> Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shadowColor = MaterialTheme.colorScheme.secondary
    val interactionSource = remember { MutableInteractionSource() }
    val breathProgressState: State<Float> = if (animate) {
        val infiniteTransition = rememberInfiniteTransition(label = "giftBallBreath")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "giftBallBreathProgress"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    Box(
        modifier = modifier
            .size(width = 72.dp, height = 76.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // 底部柔和暖棕悬浮投影：在 graphicsLayer 绘制阶段读取动画值，避免每帧触发组合重组
        Canvas(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 2.dp)
                .size(width = 48.dp, height = 12.dp)
                .graphicsLayer {
                    val breath = breathProgressState.value
                    val enterScale = enterScaleProvider()
                    val enterAlpha = enterAlphaProvider()
                    val shadowScale = (1f - 0.12f * breath) * enterScale
                    scaleX = shadowScale
                    scaleY = shadowScale
                    alpha = (0.24f - 0.06f * breath) * enterAlpha
                }
        ) {
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(shadowColor, Color.Transparent),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = size.width / 2f
                )
            )
        }

        Image(
            painter = painterResource(id = R.drawable.ic_gift_box_float),
            contentDescription = stringResource(id = R.string.lucky_draw_gift_ball_desc),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(68.dp)
                .graphicsLayer {
                    val breath = breathProgressState.value
                    val enterScale = enterScaleProvider()
                    val enterAlpha = enterAlphaProvider()
                    val breathScale = 1f + 0.045f * breath
                    scaleX = enterScale * breathScale
                    scaleY = enterScale * breathScale
                    translationY = (-3.5f * breath).dp.toPx()
                    alpha = enterAlpha
                }
        )
    }
}

@Composable
private fun EdgeTab(
    animate: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val alphaState: State<Float> = if (animate) {
        val infiniteTransition = rememberInfiniteTransition(label = "edgeTabBreath")
        infiniteTransition.animateFloat(
            initialValue = 0.72f,
            targetValue = 0.96f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "edgeTabAlpha"
        )
    } else {
        remember { mutableFloatStateOf(0.84f) }
    }
    // 右侧贴边半露礼盒：保持足够触控区（40×64dp），仅露出左侧一半可爱礼盒引导点击唤起
    Box(
        modifier = Modifier
            .padding(bottom = 16.dp)
            .width(40.dp)
            .height(64.dp)
            .clipToBounds()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.CenterEnd
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_gift_box_float),
            contentDescription = stringResource(id = R.string.lucky_draw_edge_tab_desc),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .requiredSize(56.dp)
                .offset(x = 26.dp)
                .graphicsLayer { this.alpha = alphaState.value }
        )
    }
}

/**
 * 盲盒抽奖弹窗：加载 → 空态 / 待开盒 → 蓄力摇晃 + 美食气泡轮播 → 弹开小狗揭晓结果。
 * 每次打开由调用方重新查询菜谱池，弹窗内部不持有数据库引用。
 */
@Composable
fun LuckyDrawDialog(
    loading: Boolean,
    recipes: List<RecipeEntity>,
    categories: List<CategoryEntity>,
    excludedCategoryIds: Set<Long>,
    excludeOrphanCategory: Boolean,
    onToggleCategoryExcluded: (Long) -> Unit,
    onToggleOrphanExcluded: () -> Unit,
    onSelectAllCategories: () -> Unit,
    onDismiss: () -> Unit,
    onViewRecipe: (RecipeEntity) -> Unit
) {
    val recipeSnapshot = recipes.stableSnapshot()
    val categorySnapshot = categories.stableSnapshot()

    val validCategories = remember(categorySnapshot) {
        categorySnapshot.filter { it.id != null }
    }
    val validCategoryIds = remember(validCategories) {
        validCategories.mapNotNull { it.id }.toSet()
    }
    val effectiveExcludedIds = remember(excludedCategoryIds, validCategoryIds) {
        excludedCategoryIds.filterTo(HashSet()) { it in validCategoryIds }
    }
    val countByCategory = remember(recipeSnapshot) {
        recipeSnapshot.groupingBy { it.categoryId }.eachCount()
    }
    val orphanCount = remember(recipeSnapshot, validCategoryIds) {
        recipeSnapshot.count { recipe ->
            val catId = recipe.categoryId
            catId == null || catId !in validCategoryIds
        }
    }
    val effectiveExcludeOrphan = orphanCount > 0 && excludeOrphanCategory
    val hasScopeOptions = validCategories.isNotEmpty() || orphanCount > 0
    val filteredRecipes = remember(recipeSnapshot, validCategoryIds, effectiveExcludedIds, effectiveExcludeOrphan) {
        if (effectiveExcludedIds.isEmpty() && !effectiveExcludeOrphan) {
            recipeSnapshot
        } else {
            recipeSnapshot.filter { recipe ->
                val catId = recipe.categoryId
                if (catId == null || catId !in validCategoryIds) {
                    !effectiveExcludeOrphan
                } else {
                    catId !in effectiveExcludedIds
                }
            }
        }
    }

    var phase by remember { mutableStateOf(DrawPhase.Loading) }
    var scopeExpanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<RecipeEntity?>(null) }
    var avoidRecipeId by remember { mutableStateOf<Long?>(null) }
    var surpriseDog by remember {
        mutableStateOf(if (kotlin.random.Random.nextBoolean()) SurpriseDog.Maltese else SurpriseDog.Retriever)
    }
    var revealSettled by remember { mutableStateOf(false) }
    var spinRound by remember { mutableIntStateOf(0) }
    var iconIndex by remember { mutableIntStateOf(0) }
    var showFoodBubble by remember { mutableStateOf(false) }
    var showResultCard by remember { mutableStateOf(false) }

    LaunchedEffect(loading, recipeSnapshot.isEmpty(), filteredRecipes.isEmpty()) {
        if (loading) {
            phase = DrawPhase.Loading
        } else if (recipeSnapshot.isEmpty()) {
            selected = null
            phase = DrawPhase.Empty
        } else if (filteredRecipes.isEmpty()) {
            if (phase != DrawPhase.Spinning) {
                selected = null
                phase = DrawPhase.EmptyScope
                if (hasScopeOptions) {
                    scopeExpanded = true
                }
            }
        } else if (phase == DrawPhase.Loading || phase == DrawPhase.Empty || phase == DrawPhase.EmptyScope) {
            phase = DrawPhase.Idle
        }
    }

    // 舞台礼盒物理变换状态：由各阶段协程协同驱动，阶段切换时自动取消并无缝接管
    val boxRotation = remember { Animatable(0f) }
    val boxScaleX = remember { Animatable(1f) }
    val boxScaleY = remember { Animatable(1f) }
    val boxOffsetY = remember { Animatable(0f) }
    val glowStrength = remember { Animatable(0.38f) }

    LaunchedEffect(phase, spinRound) {
        when (phase) {
            DrawPhase.Idle -> {
                showFoodBubble = false
                showResultCard = false
                revealSettled = false
                coroutineScope {
                    launch { boxRotation.animateTo(0f, tween(220, easing = FastOutSlowInEasing)) }
                    launch { boxScaleX.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
                    launch { boxScaleY.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
                    launch { boxOffsetY.animateTo(0f, tween(220, easing = FastOutSlowInEasing)) }
                    launch { glowStrength.animateTo(0.38f, tween(260)) }
                }
                // 待机轻盈浮动 + 俏皮微歪头，吸引用户点击开盒
                while (true) {
                    coroutineScope {
                        launch { boxOffsetY.animateTo(-4.5f, tween(950, easing = FastOutSlowInEasing)) }
                        launch { boxScaleX.animateTo(1.03f, tween(950, easing = FastOutSlowInEasing)) }
                        launch { boxScaleY.animateTo(1.03f, tween(950, easing = FastOutSlowInEasing)) }
                        launch { boxRotation.animateTo(2.4f, tween(950, easing = FastOutSlowInEasing)) }
                    }
                    coroutineScope {
                        launch { boxOffsetY.animateTo(0f, tween(950, easing = FastOutSlowInEasing)) }
                        launch { boxScaleX.animateTo(1f, tween(950, easing = FastOutSlowInEasing)) }
                        launch { boxScaleY.animateTo(1f, tween(950, easing = FastOutSlowInEasing)) }
                        launch { boxRotation.animateTo(-2.4f, tween(950, easing = FastOutSlowInEasing)) }
                    }
                }
            }

            DrawPhase.Spinning -> {
                showResultCard = false
                revealSettled = false
                showFoodBubble = true
                // 从待机或上次结果衔接进来时先快速回正，避免跳变
                coroutineScope {
                    launch { boxRotation.animateTo(0f, tween(90, easing = FastOutSlowInEasing)) }
                    launch { boxScaleX.animateTo(1f, tween(90, easing = FastOutSlowInEasing)) }
                    launch { boxScaleY.animateTo(1f, tween(90, easing = FastOutSlowInEasing)) }
                    launch { boxOffsetY.animateTo(0f, tween(90, easing = FastOutSlowInEasing)) }
                }
                coroutineScope {
                    // 子协程 1：美食图标气泡由快到慢闪现，最后在蓄力压扁前收拢退场
                    val foodJob = launch {
                        var interval = FOOD_START_INTERVAL_MS
                        repeat(FOOD_SWITCH_COUNT) {
                            delay(interval)
                            iconIndex = (iconIndex + 1) % FOOD_ICONS.size
                            interval = (interval + FOOD_INTERVAL_STEP_MS).coerceAtMost(FOOD_MAX_INTERVAL_MS)
                        }
                        delay(80L)
                        showFoodBubble = false
                    }

                    // 子协程 2：三段式物理摇晃（热身 → 加速升温 → 向下蓄力压扁准备弹开）
                    val boxJob = launch {
                        // 热身摇摆（3 次）
                        launch { glowStrength.animateTo(0.58f, tween(520)) }
                        repeat(3) {
                            coroutineScope {
                                launch { boxRotation.animateTo(8f, tween(92, easing = FastOutSlowInEasing)) }
                                launch { boxOffsetY.animateTo(-4f, tween(92, easing = FastOutSlowInEasing)) }
                                launch { boxScaleX.animateTo(1.03f, tween(92)) }
                                launch { boxScaleY.animateTo(0.98f, tween(92)) }
                            }
                            coroutineScope {
                                launch { boxRotation.animateTo(-8f, tween(92, easing = FastOutSlowInEasing)) }
                                launch { boxOffsetY.animateTo(-1f, tween(92, easing = FastOutSlowInEasing)) }
                                launch { boxScaleX.animateTo(0.98f, tween(92)) }
                                launch { boxScaleY.animateTo(1.03f, tween(92)) }
                            }
                        }

                        // 高潮加速抖动（5 次）
                        launch { glowStrength.animateTo(0.86f, tween(620)) }
                        repeat(5) {
                            coroutineScope {
                                launch { boxRotation.animateTo(13f, tween(64, easing = FastOutSlowInEasing)) }
                                launch { boxOffsetY.animateTo(-6f, tween(64)) }
                                launch { boxScaleX.animateTo(1.06f, tween(64)) }
                                launch { boxScaleY.animateTo(1.04f, tween(64)) }
                            }
                            coroutineScope {
                                launch { boxRotation.animateTo(-13f, tween(64, easing = FastOutSlowInEasing)) }
                                launch { boxOffsetY.animateTo(-2f, tween(64)) }
                                launch { boxScaleX.animateTo(1.04f, tween(64)) }
                                launch { boxScaleY.animateTo(1.06f, tween(64)) }
                            }
                        }

                        // 终极蓄力下压（回正并压扁，制造“砰”弹开前的张力）
                        coroutineScope {
                            launch { boxRotation.animateTo(0f, tween(130, easing = FastOutSlowInEasing)) }
                            launch { boxScaleX.animateTo(1.18f, tween(230, easing = FastOutSlowInEasing)) }
                            launch { boxScaleY.animateTo(0.79f, tween(230, easing = FastOutSlowInEasing)) }
                            launch { boxOffsetY.animateTo(10f, tween(230, easing = FastOutSlowInEasing)) }
                            launch { glowStrength.animateTo(1f, tween(230)) }
                        }
                    }

                    foodJob.join()
                    boxJob.join()
                }
                delay(55L)
                // 在开箱揭晓瞬间再落定抽中结果与登场小狗，避免“再抽一次”卡片收起动画期间提前剧透
                if (filteredRecipes.isEmpty()) {
                    selected = null
                    phase = if (recipeSnapshot.isEmpty()) DrawPhase.Empty else DrawPhase.EmptyScope
                } else {
                    val pool = avoidRecipeId?.let { prevId ->
                        filteredRecipes.filter { it.id != prevId }.ifEmpty { filteredRecipes }
                    } ?: filteredRecipes
                    if (avoidRecipeId != null) {
                        surpriseDog = if (surpriseDog == SurpriseDog.Maltese) {
                            SurpriseDog.Retriever
                        } else {
                            SurpriseDog.Maltese
                        }
                    }
                    selected = pool.random()
                    phase = DrawPhase.Result
                }
            }

            DrawPhase.Result -> {
                showFoodBubble = false
                revealSettled = false
                // 开箱瞬间：先以顶飞盒盖的 pop 帧冲高拉伸入场，200ms 后无缝落定为欢呼闪金光帧
                boxRotation.snapTo(if (surpriseDog == SurpriseDog.Maltese) -3f else 3f)
                boxScaleX.snapTo(0.86f)
                boxScaleY.snapTo(1.18f)
                boxOffsetY.snapTo(-10f)
                glowStrength.snapTo(1f)

                coroutineScope {
                    launch {
                        boxRotation.animateTo(
                            0f,
                            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                        )
                    }
                    launch {
                        boxScaleX.animateTo(
                            1f,
                            spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
                        )
                    }
                    launch {
                        boxScaleY.animateTo(
                            1f,
                            spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
                        )
                    }
                    launch {
                        boxOffsetY.animateTo(
                            0f,
                            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
                        )
                    }
                    launch {
                        glowStrength.animateTo(0.55f, tween(650, easing = FastOutSlowInEasing))
                    }
                    launch {
                        delay(POP_FRAME_DURATION_MS)
                        revealSettled = true
                    }
                    launch {
                        delay(RESULT_CARD_DELAY_MS)
                        showResultCard = true
                    }
                }

                // 揭晓后保持柔和开心微浮
                while (true) {
                    coroutineScope {
                        launch { boxOffsetY.animateTo(-2.5f, tween(1100, easing = FastOutSlowInEasing)) }
                        launch { boxScaleX.animateTo(1.02f, tween(1100, easing = FastOutSlowInEasing)) }
                        launch { boxScaleY.animateTo(1.02f, tween(1100, easing = FastOutSlowInEasing)) }
                    }
                    coroutineScope {
                        launch { boxOffsetY.animateTo(0f, tween(1100, easing = FastOutSlowInEasing)) }
                        launch { boxScaleX.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
                        launch { boxScaleY.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
                    }
                }
            }

            else -> {
                showFoodBubble = false
                showResultCard = false
            }
        }
    }

    var entered by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        entered = true
    }
    // 先播放出场动画再真正回调 onDismiss，关闭按钮/scrim/系统返回统一收口
    LaunchedEffect(closing) {
        if (closing) {
            delay(DIALOG_EXIT_DURATION_MS)
            onDismiss()
        }
    }
    val requestDismiss: () -> Unit = {
        if (!closing) closing = true
    }

    val startDraw: (avoidPrevious: Boolean) -> Unit = { avoidPrevious ->
        if (!closing && filteredRecipes.isNotEmpty() && phase != DrawPhase.Spinning) {
            scopeExpanded = false
            avoidRecipeId = if (avoidPrevious) selected?.id else null
            iconIndex = (iconIndex + 1) % FOOD_ICONS.size
            spinRound += 1
            phase = DrawPhase.Spinning
        }
    }

    val dialogScaleState = animateFloatAsState(
        targetValue = if (!entered || closing) 0.86f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "luckyDialogScale"
    )
    val dialogAlphaState = animateFloatAsState(
        targetValue = if (!entered || closing) 0f else 1f,
        animationSpec = tween(DIALOG_EXIT_DURATION_MS.toInt()),
        label = "luckyDialogAlpha"
    )

    Dialog(
        onDismissRequest = requestDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // 不再在 Compose 层叠加半透明黑底（否则会与窗口原生 FLAG_DIM_BEHIND 双重压暗，
        // 且受 DialogLayout 避开系统栏限制在顶部产生留白断层）；直接复用系统 Dialog 窗口的
        // 原生全屏压暗，使遮罩深浅与全屏覆盖效果与「我的」页等级弹窗完全一致。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = requestDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 20.dp)
                    .graphicsLayer {
                        val scale = dialogScaleState.value
                        scaleX = scale
                        scaleY = scale
                        alpha = dialogAlphaState.value
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { /* 吞掉 scrim 点击，避免误关闭 */ },
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                                    MaterialTheme.colorScheme.surface,
                                    MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 22.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // 顶栏左右对称预留 36dp，确保标题在窄屏下绝不与关闭按钮重叠
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(modifier = Modifier.size(36.dp))
                            Text(
                                text = stringResource(id = R.string.lucky_draw_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                                    .clickable(onClick = requestDismiss),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_close_gold),
                                    contentDescription = stringResource(id = R.string.lucky_draw_close_desc),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (!loading && recipeSnapshot.isNotEmpty() && hasScopeOptions) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LuckyDrawScopeSection(
                                categories = validCategories,
                                countByCategory = countByCategory,
                                orphanCount = orphanCount,
                                excludedCategoryIds = effectiveExcludedIds,
                                excludeOrphanCategory = effectiveExcludeOrphan,
                                filteredCount = filteredRecipes.size,
                                expanded = scopeExpanded,
                                enabled = phase != DrawPhase.Spinning && !closing,
                                onToggleExpand = { scopeExpanded = !scopeExpanded },
                                onToggleCategory = onToggleCategoryExcluded,
                                onToggleOrphan = onToggleOrphanExcluded,
                                onSelectAll = onSelectAllCategories
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        when (phase) {
                            DrawPhase.Loading -> LoadingContent()
                            DrawPhase.Empty -> EmptyContent()
                            DrawPhase.EmptyScope -> EmptyScopeContent(
                                onSelectAll = {
                                    if (!closing) {
                                        scopeExpanded = false
                                        onSelectAllCategories()
                                    }
                                }
                            )
                            DrawPhase.Idle,
                            DrawPhase.Spinning,
                            DrawPhase.Result -> GiftBoxStage(
                                phase = phase,
                                surpriseDog = surpriseDog,
                                revealSettled = revealSettled,
                                spinRound = spinRound,
                                iconIndex = iconIndex,
                                showFoodBubble = showFoodBubble,
                                showResultCard = showResultCard,
                                selected = selected,
                                rotationProvider = { boxRotation.value },
                                scaleXProvider = { boxScaleX.value },
                                scaleYProvider = { boxScaleY.value },
                                offsetYDpProvider = { boxOffsetY.value },
                                glowStrengthProvider = { glowStrength.value },
                                onSpin = { startDraw(false) },
                                onViewRecipe = { recipe ->
                                    if (!closing) onViewRecipe(recipe)
                                },
                                onDrawAgain = { startDraw(true) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LuckyDrawScopeSection(
    categories: List<CategoryEntity>,
    countByCategory: Map<Long?, Int>,
    orphanCount: Int,
    excludedCategoryIds: Set<Long>,
    excludeOrphanCategory: Boolean,
    filteredCount: Int,
    expanded: Boolean,
    enabled: Boolean,
    onToggleExpand: () -> Unit,
    onToggleCategory: (Long) -> Unit,
    onToggleOrphan: () -> Unit,
    onSelectAll: () -> Unit
) {
    val hasOrphan = orphanCount > 0
    val totalCategories = categories.size + if (hasOrphan) 1 else 0
    val excludedCount = excludedCategoryIds.size + if (hasOrphan && excludeOrphanCategory) 1 else 0
    val selectedCategories = (totalCategories - excludedCount).coerceAtLeast(0)
    val isFiltered = excludedCount > 0
    val accent = colorResource(id = R.color.celebrate_accent)
    val summaryText = if (isFiltered) {
        stringResource(
            id = R.string.lucky_draw_scope_partial_format,
            selectedCategories,
            totalCategories,
            filteredCount
        )
    } else {
        stringResource(
            id = R.string.lucky_draw_scope_all_format,
            filteredCount
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (isFiltered) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
            } else {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (isFiltered) {
                    accent.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                }
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(enabled = enabled, onClick = onToggleExpand)
                .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isFiltered) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isFiltered) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    }
                )
                Text(
                    text = if (expanded) "▴" else "▾",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(180)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180))
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(id = R.string.lucky_draw_scope_panel_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isFiltered) {
                            Text(
                                text = stringResource(id = R.string.lucky_draw_scope_select_all),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = enabled, onClick = onSelectAll)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        } else {
                            Text(
                                text = stringResource(id = R.string.lucky_draw_scope_all_selected),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { category ->
                            val categoryId = category.id ?: return@forEach
                            val selected = categoryId !in excludedCategoryIds
                            val count = countByCategory[categoryId] ?: 0
                            val label = stringResource(
                                id = R.string.lucky_draw_scope_chip_format,
                                category.name.orEmpty(),
                                count
                            )
                            ScopeCategoryChip(
                                label = label,
                                selected = selected,
                                enabled = enabled,
                                onClick = { onToggleCategory(categoryId) }
                            )
                        }
                        if (hasOrphan) {
                            val orphanLabel = stringResource(
                                id = R.string.lucky_draw_scope_chip_format,
                                stringResource(id = R.string.lucky_draw_scope_orphan_label),
                                orphanCount
                            )
                            ScopeCategoryChip(
                                label = orphanLabel,
                                selected = !excludeOrphanCategory,
                                enabled = enabled,
                                onClick = onToggleOrphan
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeCategoryChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            }
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(
            text = if (selected) "✓ $label" else label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

private fun <T> List<T>.stableSnapshot(): List<T> {
    val source: List<T> = this
    return if (this is SnapshotStateList<*>) source.toList() else source
}

@Composable
private fun EmptyScopeContent(
    onSelectAll: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_gift_box_float),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(84.dp)
                .graphicsLayer { alpha = 0.55f }
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(id = R.string.lucky_draw_empty_scope_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(id = R.string.lucky_draw_empty_scope_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onSelectAll,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                text = stringResource(id = R.string.lucky_draw_scope_select_all),
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun LoadingContent() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.secondary,
            strokeWidth = 3.dp,
            modifier = Modifier.size(38.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(id = R.string.lucky_draw_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyContent() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_gift_box_float),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(96.dp)
                .graphicsLayer { alpha = 0.6f }
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(id = R.string.lucky_draw_empty_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(id = R.string.lucky_draw_empty_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun GiftBoxStage(
    phase: DrawPhase,
    surpriseDog: SurpriseDog,
    revealSettled: Boolean,
    spinRound: Int,
    iconIndex: Int,
    showFoodBubble: Boolean,
    showResultCard: Boolean,
    selected: RecipeEntity?,
    rotationProvider: () -> Float,
    scaleXProvider: () -> Float,
    scaleYProvider: () -> Float,
    offsetYDpProvider: () -> Float,
    glowStrengthProvider: () -> Float,
    onSpin: () -> Unit,
    onViewRecipe: (RecipeEntity) -> Unit,
    onDrawAgain: () -> Unit
) {
    val accent = colorResource(id = R.color.celebrate_accent)
    val primary = MaterialTheme.colorScheme.primary
    val shadowColor = MaterialTheme.colorScheme.secondary
    val interactionSource = remember { MutableInteractionSource() }
    val isOpened = phase == DrawPhase.Result
    val stageDrawableRes = when {
        !isOpened -> R.drawable.ic_gift_box_stage_closed
        !revealSettled && surpriseDog == SurpriseDog.Maltese -> R.drawable.ic_gift_box_pop_maltese
        !revealSettled -> R.drawable.ic_gift_box_pop_retriever
        surpriseDog == SurpriseDog.Maltese -> R.drawable.ic_gift_box_open_maltese
        else -> R.drawable.ic_gift_box_open_retriever
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 盲盒核心展示舞台：光晕 + 悬浮阴影 + 像素对齐礼盒/双狗开箱 + 美食轮播气泡 + 开箱礼花
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(206.dp),
            contentAlignment = Alignment.Center
        ) {
            // 1. 暖金径向光晕底座（在绘制阶段读取动画值，避免触发上层重组）
            Canvas(
                modifier = Modifier
                    .size(196.dp)
                    .graphicsLayer {
                        val glowScale = 0.84f + 0.24f * glowStrengthProvider()
                        this.scaleX = glowScale
                        this.scaleY = glowScale
                    }
            ) {
                val glow = glowStrengthProvider()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primary.copy(alpha = 0.62f * glow),
                            accent.copy(alpha = 0.22f * glow),
                            Color.Transparent
                        ),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = size.width / 2f
                    )
                )
            }

            // 2. 礼盒底部接触阴影（精准贴合统一盒底线，随压扁放大、随弹跳收缩）
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .size(width = 112.dp, height = 18.dp)
                    .graphicsLayer {
                        val shadowFactor = (1f + offsetYDpProvider() / 40f).coerceIn(0.68f, 1.24f)
                        this.scaleX = shadowFactor * scaleXProvider().coerceIn(0.85f, 1.18f)
                        this.scaleY = shadowFactor
                        alpha = (0.22f * shadowFactor).coerceIn(0.1f, 0.3f)
                    }
            ) {
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(shadowColor, Color.Transparent),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = size.width / 2f
                    )
                )
            }

            // 3. 开箱瞬间暖金星芒与彩纸爆发（按 spinRound 触发，再抽一次会重新绽放）
            if (isOpened) {
                CelebrationBurst(burstKey = spinRound)
            }

            // 4. 礼盒主体切图：合盖 / 顶飞盒盖 / 小狗欢呼三态同坐标系严格对齐，盒身位置纹丝不动
            Box(
                modifier = Modifier
                    .size(196.dp)
                    .clickable(
                        enabled = phase == DrawPhase.Idle,
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onSpin
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = stageDrawableRes),
                    contentDescription = if (isOpened) {
                        stringResource(id = R.string.lucky_draw_title)
                    } else {
                        stringResource(id = R.string.lucky_draw_box_hint)
                    },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(196.dp)
                        .graphicsLayer {
                            // 支点精准落在统一画布的盒底中心（92% 高度），摇晃与压扁弹起物理重心稳定
                            transformOrigin = TransformOrigin(0.5f, 0.92f)
                            rotationZ = rotationProvider()
                            this.scaleX = scaleXProvider()
                            this.scaleY = scaleYProvider()
                            translationY = offsetYDpProvider().dp.toPx()
                        }
                )
            }

            // 5. 摇晃期上方飘浮的美食轮播气泡（悬停于合盖礼盒正上方，绝不遮挡盒身）
            androidx.compose.animation.AnimatedVisibility(
                visible = showFoodBubble,
                enter = fadeIn(tween(180)) + scaleIn(
                    initialScale = 0.55f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.45f, animationSpec = tween(150)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            ) {
                FoodCarouselBubble(iconIndex = iconIndex)
            }
        }

        // 状态引导提示（待机与摇晃时展示柔和胶囊文案，揭晓后收起给结果卡片留出呼吸感）
        AnimatedVisibility(
            visible = phase == DrawPhase.Idle || phase == DrawPhase.Spinning,
            enter = fadeIn(tween(200)) + expandVertically(tween(200)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(200))
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = stringResource(
                            id = if (phase == DrawPhase.Spinning) {
                                R.string.lucky_draw_spinning_hint
                            } else {
                                R.string.lucky_draw_box_hint
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        // 揭晓结果卡片：开箱小狗弹出后顺滑接棒出现
        AnimatedResultCard(
            visible = isOpened && showResultCard && selected != null,
            recipe = selected,
            onViewRecipe = onViewRecipe,
            onDrawAgain = onDrawAgain
        )
    }
}

@Composable
private fun FoodCarouselBubble(iconIndex: Int) {
    val accent = colorResource(id = R.color.celebrate_accent)
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.55f)),
        shadowElevation = 4.dp,
        modifier = Modifier.size(52.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = iconIndex,
                transitionSpec = {
                    (fadeIn(tween(90)) + scaleIn(initialScale = 0.7f, animationSpec = tween(110)))
                        .togetherWith(fadeOut(tween(75)) + scaleOut(targetScale = 1.15f, animationSpec = tween(85)))
                },
                label = "foodBubbleIcon"
            ) { idx ->
                Icon(
                    painter = painterResource(id = FOOD_ICONS[idx % FOOD_ICONS.size]),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}

@Composable
private fun CelebrationBurst(burstKey: Int) {
    val progress = remember(burstKey) { Animatable(0f) }
    LaunchedEffect(burstKey) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(1150, easing = LinearOutSlowInEasing))
    }

    val accent = colorResource(id = R.color.celebrate_accent)
    val gold = MaterialTheme.colorScheme.primary
    val warmBrown = MaterialTheme.colorScheme.secondary
    val starPath = remember { Path() }

    Canvas(modifier = Modifier.size(216.dp)) {
        val t = progress.value
        val center = Offset(size.width / 2f, size.height / 2f)

        // 1. 中心暖金柔光扩散环（前 65% 时间内迅速扩散淡出）
        if (t < 0.72f) {
            val ringT = (t / 0.72f).coerceIn(0f, 1f)
            val ringAlpha = (1f - ringT) * 0.65f
            val ringRadius = 22.dp.toPx() + 68.dp.toPx() * ringT
            drawCircle(
                color = accent,
                radius = ringRadius,
                center = center,
                alpha = ringAlpha,
                style = Stroke(width = (3.5.dp.toPx() * (1f - ringT * 0.65f)).coerceAtLeast(1f))
            )
        }

        // 2. 四角星芒 + 彩珠 + 旋转小彩纸（带柔和重力下坠与平滑淡出）
        val alpha = when {
            t < 0.12f -> t / 0.12f
            t > 0.62f -> ((1f - t) / 0.38f).coerceIn(0f, 1f)
            else -> 1f
        }
        if (alpha <= 0.01f) return@Canvas

        // easeOutCubic 爆发位移曲线
        val eased = 1f - (1f - t) * (1f - t) * (1f - t)

        BURST_PARTICLES.forEach { p ->
            val rad = Math.toRadians(p.angleDeg.toDouble())
            val distPx = p.distanceDp.dp.toPx() * eased
            val gravityPx = p.gravityDp.dp.toPx() * t * t
            val pos = Offset(
                x = center.x + (distPx * cos(rad)).toFloat(),
                y = center.y + (distPx * sin(rad)).toFloat() + gravityPx
            )
            val color = when (p.colorSlot) {
                0 -> accent
                1 -> gold
                else -> warmBrown.copy(alpha = 0.72f)
            }
            val scale = (1f - 0.35f * t).coerceAtLeast(0.45f)
            val sizePx = p.sizeDp.dp.toPx() * scale

            when (p.shape) {
                ParticleShape.Dot -> {
                    drawCircle(
                        color = color,
                        radius = sizePx * 0.45f,
                        center = pos,
                        alpha = alpha
                    )
                }
                ParticleShape.Star -> {
                    rotate(degrees = p.spinDeg * t, pivot = pos) {
                        drawFourPointStar(
                            path = starPath,
                            center = pos,
                            outerRadius = sizePx * 0.62f,
                            innerRadius = sizePx * 0.24f,
                            color = color,
                            alpha = alpha
                        )
                    }
                }
                ParticleShape.Confetti -> {
                    rotate(degrees = p.spinDeg * t, pivot = pos) {
                        val w = sizePx * 0.9f
                        val h = sizePx * 0.48f
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(pos.x - w / 2f, pos.y - h / 2f),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                            alpha = alpha
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawFourPointStar(
    path: Path,
    center: Offset,
    outerRadius: Float,
    innerRadius: Float,
    color: Color,
    alpha: Float
) {
    path.reset()
    path.moveTo(center.x, center.y - outerRadius)
    path.lineTo(center.x + innerRadius, center.y - innerRadius)
    path.lineTo(center.x + outerRadius, center.y)
    path.lineTo(center.x + innerRadius, center.y + innerRadius)
    path.lineTo(center.x, center.y + outerRadius)
    path.lineTo(center.x - innerRadius, center.y + innerRadius)
    path.lineTo(center.x - outerRadius, center.y)
    path.lineTo(center.x - innerRadius, center.y - innerRadius)
    path.close()
    drawPath(path = path, color = color, alpha = alpha)
}

@Composable
private fun AnimatedResultCard(
    visible: Boolean,
    recipe: RecipeEntity?,
    onViewRecipe: (RecipeEntity) -> Unit,
    onDrawAgain: () -> Unit
) {
    AnimatedVisibility(
        visible = visible && recipe != null,
        enter = fadeIn(tween(240)) +
            expandVertically(tween(280, easing = FastOutSlowInEasing)) +
            scaleIn(initialScale = 0.94f, animationSpec = tween(260, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(140)) + shrinkVertically(tween(180))
    ) {
        if (recipe == null) return@AnimatedVisibility
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.height(10.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RecipeCover(
                            imagePath = recipe.coverImagePath,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(id = R.string.lucky_draw_result_format, recipe.name.orEmpty()),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDrawAgain,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary)
                        ) {
                            Text(
                                text = stringResource(id = R.string.lucky_draw_draw_again),
                                maxLines = 1
                            )
                        }
                        Button(
                            onClick = { onViewRecipe(recipe) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            )
                        ) {
                            Text(
                                text = stringResource(id = R.string.lucky_draw_view_recipe),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeCover(
    imagePath: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fallbackPainter = painterResource(id = R.drawable.ic_launcher_foreground)
    val model = remember(imagePath) {
        imagePath
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.exists() }
    }
    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(model)
            .crossfade(true)
            .build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        placeholder = fallbackPainter,
        error = fallbackPainter,
        fallback = fallbackPainter,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant)
    )
}
