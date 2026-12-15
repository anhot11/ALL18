package com.all18.nativeapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.all18.nativeapp.core.disguise.DisguiseManager
import com.all18.nativeapp.core.disguise.DisguiseMode
import com.all18.nativeapp.core.model.VideoItem
import com.all18.nativeapp.core.recommendation.RecommendationRepository
import com.all18.nativeapp.ui.alltube.AllTubeScreen
import com.all18.nativeapp.ui.alltube.AllTubeViewModel
import com.all18.nativeapp.ui.theme.*
import com.all18.nativeapp.ui.tiktok.TikTokScreen
import com.all18.nativeapp.ui.tiktok.TikTokViewModel
import com.all18.nativeapp.ui.profile.ProfileScreen
import com.all18.nativeapp.ui.profile.ProfileViewModel
import com.all18.nativeapp.ui.watch.WatchScreen
import com.all18.nativeapp.ui.xfeed.XFeedScreen
import com.all18.nativeapp.ui.xfeed.XFeedViewModel

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.lifecycleScope
import com.all18.nativeapp.core.repository.PhotoRepository
import com.all18.nativeapp.core.vault.VaultItem
import com.all18.nativeapp.core.vault.VaultRepository
import com.all18.nativeapp.ui.disguise.CalculatorDisguiseScreen
import com.all18.nativeapp.ui.disguise.NoteDisguiseScreen
import com.all18.nativeapp.ui.vault.VaultScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

enum class MainTab(val title: String) {
    AllTube("AllTube"),
    TikTok("TikTok"),
    X("𝕏"),
    Vault("Vault"),
    Profile("Perfil")
}

class MainActivity : ComponentActivity() {
    private val allTubeViewModel: AllTubeViewModel by viewModels()
    private val tikTokViewModel: TikTokViewModel by viewModels()
    private val xFeedViewModel: XFeedViewModel by viewModels()
    private val profileViewModel: ProfileViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        com.all18.nativeapp.core.repository.UserLibraryRepository.init(this)
        com.all18.nativeapp.core.network.AppNetworkClient.init(this)
        VaultRepository.init(this)
        DisguiseManager.init(this)
        RecommendationRepository.init(this)

        // Initialize Coil ImageLoader with AppNetworkClient (DoH / ISP bypass for all thumbnails)
        val imageLoader = coil.ImageLoader.Builder(this)
            .okHttpClient(com.all18.nativeapp.core.network.AppNetworkClient.client)
            .build()
        coil.Coil.setImageLoader(imageLoader)

        // Preload creators and hot photo pools in background
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                PhotoRepository.preloadData()
            } catch (_: Exception) {}
        }

        setContent {
            All18NativeTheme {
                val disguiseMode = remember { DisguiseManager.getMode(this@MainActivity) }
                var showDisguise by remember { mutableStateOf(disguiseMode != DisguiseMode.NORMAL) }
                if (showDisguise) {
                    when (disguiseMode) {
                        DisguiseMode.CALCULATOR -> CalculatorDisguiseScreen(onEnterAll18 = { showDisguise = false })
                        DisguiseMode.NOTE -> NoteDisguiseScreen(onEnterAll18 = { showDisguise = false })
                        else -> showDisguise = false
                    }
                } else {
                var selectedTab by remember { mutableStateOf(MainTab.AllTube) }
                var activeWatchingVideo by remember { mutableStateOf<VideoItem?>(null) }
                var activeVaultVideo by remember { mutableStateOf<VaultItem?>(null) }
                var isFullscreenMediaActive by remember { mutableStateOf(false) }

                if (activeVaultVideo != null) {
                    val item = activeVaultVideo!!
                    WatchScreen(
                        video = VideoItem(
                            id = item.id,
                            title = item.title,
                            thumbUrl = item.thumbUrl,
                            pageUrl = item.pageUrl,
                            source = "Vault",
                            author = "Vault"
                        ),
                        localPath = item.path,
                        onBack = { activeVaultVideo = null }
                    )
                } else if (activeWatchingVideo != null) {
                    WatchScreen(
                        video = activeWatchingVideo!!,
                        onBack = { activeWatchingVideo = null }
                    )
                } else {
                    Scaffold(
                        containerColor = AmoledBlack,
                        bottomBar = {
                            if (!isFullscreenMediaActive) {
                                Surface(
                                    color = Color.Black,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .height(46.dp)
                                ) {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(0.5.dp)
                                                .background(Color(0xFF1E1E1E))
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f),
                                            horizontalArrangement = Arrangement.SpaceAround,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            MainTab.entries.forEach { tab ->
                                                val isSelected = selectedTab == tab
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .fillMaxHeight()
                                                        .clickable(
                                                            interactionSource = remember { MutableInteractionSource() },
                                                            indication = null
                                                        ) {
                                                            selectedTab = tab
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    when (tab) {
                                                        MainTab.AllTube -> {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.Center
                                                            ) {
                                                                Text(
                                                                    text = "all",
                                                                    color = if (isSelected) Color.White else Color(0xFF777777),
                                                                    fontSize = 15.sp,
                                                                    fontWeight = FontWeight.Black,
                                                                    letterSpacing = (-0.4).sp
                                                                )
                                                                Spacer(modifier = Modifier.width(2.dp))
                                                                Box(
                                                                    modifier = Modifier
                                                                        .clip(RoundedCornerShape(3.dp))
                                                                        .background(if (isSelected) Color(0xFFFFA31A) else Color(0xFF442D00))
                                                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    Text(
                                                                        text = "tube",
                                                                        color = if (isSelected) Color.Black else Color(0xFF181818),
                                                                        fontSize = 11.sp,
                                                                        fontWeight = FontWeight.Black,
                                                                        letterSpacing = (-0.4).sp
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        MainTab.TikTok -> {
                                                            if (isSelected) {
                                                                Icon(
                                                                    painter = painterResource(id = R.drawable.ic_tiktok_color),
                                                                    contentDescription = "TikTok",
                                                                    modifier = Modifier.size(24.dp),
                                                                    tint = Color.Unspecified
                                                                )
                                                            } else {
                                                                Icon(
                                                                    painter = painterResource(id = R.drawable.ic_tiktok),
                                                                    contentDescription = "TikTok",
                                                                    modifier = Modifier.size(24.dp),
                                                                    tint = Color(0xFF777777)
                                                                )
                                                            }
                                                        }
                                                        MainTab.X -> {
                                                            Icon(
                                                                painter = painterResource(id = R.drawable.ic_x_logo),
                                                                contentDescription = "𝕏",
                                                                modifier = Modifier.size(20.dp),
                                                                tint = if (isSelected) Color.White else Color(0xFF777777)
                                                            )
                                                        }
                                                        MainTab.Vault -> {
                                                            Icon(
                                                                imageVector = Icons.Default.Download,
                                                                contentDescription = "Vault",
                                                                modifier = Modifier.size(24.dp),
                                                                tint = if (isSelected) PornhubOrange else Color(0xFF777777)
                                                            )
                                                        }
                                                        MainTab.Profile -> {
                                                            Icon(
                                                                imageVector = Icons.Default.Person,
                                                                contentDescription = "Perfil",
                                                                modifier = Modifier.size(24.dp),
                                                                tint = if (isSelected) PornhubOrange else Color(0xFF777777)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                    }
                    ) { innerPadding ->
                        val saveableStateHolder = rememberSaveableStateHolder()
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(if (isFullscreenMediaActive) PaddingValues(0.dp) else innerPadding)
                                .background(AmoledBlack)
                        ) {
                            saveableStateHolder.SaveableStateProvider(key = selectedTab) {
                                when (selectedTab) {
                                    MainTab.AllTube -> {
                                        AllTubeScreen(
                                            viewModel = allTubeViewModel,
                                            onNavigateToProfile = { selectedTab = MainTab.Profile },
                                            onVideoClick = { video -> activeWatchingVideo = video }
                                        )
                                    }
                                    MainTab.TikTok -> {
                                        TikTokScreen(
                                            viewModel = tikTokViewModel
                                        )
                                    }
                                    MainTab.X -> {
                                        XFeedScreen(
                                            viewModel = xFeedViewModel,
                                            onNavigateToProfile = { selectedTab = MainTab.Profile },
                                            onFullscreenMediaChange = { isFullscreen ->
                                                isFullscreenMediaActive = isFullscreen
                                            },
                                            onVideoClick = { video -> activeWatchingVideo = video }
                                        )
                                    }
                                    MainTab.Vault -> {
                                        VaultScreen(
                                            onPlayVideo = { activeVaultVideo = it }
                                        )
                                    }
                                    MainTab.Profile -> {
                                        ProfileScreen(
                                            viewModel = profileViewModel,
                                            onVideoClick = { video -> activeWatchingVideo = video },
                                            onNavigateToAllTube = { selectedTab = MainTab.AllTube },
                                            onNavigateToTikTok = { selectedTab = MainTab.TikTok }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}
