package com.dogcuisine.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dogcuisine.App
import com.dogcuisine.R
import java.util.concurrent.ExecutorService
import kotlin.math.roundToInt
import android.app.Dialog as AndroidDialog

class ProfileActivity : AppCompatActivity() {

    companion object {
        fun createIntent(context: Context): Intent {
            return Intent(context, ProfileActivity::class.java)
        }
    }

    private lateinit var ioExecutor: ExecutorService
    private lateinit var remoteLauncher: ActivityResultLauncher<Intent>
    private lateinit var localLauncher: ActivityResultLauncher<Intent>

    private var levelName by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ComposeSystemBarDelegate.install(this)

        ioExecutor = App.getInstance().ioExecutor()

        remoteLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == RESULT_OK) {
                    setResult(RESULT_OK)
                }
            }
        localLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == RESULT_OK) {
                    setResult(RESULT_OK)
                }
            }

        setContent {
            DogCuisineTheme {
                ProfileScreen(
                    levelName = levelName,
                    onBack = { finish() },
                    onLevelClick = { showLevelDialog() },
                    onRemoteClick = { remoteLauncher.launch(WebDavSyncActivity.createIntent(this)) },
                    onLocalClick = { localLauncher.launch(BackupRestoreActivity.createIntent(this)) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        loadLevel()
    }

    private fun loadLevel() {
        ioExecutor.execute {
            val db = App.getInstance().getDatabase()
            val level = runCatching {
                db.userProfileDao().profile?.currentLevel.orEmpty()
            }.getOrDefault("")
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                levelName = level
            }
        }
    }

    private fun showLevelDialog() {
        val currentLevel = levelName ?: return
        val dialog = AndroidDialog(this)
        dialog.setContentView(R.layout.dialog_level_up)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        dialog.findViewById<TextView>(R.id.tvLevelTitle)?.setText(R.string.profile_level_dialog_title)
        dialog.findViewById<TextView>(R.id.tvLevelName)?.text =
            currentLevel.ifBlank { getString(R.string.profile_level_none) }
        dialog.findViewById<View>(R.id.tvLevelSuffix)?.visibility = View.GONE
        dialog.findViewById<View>(R.id.levelUpRoot)?.setOnClickListener { dialog.dismiss() }

        dialog.findViewById<View>(R.id.levelUpCard)?.let { card ->
            val width = resources.displayMetrics.widthPixels
            val target = (width * 0.75f).roundToInt()
            val params = card.layoutParams
            params.width = target
            card.layoutParams = params
            card.setOnClickListener { dialog.dismiss() }
        }

        var animated: AnimatedImageDrawable? = null
        dialog.findViewById<ImageView>(R.id.ivCelebrate)?.let { celebrate ->
            if (currentLevel.isBlank()) {
                celebrate.visibility = View.GONE
            } else {
                celebrate.visibility = View.VISIBLE
                val drawable = celebrate.drawable
                if (drawable is AnimatedImageDrawable) {
                    animated = drawable
                    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    drawable.start()
                }
            }
        }

        dialog.setOnDismissListener {
            animated?.stop()
        }
        dialog.show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileScreen(
    levelName: String?,
    onBack: () -> Unit,
    onLevelClick: () -> Unit,
    onRemoteClick: () -> Unit,
    onLocalClick: () -> Unit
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
                    title = {
                        Column {
                            Text(stringResource(R.string.profile_title), fontWeight = FontWeight.SemiBold)
                            Text(
                                text = stringResource(R.string.profile_subtitle),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f)
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_back_gold),
                                contentDescription = stringResource(R.string.common_back),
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
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLevelClick() },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = R.mipmap.ic_launcher),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.profile_level_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = when {
                                    levelName == null -> ""
                                    levelName.isBlank() -> stringResource(R.string.profile_level_none)
                                    else -> levelName
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                ProfileActionCard(
                    title = stringResource(R.string.profile_remote_title),
                    description = stringResource(R.string.profile_remote_desc),
                    onClick = onRemoteClick
                )
                ProfileActionCard(
                    title = stringResource(R.string.profile_local_title),
                    description = stringResource(R.string.profile_local_desc),
                    onClick = onLocalClick
                )
            }
        }
    }
}

@Composable
private fun ProfileActionCard(
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
