package com.dogcuisine.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.dogcuisine.App
import com.dogcuisine.R
import com.dogcuisine.data.CategoryDao
import com.dogcuisine.data.RecipeDao
import com.dogcuisine.data.RecipeEntity
import com.dogcuisine.data.StepItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.lang.reflect.Type
import java.util.concurrent.ExecutorService

class RecipeDetailActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_RECIPE_ID = "recipe_id"
        private const val RATING_DEBOUNCE_MS = 800L

        fun createIntent(context: Context, recipeId: Long): Intent {
            return Intent(context, RecipeDetailActivity::class.java)
                .putExtra(EXTRA_RECIPE_ID, recipeId)
        }
    }

    private lateinit var ioExecutor: ExecutorService

    private val mainHandler = Handler(Looper.getMainLooper())
    private val gson = Gson()
    private val steps = mutableStateListOf<StepItem>()

    private var recipeId: Long = -1L
    private var recipeName by mutableStateOf("")
    private var categoryName by mutableStateOf("")
    private var coverImagePath by mutableStateOf<String?>(null)
    private var ingredient by mutableStateOf(StepItem())
    private var isFavorite by mutableStateOf(false)
    private var rating by mutableStateOf(0)
    private var isRatingSaving by mutableStateOf(false)
    private var previewImagePath by mutableStateOf<String?>(null)
    private var saveImagePath by mutableStateOf<String?>(null)
    private var pendingRatingSave: Runnable? = null
    private var pendingRating: Int? = null
    /** 数据库写入进行中；期间禁止改评分，防止并发写 */
    private var ratingSaveInFlight by mutableStateOf(false)
    private var persistedRating = 0

    /**
     * 每次从 App 取最新 DAO，避免 WebDAV/恢复等路径 reload 数据库后仍持有已关闭连接。
     */
    private fun recipeDao(): RecipeDao = App.getInstance().getDatabase().recipeDao()

    private fun categoryDao(): CategoryDao = App.getInstance().getDatabase().categoryDao()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ComposeSystemBarDelegate.install(this)

        val app = App.getInstance()
        ioExecutor = app.ioExecutor()

        recipeId = intent.getLongExtra(EXTRA_RECIPE_ID, -1L)
        if (recipeId <= 0L) {
            Toast.makeText(this, getString(R.string.recipe_invalid_toast), Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setContent {
            DogCuisineTheme {
                RecipeDetailScreen(
                    recipeName = recipeName,
                    categoryName = categoryName,
                    coverImagePath = coverImagePath,
                    ingredient = ingredient,
                    steps = steps,
                    isFavorite = isFavorite,
                    rating = rating,
                    isRatingSaving = isRatingSaving,
                    ratingInteractionEnabled = !ratingSaveInFlight,
                    onBack = { finish() },
                    onToggleFavorite = { toggleFavorite() },
                    onRatingChange = { updateRating(it) },
                    onEdit = { openEditPage() },
                    onImageClick = { path -> previewImagePath = path },
                    onImageLongClick = { path -> saveImagePath = path }
                )

                val path = previewImagePath
                if (!path.isNullOrEmpty()) {
                    ImagePreviewDialog(imagePath = path, onDismiss = { previewImagePath = null })
                }

                val savePath = saveImagePath
                if (!savePath.isNullOrEmpty()) {
                    AppAlertDialog(
                        onDismissRequest = { saveImagePath = null },
                        title = getString(R.string.save_image_title),
                        message = getString(R.string.save_image_message),
                        confirmText = getString(R.string.common_confirm),
                        dismissText = getString(R.string.common_cancel),
                        onConfirm = {
                            saveImagePath = null
                            saveImageToGallery(savePath)
                        },
                        onDismiss = { saveImagePath = null }
                    )
                }
            }
        }

        loadRecipe()
    }

    override fun onResume() {
        super.onResume()
        if (recipeId > 0L) {
            loadRecipe()
        }
    }

    override fun onPause() {
        flushPendingRatingSave()
        super.onPause()
    }

    override fun onDestroy() {
        pendingRatingSave?.let { mainHandler.removeCallbacks(it) }
        pendingRatingSave = null
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
    }

    private fun loadRecipe() {
        ioExecutor.execute {
            val entity = recipeDao().getById(recipeId)
            val category = if (entity?.categoryId != null) {
                categoryDao().getById(entity.categoryId!!)
            } else {
                null
            }
            runOnUiThread {
                if (entity == null) {
                    Toast.makeText(this, getString(R.string.recipe_not_found_toast), Toast.LENGTH_SHORT).show()
                    finish()
                    return@runOnUiThread
                }
                bindRecipe(entity, category?.name)
            }
        }
    }

    private fun bindRecipe(entity: RecipeEntity, category: String?) {
        recipeName = entity.name ?: ""
        categoryName = if (category.isNullOrEmpty()) getString(R.string.category_default) else category
        coverImagePath = entity.coverImagePath
        isFavorite = entity.isFavorite == 1
        persistedRating = entity.rating
        if (pendingRating == null && !ratingSaveInFlight) {
            rating = entity.rating
        }
        ingredient = parseIngredient(entity.ingredientJson)
        steps.clear()
        steps.addAll(parseSteps(entity.stepsJson))
    }

    private fun toggleFavorite() {
        if (recipeId <= 0L) return
        val next = if (isFavorite) 0 else 1
        ioExecutor.execute {
            recipeDao().updateFavorite(recipeId, next)
            runOnUiThread {
                App.getInstance().requestAutoWebDavUploadIfConfigured()
                if (isFinishing || isDestroyed) return@runOnUiThread
                isFavorite = next == 1
                setResult(RESULT_OK)
            }
        }
    }

    private fun updateRating(score: Int) {
        if (recipeId <= 0L) return
        // 数据库写入进行中时忽略新点击，避免并发写与自动同步竞态
        if (ratingSaveInFlight) return
        val next = if (rating == score) 0 else score.coerceIn(1, 5)
        rating = next
        pendingRating = next
        // 点击后立刻展示 loading，直到最终落库完成
        isRatingSaving = true
        pendingRatingSave?.let { mainHandler.removeCallbacks(it) }
        pendingRatingSave = Runnable {
            pendingRatingSave = null
            savePendingRating()
        }
        mainHandler.postDelayed(pendingRatingSave!!, RATING_DEBOUNCE_MS)
    }

    private fun flushPendingRatingSave() {
        if (pendingRating == null) return
        pendingRatingSave?.let { mainHandler.removeCallbacks(it) }
        pendingRatingSave = null
        savePendingRating()
    }

    private fun savePendingRating() {
        if (ratingSaveInFlight) return
        val next = pendingRating ?: return
        if (next == persistedRating) {
            pendingRating = null
            isRatingSaving = false
            return
        }
        ratingSaveInFlight = true
        isRatingSaving = true
        val targetRecipeId = recipeId
        ioExecutor.execute {
            try {
                // 每次写入都取最新 Room 实例，避免持有已 close 的 DAO
                recipeDao().updateRating(targetRecipeId, next)
                runOnUiThread {
                    // 无论 Activity 是否销毁，都先复位写锁并触发自动同步，避免改评分后秒退漏传
                    ratingSaveInFlight = false
                    App.getInstance().requestAutoWebDavUploadIfConfigured()
                    if (isDestroyed) {
                        isRatingSaving = false
                        return@runOnUiThread
                    }
                    persistedRating = next
                    if (pendingRating == next) {
                        pendingRating = null
                    }
                    setResult(RESULT_OK)
                    if (pendingRating != null && pendingRating != persistedRating) {
                        // 还有更新的评分待写，继续串行落库
                        savePendingRating()
                    } else {
                        isRatingSaving = false
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                runOnUiThread {
                    ratingSaveInFlight = false
                    isRatingSaving = false
                    if (isDestroyed) return@runOnUiThread
                    // 失败时回滚 UI 到已持久化值，避免显示与库不一致
                    rating = persistedRating
                    pendingRating = null
                    Toast.makeText(
                        this,
                        getString(R.string.recipe_rating_save_failed_toast, e.message ?: "未知错误"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun openEditPage() {
        startActivity(AddRecipeActivity.createIntent(this, recipeId))
    }

    private fun saveImageToGallery(imagePath: String) {
        ioExecutor.execute {
            try {
                val sourceFile = File(imagePath)
                if (!sourceFile.exists()) {
                    runOnUiThread {
                        Toast.makeText(this, getString(R.string.save_image_failed_toast, "文件不存在"), Toast.LENGTH_SHORT).show()
                    }
                    return@execute
                }
                val resolver = applicationContext.contentResolver
                val mimeType = when (sourceFile.extension.lowercase()) {
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    else -> "image/jpeg"
                }
                val contentValues = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, sourceFile.name)
                    put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DogCuisine")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { output ->
                        sourceFile.inputStream().use { input -> input.copyTo(output) }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        contentValues.clear()
                        contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, contentValues, null, null)
                    }
                    runOnUiThread {
                        Toast.makeText(this, getString(R.string.save_image_success_toast), Toast.LENGTH_SHORT).show()
                    }
                } else {
                    runOnUiThread {
                        Toast.makeText(this, getString(R.string.save_image_failed_toast, "无法创建文件"), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.save_image_failed_toast, e.message ?: "未知错误"), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun parseSteps(json: String?): List<StepItem> {
        if (json.isNullOrEmpty()) return emptyList()
        return try {
            val type: Type = object : TypeToken<List<StepItem>>() {}.type
            gson.fromJson<List<StepItem>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseIngredient(json: String?): StepItem {
        if (json.isNullOrEmpty()) return StepItem()
        return try {
            gson.fromJson(json, StepItem::class.java) ?: StepItem()
        } catch (_: Exception) {
            StepItem()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipeDetailScreen(
    recipeName: String,
    categoryName: String,
    coverImagePath: String?,
    ingredient: StepItem,
    steps: List<StepItem>,
    isFavorite: Boolean,
    rating: Int,
    isRatingSaving: Boolean,
    ratingInteractionEnabled: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRatingChange: (Int) -> Unit,
    onEdit: () -> Unit,
    onImageClick: (String) -> Unit,
    onImageLongClick: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(dogCuisineBackgroundBrush())
    ) {
        Scaffold(
            containerColor = DogCuisineColors.Transparent,
            topBar = {
                TopAppBar(
                    title = { Text(text = stringResource(R.string.recipe_detail_title), fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_back_gold),
                                contentDescription = stringResource(R.string.common_back),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                painter = painterResource(
                                    id = if (isFavorite) {
                                        R.drawable.ic_favorite_gold
                                    } else {
                                        R.drawable.ic_favorite_border_gold
                                    }
                                ),
                                contentDescription = stringResource(R.string.recipe_favorite_desc),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        IconButton(onClick = onEdit) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_edit_gold),
                                contentDescription = stringResource(R.string.recipe_edit_desc),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        titleContentColor = MaterialTheme.colorScheme.onPrimary
                    )
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                LocalSquareCover(
                    imagePath = coverImagePath,
                    modifier = Modifier
                        .size(240.dp)
                        .align(Alignment.CenterHorizontally),
                    onClick = { coverImagePath?.let { onImageClick(it) } },
                    onLongClick = { coverImagePath?.let { onImageLongClick(it) } }
                )
                Text(
                    text = recipeName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = DogCuisineColors.TextPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                )
                Text(
                    text = categoryName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.label_rating),
                        style = MaterialTheme.typography.titleMedium,
                        color = DogCuisineColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (isRatingSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (score in 1..5) {
                        Icon(
                            painter = painterResource(
                                id = if (score <= rating) {
                                    R.drawable.ic_favorite_gold
                                } else {
                                    R.drawable.ic_favorite_border_gold
                                }
                            ),
                            contentDescription = stringResource(R.string.recipe_rating_desc, score),
                            // 仅在真正落库中时禁用，防抖窗口内仍可调整最终分数
                            tint = MaterialTheme.colorScheme.secondary.copy(
                                alpha = if (ratingInteractionEnabled) 1f else 0.45f
                            ),
                            modifier = Modifier
                                .size(36.dp)
                                .clickable(enabled = ratingInteractionEnabled) { onRatingChange(score) }
                                .padding(4.dp)
                        )
                        if (score < 5) {
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.label_ingredient),
                    style = MaterialTheme.typography.titleMedium,
                    color = DogCuisineColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                IngredientCard(
                    ingredient = ingredient,
                    onImageClick = onImageClick,
                    onImageLongClick = onImageLongClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 8.dp)
                )

                Text(
                    text = stringResource(R.string.label_steps),
                    style = MaterialTheme.typography.titleMedium,
                    color = DogCuisineColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )

                if (steps.isEmpty()) {
                    Text(
                        text = stringResource(R.string.recipe_no_steps),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        steps.forEachIndexed { index, step ->
                            StepCard(
                                index = index,
                                step = step,
                                onImageClick = onImageClick,
                                onImageLongClick = onImageLongClick
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalSquareCover(
    imagePath: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val fallbackPainter = painterResource(id = R.drawable.ic_launcher_foreground)
    val model = remember(imagePath) {
        imagePath
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.exists() }
    }
    val interactionModifier = if (onClick != null || onLongClick != null) {
        Modifier.combinedClickable(
            onClick = { onClick?.invoke() },
            onLongClick = { onLongClick?.invoke() }
        )
    } else {
        Modifier
    }
    Card(
        modifier = modifier.then(interactionModifier),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(model)
                .crossfade(true)
                .build(),
            modifier = Modifier.fillMaxSize(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            placeholder = fallbackPainter,
            error = fallbackPainter,
            fallback = fallbackPainter
        )
    }
}

@Composable
private fun IngredientCard(
    ingredient: StepItem,
    onImageClick: (String) -> Unit,
    onImageLongClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val text = ingredient.text?.trim().orEmpty()
    val hasText = text.isNotEmpty()
    val images = ingredient.imagePaths ?: emptyList()
    val hasImages = images.isNotEmpty()

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = if (hasText) text else stringResource(R.string.recipe_no_ingredient),
                style = MaterialTheme.typography.bodyLarge,
                color = if (hasText) DogCuisineColors.TextPrimary else DogCuisineColors.TextPlaceholder
            )
            if (hasImages) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (hasText) 8.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    images.forEach { path ->
                        FullWidthRatioImage(
                            imagePath = path,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onImageClick(path) },
                            onLongClick = { onImageLongClick(path) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepCard(
    index: Int,
    step: StepItem,
    onImageClick: (String) -> Unit,
    onImageLongClick: (String) -> Unit
) {
    val stepText = step.text?.trim().orEmpty()
    val images = step.imagePaths ?: emptyList()
    val hasText = stepText.isNotEmpty()

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = stringResource(R.string.step_title, index + 1),
                style = MaterialTheme.typography.titleSmall,
                color = DogCuisineColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (hasText) {
                Text(
                    text = stepText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = DogCuisineColors.TextPrimary,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            if (images.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (hasText) 8.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    images.forEach { path ->
                        FullWidthRatioImage(
                            imagePath = path,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onImageClick(path) },
                            onLongClick = { onImageLongClick(path) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FullWidthRatioImage(
    imagePath: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val fallbackPainter = painterResource(id = R.drawable.ic_launcher_foreground)
    val model = remember(imagePath) { File(imagePath).takeIf { it.exists() } }
    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(model)
            .crossfade(true)
            .build(),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        placeholder = fallbackPainter,
        error = fallbackPainter,
        fallback = fallbackPainter,
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )
    )
}
