package com.dogcuisine.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.dogcuisine.App
import com.dogcuisine.R
import com.dogcuisine.data.AppDatabase
import com.dogcuisine.data.CategoryEntity
import com.dogcuisine.data.RecipeEntity
import com.dogcuisine.data.StepItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.lang.reflect.Type
import java.util.concurrent.ExecutorService

private const val FAVORITES_CATEGORY_ID = -1L
// 评分筛选伪分类：分值 s 对应 id = RATING_FILTER_BASE - s，即 -101..-105
private const val RATING_FILTER_BASE = -100L

private fun isRatingFilter(id: Long?): Boolean = id != null && id <= -101L && id >= -105L

private fun ratingFilterId(score: Int): Long = RATING_FILTER_BASE - score

private fun ratingFromFilterId(id: Long): Int = (RATING_FILTER_BASE - id).toInt()

class MainActivity : AppCompatActivity() {

    companion object {
        private const val SPLASH_DURATION_MS = 2000L
        private const val PREF_LUCKY_DRAW = "lucky_draw_prefs"
        private const val KEY_EXCLUDED_CATEGORY_IDS = "excluded_category_ids"
        private const val KEY_EXCLUDE_ORPHAN_CATEGORY = "exclude_orphan_category"
    }

    private lateinit var database: AppDatabase
    private lateinit var ioExecutor: ExecutorService
    private lateinit var categoryManageLauncher: ActivityResultLauncher<Intent>
    private lateinit var profileLauncher: ActivityResultLauncher<Intent>

    private val categories = mutableStateListOf<CategoryEntity>()
    private val recipes = mutableStateListOf<RecipeEntity>()
    private val gson = Gson()

    private var selectedCategoryId by mutableStateOf<Long?>(null)
    private var ratingExpanded by mutableStateOf(false)
    private var totalRecipeCount by mutableStateOf(0L)
    private var overflowExpanded by mutableStateOf(false)
    private var pendingDeleteRecipe by mutableStateOf<RecipeEntity?>(null)
    private var giftCollapsed by mutableStateOf(false)
    private var luckyDrawVisible by mutableStateOf(false)
    private var luckyDrawLoading by mutableStateOf(false)
    private var luckyDrawRequestToken = 0L
    private var luckyDrawRecipes by mutableStateOf<List<RecipeEntity>>(emptyList())
    private var luckyDrawCategories by mutableStateOf<List<CategoryEntity>>(emptyList())
    private var luckyDrawExcludedCategoryIds by mutableStateOf<Set<Long>>(emptySet())
    private var luckyDrawExcludeOrphan by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashStartTime = System.currentTimeMillis()
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition {
            System.currentTimeMillis() - splashStartTime < SPLASH_DURATION_MS
        }

        super.onCreate(savedInstanceState)
        ComposeSystemBarDelegate.install(this)

        val app = App.getInstance()
        database = app.getDatabase()
        ioExecutor = app.ioExecutor()

        categoryManageLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == RESULT_OK) {
                    loadCategoriesFromDb()
                }
            }
        profileLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == RESULT_OK) {
                    database = App.getInstance().getDatabase()
                    loadCategoriesFromDb()
                }
            }

        setContent {
            DogCuisineTheme {
                MainScreen(
                    title = getString(R.string.recipes_title_with_count, totalRecipeCount),
                    categories = categories,
                    selectedCategoryId = selectedCategoryId,
                    ratingExpanded = ratingExpanded,
                    onRatingExpandedChange = { ratingExpanded = it },
                    onRatingFilterSelected = { onRatingFilterSelected(it) },
                    recipes = recipes,
                    overflowExpanded = overflowExpanded,
                    onOverflowExpandedChange = { overflowExpanded = it },
                    onCategorySelected = { onCategorySelected(it) },
                    onRecipeClick = { openRecipeDetail(it) },
                    onRecipeLongClick = { pendingDeleteRecipe = it },
                    onSearchClick = { openSearch() },
                    onCategoryManageClick = { openCategoryManage() },
                    onAddClick = { openAddRecipe() },
                    onProfileClick = { openProfile() },
                    onAboutClick = { openAbout() },
                    giftCollapsed = giftCollapsed,
                    onGiftCollapsedChange = { giftCollapsed = it },
                    isLuckyDialogVisible = luckyDrawVisible,
                    onGiftBallClick = { openLuckyDraw() }
                )
                DeleteConfirmDialog(
                    recipe = pendingDeleteRecipe,
                    onDismiss = { pendingDeleteRecipe = null },
                    onConfirm = {
                        pendingDeleteRecipe = null
                        deleteRecipe(it)
                    }
                )
                if (luckyDrawVisible) {
                    LuckyDrawDialog(
                        loading = luckyDrawLoading,
                        recipes = luckyDrawRecipes,
                        categories = luckyDrawCategories,
                        excludedCategoryIds = luckyDrawExcludedCategoryIds,
                        excludeOrphanCategory = luckyDrawExcludeOrphan,
                        onToggleCategoryExcluded = { toggleLuckyDrawCategoryExcluded(it) },
                        onToggleOrphanExcluded = { toggleLuckyDrawOrphanExcluded() },
                        onSelectAllCategories = { selectAllLuckyDrawCategories() },
                        onDismiss = { closeLuckyDraw() },
                        onViewRecipe = { recipe ->
                            closeLuckyDraw()
                            openRecipeDetail(recipe)
                        }
                    )
                }
            }
        }

        loadCategoriesFromDb()
    }

    override fun onResume() {
        super.onResume()
        database = App.getInstance().getDatabase()
        giftCollapsed = false
        updateRecipeCountTitle()
        loadCategoriesFromDb()
    }

    private fun openSearch() {
        startActivity(SearchRecipeActivity.createIntent(this))
        overridePendingTransition(0, 0)
    }

    private fun openCategoryManage() {
        categoryManageLauncher.launch(CategoryManageActivity.createIntent(this))
    }

    private fun openAddRecipe() {
        startActivity(AddRecipeActivity.createIntent(this))
    }

    private fun openLuckyDraw() {
        val requestToken = ++luckyDrawRequestToken
        luckyDrawVisible = true
        luckyDrawLoading = true
        luckyDrawRecipes = emptyList()
        luckyDrawCategories = emptyList()
        luckyDrawExcludedCategoryIds = loadLuckyDrawExcludedCategoryIds()
        luckyDrawExcludeOrphan = loadLuckyDrawExcludeOrphan()
        ioExecutor.execute {
            val currentDb = App.getInstance().getDatabase()
            val recipeList = runCatching { currentDb.recipeDao().getAll() }.getOrDefault(emptyList())
            val categoryList = runCatching { currentDb.categoryDao().getAll() }.getOrDefault(emptyList())
            runOnUiThread {
                // 查询期间页面销毁或弹窗已关闭/重开，迟到结果不再回写状态
                if (isFinishing || isDestroyed || !luckyDrawVisible || requestToken != luckyDrawRequestToken) {
                    return@runOnUiThread
                }
                luckyDrawRecipes = recipeList.toList()
                luckyDrawCategories = categoryList.toList()
                val validCategoryIds = categoryList.mapNotNull { it.id }.toSet()
                val cleanedExcluded = luckyDrawExcludedCategoryIds.filterTo(HashSet()) { it in validCategoryIds }
                if (cleanedExcluded.size != luckyDrawExcludedCategoryIds.size) {
                    luckyDrawExcludedCategoryIds = cleanedExcluded
                    saveLuckyDrawExcludedCategoryIds(cleanedExcluded)
                }
                luckyDrawLoading = false
            }
        }
    }

    private fun closeLuckyDraw() {
        luckyDrawRequestToken++
        luckyDrawVisible = false
        luckyDrawLoading = false
        luckyDrawRecipes = emptyList()
        luckyDrawCategories = emptyList()
    }

    private fun loadLuckyDrawExcludedCategoryIds(): Set<Long> {
        val raw = getSharedPreferences(PREF_LUCKY_DRAW, MODE_PRIVATE)
            .getStringSet(KEY_EXCLUDED_CATEGORY_IDS, emptySet())
            .orEmpty()
        return raw.mapNotNull { it.toLongOrNull() }.toSet()
    }

    private fun saveLuckyDrawExcludedCategoryIds(excludedIds: Set<Long>) {
        // SharedPreferences.putStringSet 必须传入新的集合副本，避免直接修改原集合引用
        val serialized = excludedIds.mapTo(HashSet()) { it.toString() }
        getSharedPreferences(PREF_LUCKY_DRAW, MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_EXCLUDED_CATEGORY_IDS, serialized)
            .apply()
    }

    private fun loadLuckyDrawExcludeOrphan(): Boolean {
        return getSharedPreferences(PREF_LUCKY_DRAW, MODE_PRIVATE)
            .getBoolean(KEY_EXCLUDE_ORPHAN_CATEGORY, false)
    }

    private fun saveLuckyDrawExcludeOrphan(exclude: Boolean) {
        getSharedPreferences(PREF_LUCKY_DRAW, MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_EXCLUDE_ORPHAN_CATEGORY, exclude)
            .apply()
    }

    private fun toggleLuckyDrawCategoryExcluded(categoryId: Long) {
        val validCategoryIds = luckyDrawCategories.mapNotNull { it.id }.toSet()
        if (categoryId !in validCategoryIds) return
        val updated = luckyDrawExcludedCategoryIds.filterTo(HashSet()) { it in validCategoryIds }
        if (!updated.add(categoryId)) {
            updated.remove(categoryId)
        }
        luckyDrawExcludedCategoryIds = updated
        saveLuckyDrawExcludedCategoryIds(updated)
    }

    private fun toggleLuckyDrawOrphanExcluded() {
        val next = !luckyDrawExcludeOrphan
        luckyDrawExcludeOrphan = next
        saveLuckyDrawExcludeOrphan(next)
    }

    private fun selectAllLuckyDrawCategories() {
        if (luckyDrawExcludedCategoryIds.isNotEmpty()) {
            luckyDrawExcludedCategoryIds = emptySet()
            saveLuckyDrawExcludedCategoryIds(emptySet())
        }
        if (luckyDrawExcludeOrphan) {
            luckyDrawExcludeOrphan = false
            saveLuckyDrawExcludeOrphan(false)
        }
    }

    private fun openProfile() {
        profileLauncher.launch(ProfileActivity.createIntent(this))
    }

    private fun openAbout() {
        startActivity(AboutActivity.createIntent(this))
    }

    private fun openRecipeDetail(recipe: RecipeEntity) {
        val id = recipe.id ?: return
        startActivity(RecipeDetailActivity.createIntent(this, id))
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
    }

    private fun onCategorySelected(category: CategoryEntity) {
        selectedCategoryId = category.id
        loadRecipesForSelectedCategory()
    }

    private fun onRatingFilterSelected(score: Int) {
        selectedCategoryId = ratingFilterId(score)
        loadRecipesForSelectedCategory()
    }

    private fun updateRecipeCountTitle() {
        ioExecutor.execute {
            val count = database.recipeDao().count()
            runOnUiThread {
                totalRecipeCount = count
            }
        }
    }

    private fun loadCategoriesFromDb() {
        ioExecutor.execute {
            val dbCategories = database.categoryDao().getAll() ?: emptyList()
            var nextSelected = selectedCategoryId ?: FAVORITES_CATEGORY_ID

            if (dbCategories.isNotEmpty()) {
                val hasSelected =
                    nextSelected == FAVORITES_CATEGORY_ID || isRatingFilter(nextSelected) || dbCategories.any { it.id == nextSelected }
                if (!hasSelected) {
                    nextSelected = dbCategories.first().id ?: FAVORITES_CATEGORY_ID
                }
            } else if (!isRatingFilter(nextSelected)) {
                nextSelected = FAVORITES_CATEGORY_ID
            }

            val displayList = mutableListOf(
                CategoryEntity(FAVORITES_CATEGORY_ID, getString(R.string.category_favorites), Int.MIN_VALUE)
            )
            displayList.addAll(dbCategories)

            runOnUiThread {
                selectedCategoryId = nextSelected
                categories.clear()
                categories.addAll(displayList)
                loadRecipesForSelectedCategory()
            }
        }
    }

    private fun loadRecipesForSelectedCategory() {
        val currentCategory = selectedCategoryId
        ioExecutor.execute {
            val list = when {
                currentCategory == FAVORITES_CATEGORY_ID -> database.recipeDao().getFavorites()
                isRatingFilter(currentCategory) -> database.recipeDao().getByRating(ratingFromFilterId(currentCategory!!))
                else -> database.recipeDao().getByCategoryId(currentCategory)
            } ?: emptyList()
            runOnUiThread {
                recipes.clear()
                recipes.addAll(list)
                updateRecipeCountTitle()
            }
        }
    }

    private fun deleteRecipe(recipe: RecipeEntity) {
        val recipeId = recipe.id
        if (recipeId == null) {
            Toast.makeText(this, getString(R.string.delete_missing_id_toast), Toast.LENGTH_SHORT).show()
            return
        }
        ioExecutor.execute {
            deleteImages(recipe)
            database.recipeDao().deleteById(recipeId)
            runOnUiThread {
                App.getInstance().requestAutoWebDavUploadIfConfigured()
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(this, getString(R.string.deleted_toast), Toast.LENGTH_SHORT).show()
                loadRecipesForSelectedCategory()
            }
        }
    }

    private fun deleteImages(recipe: RecipeEntity) {
        deleteFileSafe(recipe.coverImagePath)
        parseSteps(recipe.stepsJson).forEach { step ->
            step.imagePaths.forEach { path ->
                deleteFileSafe(path)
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

    private fun deleteFileSafe(path: String?) {
        if (path.isNullOrEmpty()) return
        runCatching {
            val file = File(path)
            if (file.exists()) {
                file.delete()
            }
        }
    }
}

@Composable
private fun MainScreen(
    title: String,
    categories: List<CategoryEntity>,
    selectedCategoryId: Long?,
    ratingExpanded: Boolean,
    onRatingExpandedChange: (Boolean) -> Unit,
    onRatingFilterSelected: (Int) -> Unit,
    recipes: List<RecipeEntity>,
    overflowExpanded: Boolean,
    onOverflowExpandedChange: (Boolean) -> Unit,
    onCategorySelected: (CategoryEntity) -> Unit,
    onRecipeClick: (RecipeEntity) -> Unit,
    onRecipeLongClick: (RecipeEntity) -> Unit,
    onSearchClick: () -> Unit,
    onCategoryManageClick: () -> Unit,
    onAddClick: () -> Unit,
    onProfileClick: () -> Unit,
    onAboutClick: () -> Unit,
    giftCollapsed: Boolean,
    onGiftCollapsedChange: (Boolean) -> Unit,
    isLuckyDialogVisible: Boolean,
    onGiftBallClick: () -> Unit
) {
    val recipeListState = rememberLazyListState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(dogCuisineBackgroundBrush())
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                MainTopBar(
                    title = title,
                    overflowExpanded = overflowExpanded,
                    onOverflowExpandedChange = onOverflowExpandedChange,
                    onSearchClick = onSearchClick,
                    onCategoryManageClick = onCategoryManageClick,
                    onAddClick = onAddClick,
                    onProfileClick = onProfileClick,
                    onAboutClick = onAboutClick
                )
            }
        ) { paddingValues ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CategoryPane(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(112.dp),
                    categories = categories,
                    selectedCategoryId = selectedCategoryId,
                    ratingExpanded = ratingExpanded,
                    onRatingExpandedChange = onRatingExpandedChange,
                    onRatingFilterSelected = onRatingFilterSelected,
                    onCategorySelected = onCategorySelected
                )
                RecipePane(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f),
                    listState = recipeListState,
                    selectedCategoryId = selectedCategoryId,
                    recipes = recipes,
                    onRecipeClick = onRecipeClick,
                    onRecipeLongClick = onRecipeLongClick
                )
            }
        }
        GiftBoxEntry(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding(),
            collapsed = giftCollapsed,
            onCollapsedChange = onGiftCollapsedChange,
            isDialogVisible = isLuckyDialogVisible,
            onGiftBallClick = onGiftBallClick
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTopBar(
    title: String,
    overflowExpanded: Boolean,
    onOverflowExpandedChange: (Boolean) -> Unit,
    onSearchClick: () -> Unit,
    onCategoryManageClick: () -> Unit,
    onAddClick: () -> Unit,
    onProfileClick: () -> Unit,
    onAboutClick: () -> Unit
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.main_browse_tip),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f)
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primary,
            titleContentColor = MaterialTheme.colorScheme.onPrimary
        ),
        actions = {
            ToolbarIconButton(iconRes = R.drawable.ic_search_gold, onClick = onSearchClick)
            ToolbarIconButton(iconRes = R.drawable.ic_category_gold, onClick = onCategoryManageClick)
            ToolbarIconButton(iconRes = R.drawable.ic_add_gold, onClick = onAddClick)
            Box {
                IconButton(onClick = { onOverflowExpandedChange(true) }) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_more_vert_gold),
                        contentDescription = stringResource(R.string.common_more),
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { onOverflowExpandedChange(false) }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_profile)) },
                        onClick = {
                            onOverflowExpandedChange(false)
                            onProfileClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_about)) },
                        onClick = {
                            onOverflowExpandedChange(false)
                            onAboutClick()
                        }
                    )
                }
            }
        }
    )
}

@Composable
private fun ToolbarIconButton(
    @DrawableRes iconRes: Int,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary
        )
    }
}

@Composable
private fun CategoryPane(
    modifier: Modifier = Modifier,
    categories: List<CategoryEntity>,
    selectedCategoryId: Long?,
    ratingExpanded: Boolean,
    onRatingExpandedChange: (Boolean) -> Unit,
    onRatingFilterSelected: (Int) -> Unit,
    onCategorySelected: (CategoryEntity) -> Unit
) {
    val favorites = categories.firstOrNull { it.id == FAVORITES_CATEGORY_ID }
    val realCategories = categories.filter { it.id != FAVORITES_CATEGORY_ID }
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = 10.dp,
                vertical = 8.dp
            )
        ) {
            if (favorites != null) {
                item(key = "favorites") {
                    CategoryPaneRow(
                        text = favorites.name,
                        selected = selectedCategoryId == FAVORITES_CATEGORY_ID,
                        onClick = { onCategorySelected(favorites) }
                    )
                }
            }
            item(key = "rating-parent") {
                CategoryPaneRow(
                    text = stringResource(if (ratingExpanded) R.string.category_rating_expanded else R.string.category_rating_collapsed),
                    selected = false,
                    onClick = { onRatingExpandedChange(!ratingExpanded) }
                )
            }
            if (ratingExpanded) {
                items(items = (5 downTo 1).toList(), key = { "rating-$it" }) { score ->
                    CategoryPaneRow(
                        text = stringResource(R.string.rating_score_format, score),
                        selected = selectedCategoryId == ratingFilterId(score),
                        indent = true,
                        onClick = { onRatingFilterSelected(score) }
                    )
                }
            }
            items(items = realCategories, key = { it.id ?: it.hashCode().toLong() }) { category ->
                CategoryPaneRow(
                    text = category.name,
                    selected = category.id == selectedCategoryId,
                    onClick = { onCategorySelected(category) }
                )
            }
        }
    }
}

@Composable
private fun CategoryPaneRow(
    text: String,
    selected: Boolean,
    indent: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.secondary else Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline.copy(
                alpha = 0.4f
            )
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(
                start = if (indent) 22.dp else 10.dp,
                end = 10.dp,
                top = 10.dp,
                bottom = 10.dp
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun RecipePane(
    modifier: Modifier = Modifier,
    listState: LazyListState,
    selectedCategoryId: Long?,
    recipes: List<RecipeEntity>,
    onRecipeClick: (RecipeEntity) -> Unit,
    onRecipeLongClick: (RecipeEntity) -> Unit
) {
    LaunchedEffect(selectedCategoryId, recipes.size) {
        listState.scrollToItem(0)
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        if (recipes.isEmpty()) {
            EmptyRecipeState()
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)
            ) {
                items(items = recipes, key = { it.id ?: it.hashCode().toLong() }) { recipe ->
                    RecipeCard(
                        recipe = recipe,
                        onClick = { onRecipeClick(recipe) },
                        onLongClick = { onRecipeLongClick(recipe) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecipeCard(
    recipe: RecipeEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                shape = RoundedCornerShape(14.dp)
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        RecipeThumbnail(
            imagePath = recipe.coverImagePath,
            modifier = Modifier
                .size(74.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = recipe.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun RecipeThumbnail(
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

@Composable
private fun EmptyRecipeState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_add_gold),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.empty_recipes_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.empty_recipes_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DeleteConfirmDialog(
    recipe: RecipeEntity?,
    onDismiss: () -> Unit,
    onConfirm: (RecipeEntity) -> Unit
) {
    val target = recipe ?: return
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.delete_recipe_title),
        message = stringResource(R.string.delete_recipe_message, target.name),
        confirmText = stringResource(R.string.common_delete),
        onConfirm = { onConfirm(target) },
        dismissText = stringResource(R.string.common_cancel),
        onDismiss = onDismiss
    )
}
